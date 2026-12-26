package com.whyun.event;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

import com.whyun.bluetooth.R;

/**
 * 数字摇杆的画面：底座圆、摇杆头，以及底座上的方向指示。只负责画，不接触摸，
 * 触摸由 {@link GamepadTouchHandler} 统一分流后调用 {@link #showAt}、{@link #setKnob}、{@link #hide}。
 * <p>
 * 视图占据原十字键的区域，这块区域也是摇杆的触摸范围。没有手指时底座画在区域正中，整体变淡；
 * 手指落下后底座跟到落点，可能画到视图范围之外，所以各级父布局都要关闭 clipChildren。
 * <p>
 * 方向指示：底座内侧四个小三角，按住的方向点亮，同时在底座边缘亮起一段弧。斜推时相邻两个方向一起亮。
 */
public class JoystickView extends View {

	/** 摇杆半径占区域宽度的比例 */
	public static final float RADIUS_RATIO = 0.4f;
	/** 摇杆头半径占摇杆半径的比例 */
	private static final float KNOB_RATIO = 0.42f;
	/** 空闲时的不透明度。背景是纯色，所以直接把颜色往背景色混，不用开离屏图层 */
	private static final float IDLE_ALPHA = 0.7f;
	/** 方向三角：中心离圆心的距离、大小，都是摇杆半径的比例；半张角（度） */
	private static final float MARK_DISTANCE = 0.76f;
	private static final float MARK_SIZE = 0.087f;
	private static final float MARK_HALF_ANGLE = 7.5f;
	/** 每个方向点亮的弧的半张角（度），相邻两段之间留一点空隙 */
	private static final float ARC_HALF_ANGLE = 38f;
	/** 四个方向的角度：正上为 0，顺时针。顺序同 {@link JoystickMapper#DIRECTIONS} */
	private static final float[] DIRECTION_DEG = { 0f, 90f, 180f, 270f };

	private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path markPath = new Path();
	private final RectF arcBounds = new RectF();
	private final int colorBg;
	private final int colorBase;
	private final int colorBorder;
	private final int colorKnob;
	private final int colorMark;
	private final int colorLit;
	private final int colorPrimary;
	private final float density;
	private final float baseStrokeWidth;

	private boolean active;
	private float centerX;
	private float centerY;
	private float knobX;
	private float knobY;
	/** 当前按住的方向，{@link JoystickMapper} 的方向位 */
	private int held;

	public JoystickView(Context context) {
		this(context, null);
	}

	public JoystickView(Context context, AttributeSet attrs) {
		super(context, attrs);
		density = getResources().getDisplayMetrics().density;
		baseStrokeWidth = getResources().getDimension(R.dimen.bh_gp_key_stroke);
		colorBg = ContextCompat.getColor(context, R.color.bh_bg);
		colorBase = ContextCompat.getColor(context, R.color.bh_pad_fill);
		colorBorder = ContextCompat.getColor(context, R.color.bh_pad_border);
		colorKnob = ContextCompat.getColor(context, R.color.bh_joystick_knob);
		colorMark = ContextCompat.getColor(context, R.color.bh_joystick_mark);
		colorLit = ContextCompat.getColor(context, R.color.bh_joystick_lit);
		colorPrimary = ContextCompat.getColor(context, R.color.bh_primary);
		fill.setStyle(Paint.Style.FILL);
		stroke.setStyle(Paint.Style.STROKE);
	}

	/** 摇杆半径（像素），推到这个距离算推满 */
	public float getStickRadius() {
		return getWidth() * RADIUS_RATIO;
	}

	/** 手指落下：底座移到落点。坐标相对本视图 */
	public void showAt(float cx, float cy) {
		active = true;
		centerX = cx;
		centerY = cy;
		knobX = 0;
		knobY = 0;
		held = 0;
		invalidateAround();
	}

	/**
	 * @param dx   摇杆头相对圆心的偏移
	 * @param held 当前按住的方向，{@link JoystickMapper} 的方向位
	 */
	public void setKnob(float dx, float dy, int held) {
		knobX = dx;
		knobY = dy;
		this.held = held;
		invalidateAround();
	}

	/** 手指抬起：底座回到区域正中 */
	public void hide() {
		if (!active) {
			return;
		}
		active = false;
		knobX = 0;
		knobY = 0;
		held = 0;
		invalidateAround();
	}

	/** 底座可能画在本视图范围之外，连父布局一起重画 */
	private void invalidateAround() {
		invalidate();
		if (getParent() instanceof View) {
			View parent = (View) getParent();
			parent.invalidate();
			if (parent.getParent() instanceof View) {
				((View) parent.getParent()).invalidate();
			}
		}
	}

	/** 空闲时把颜色按 {@link #IDLE_ALPHA} 混向背景色，等效于整体半透明 */
	private int tone(int color) {
		if (active) {
			return color;
		}
		float a = IDLE_ALPHA;
		return Color.rgb(Math.round(Color.red(color) * a + Color.red(colorBg) * (1 - a)),
				Math.round(Color.green(color) * a + Color.green(colorBg) * (1 - a)),
				Math.round(Color.blue(color) * a + Color.blue(colorBg) * (1 - a)));
	}

	@Override
	protected void onDraw(Canvas canvas) {
		float radius = getStickRadius();
		if (radius <= 0) {
			return;
		}
		float cx = active ? centerX : getWidth() / 2f;
		float cy = active ? centerY : getHeight() / 2f;

		// 底座
		fill.setColor(tone(colorBase));
		canvas.drawCircle(cx, cy, radius, fill);
		stroke.setStrokeCap(Paint.Cap.BUTT);
		stroke.setColor(tone(colorBorder));
		stroke.setStrokeWidth(baseStrokeWidth);
		canvas.drawCircle(cx, cy, radius, stroke);

		// 方向指示：四个小三角，按住的方向点亮并在边缘亮一段弧
		for (int i = 0; i < DIRECTION_DEG.length; i++) {
			boolean on = (held & JoystickMapper.DIRECTIONS[i]) != 0;
			float deg = DIRECTION_DEG[i];
			float size = radius * MARK_SIZE;
			float dist = radius * MARK_DISTANCE;
			markPath.rewind();
			markPath.moveTo(px(cx, deg, dist + size), py(cy, deg, dist + size));
			markPath.lineTo(px(cx, deg - MARK_HALF_ANGLE, dist - size / 2), py(cy, deg - MARK_HALF_ANGLE, dist - size / 2));
			markPath.lineTo(px(cx, deg + MARK_HALF_ANGLE, dist - size / 2), py(cy, deg + MARK_HALF_ANGLE, dist - size / 2));
			markPath.close();
			fill.setColor(on ? colorLit : tone(colorMark));
			canvas.drawPath(markPath, fill);
			if (on) {
				stroke.setStrokeCap(Paint.Cap.ROUND);
				stroke.setColor(colorLit);
				stroke.setStrokeWidth(density * 3f);
				arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
				// Canvas 的 0° 在 3 点钟方向，所以减 90°
				canvas.drawArc(arcBounds, deg - 90f - ARC_HALF_ANGLE, ARC_HALF_ANGLE * 2, false, stroke);
			}
		}

		// 摇杆头
		float knobRadius = radius * KNOB_RATIO;
		fill.setColor(tone(colorKnob));
		canvas.drawCircle(cx + knobX, cy + knobY, knobRadius, fill);
		stroke.setStrokeCap(Paint.Cap.BUTT);
		stroke.setColor(active ? colorPrimary : tone(colorBorder));
		stroke.setStrokeWidth(density * (active ? 1.5f : 1f));
		canvas.drawCircle(cx + knobX, cy + knobY, knobRadius, stroke);
	}

	/** 以"正上为 0°、顺时针"的角度和距离求坐标 */
	private static float px(float cx, float deg, float dist) {
		return cx + (float) Math.sin(Math.toRadians(deg)) * dist;
	}

	private static float py(float cy, float deg, float dist) {
		return cy - (float) Math.cos(Math.toRadians(deg)) * dist;
	}
}
