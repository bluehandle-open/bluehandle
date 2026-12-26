package com.whyun.event;

import java.util.ArrayList;
import java.util.List;

import android.app.Service;
import android.graphics.Rect;
import android.os.Vibrator;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import com.whyun.IBlueToothConst;
import com.whyun.communication.ConnectionManager;

/**
 * 手柄区域的多点触控处理。
 * <p>
 * 记录每根手指当前压在哪个按钮上：手指按下或滑入按钮时发送"按下"，抬起、滑出或被系统取消时发送"松开"。
 * 同一按钮被多根手指压住时只发送一次按下，最后一根手指离开时才松开，保证每次按下都有对应的松开。
 * 按钮视图本身不可点击，触摸由容器统一处理，按下时设置 pressed 状态以显示高亮。
 * <p>
 * 数字摇杆打开时，落在摇杆区域的那根手指交给 {@link JoystickMapper} 算方向，其他手指照旧判断按钮，
 * 两边都走同一套按下 / 松开，所以震动和 {@link #releaseAll()} 对摇杆同样有效。
 */
public class GamepadTouchHandler implements View.OnTouchListener {

	private static final class Btn {
		final View view;
		final String name;
		int holders;

		Btn(View view, String name) {
			this.view = view;
			this.name = name;
		}
	}

	private final ViewGroup area;
	private final List<Btn> buttons = new ArrayList<Btn>();
	private final SparseArray<Btn> pointerToBtn = new SparseArray<Btn>();
	private final Rect tmp = new Rect();
	private final ConnectionManager connection = ConnectionManager.get();
	private final Vibrator vibrator;
	private boolean vibrate;

	/** 数字摇杆：四个方向各一个不参与命中判断的按钮（view 为空），顺序同 {@link JoystickMapper#DIRECTIONS} */
	private final Btn[] stickButtons = { new Btn(null, IBlueToothConst.upBtn), new Btn(null, IBlueToothConst.rightBtn),
			new Btn(null, IBlueToothConst.downBtn), new Btn(null, IBlueToothConst.leftBtn) };
	private final JoystickMapper stickMapper = new JoystickMapper();
	private JoystickView stickView;
	private boolean stickEnabled;
	/** 正在推摇杆的手指，同一时间只认一根 */
	private int stickPointer = NO_POINTER;
	/** 摇杆视图左上角在容器里的位置，手指落下时算一次 */
	private float stickLeft;
	private float stickTop;

	private static final int NO_POINTER = -1;

	public GamepadTouchHandler(ViewGroup area) {
		this.area = area;
		this.vibrator = (Vibrator) area.getContext().getSystemService(Service.VIBRATOR_SERVICE);
	}

	/** 设置摇杆视图，它占的区域就是摇杆的触摸范围 */
	public void setJoystick(JoystickView view) {
		this.stickView = view;
	}

	/** 开关数字摇杆。切换前会松开所有按钮 */
	public void setJoystickEnabled(boolean enabled) {
		if (stickEnabled != enabled) {
			releaseAll();
			stickEnabled = enabled;
		}
	}

	/** 注册一个按钮视图，name 为协议按钮名，见 {@link IBlueToothConst} */
	public void addButton(View view, String name) {
		buttons.add(new Btn(view, name));
	}

	public void setVibrate(boolean vibrate) {
		this.vibrate = vibrate;
	}

	@Override
	public boolean onTouch(View v, MotionEvent e) {
		switch (e.getActionMasked()) {
		case MotionEvent.ACTION_DOWN:
		case MotionEvent.ACTION_POINTER_DOWN: {
			int idx = e.getActionIndex();
			if (!stickDown(e.getPointerId(idx), e.getX(idx), e.getY(idx))) {
				moveTo(e.getPointerId(idx), hit(e.getX(idx), e.getY(idx)));
			}
			break;
		}
		case MotionEvent.ACTION_MOVE:
			for (int i = 0; i < e.getPointerCount(); i++) {
				if (e.getPointerId(i) == stickPointer) {
					stickMove(e.getX(i), e.getY(i));
				} else {
					moveTo(e.getPointerId(i), hit(e.getX(i), e.getY(i)));
				}
			}
			break;
		case MotionEvent.ACTION_UP:
		case MotionEvent.ACTION_POINTER_UP: {
			int id = e.getPointerId(e.getActionIndex());
			if (id == stickPointer) {
				stickUp();
			} else {
				moveTo(id, null);
				pointerToBtn.remove(id);
			}
			break;
		}
		case MotionEvent.ACTION_CANCEL:
			releaseAll();
			break;
		}
		return true;
	}

	/** 松开所有按钮，界面离开前台时调用，避免电脑端按键卡住 */
	public void releaseAll() {
		for (int i = 0; i < pointerToBtn.size(); i++) {
			Btn b = pointerToBtn.valueAt(i);
			if (b != null) {
				release(b);
			}
		}
		pointerToBtn.clear();
		stickUp();
	}

	/** 手指落在摇杆区域且摇杆空闲时，这根手指归摇杆，以落点为圆心 */
	private boolean stickDown(int pointerId, float x, float y) {
		if (!stickEnabled || stickView == null || stickPointer != NO_POINTER
				|| stickView.getVisibility() != View.VISIBLE) {
			return false;
		}
		tmp.set(0, 0, stickView.getWidth(), stickView.getHeight());
		area.offsetDescendantRectToMyCoords(stickView, tmp);
		if (!tmp.contains((int) x, (int) y)) {
			return false;
		}
		stickPointer = pointerId;
		stickLeft = tmp.left;
		stickTop = tmp.top;
		stickMapper.setRadius(stickView.getStickRadius());
		stickMapper.start(x, y);
		stickView.showAt(x - stickLeft, y - stickTop);
		return true;
	}

	/** 只发有变化的方向：先松开离开的，再按下新进入的 */
	private void stickMove(float x, float y) {
		if (stickMapper.move(x, y)) {
			int released = stickMapper.getReleased();
			int pressed = stickMapper.getPressed();
			for (int i = 0; i < stickButtons.length; i++) {
				if ((released & JoystickMapper.DIRECTIONS[i]) != 0) {
					release(stickButtons[i]);
				}
			}
			for (int i = 0; i < stickButtons.length; i++) {
				if ((pressed & JoystickMapper.DIRECTIONS[i]) != 0) {
					press(stickButtons[i]);
				}
			}
		}
		stickView.setKnob(stickMapper.getKnobX(), stickMapper.getKnobY(), stickMapper.getHeld());
	}

	/** 摇杆手指抬起或被取消：松开还按着的方向，底座回到默认位置 */
	private void stickUp() {
		if (stickPointer == NO_POINTER) {
			return;
		}
		stickPointer = NO_POINTER;
		int held = stickMapper.reset();
		for (int i = 0; i < stickButtons.length; i++) {
			if ((held & JoystickMapper.DIRECTIONS[i]) != 0) {
				release(stickButtons[i]);
			}
		}
		stickView.hide();
	}

	private void moveTo(int pointerId, Btn target) {
		Btn current = pointerToBtn.get(pointerId);
		if (current == target) {
			return;
		}
		if (current != null) {
			release(current);
		}
		pointerToBtn.put(pointerId, target);
		if (target != null) {
			press(target);
		}
	}

	private void press(Btn b) {
		if (b.holders++ == 0) {
			connection.sendButton(b.name, IBlueToothConst.toPress);
			if (b.view != null) {
				b.view.setPressed(true);
			}
			if (vibrate && vibrator != null) {
				vibrator.vibrate(50);
			}
		}
	}

	private void release(Btn b) {
		if (b.holders > 0 && --b.holders == 0) {
			connection.sendButton(b.name, IBlueToothConst.toRelease);
			if (b.view != null) {
				b.view.setPressed(false);
			}
		}
	}

	/** 返回坐标（相对容器）所在的按钮 */
	private Btn hit(float x, float y) {
		for (Btn b : buttons) {
			if (b.view.getVisibility() != View.VISIBLE) {
				continue;
			}
			tmp.set(0, 0, b.view.getWidth(), b.view.getHeight());
			area.offsetDescendantRectToMyCoords(b.view, tmp);
			if (tmp.contains((int) x, (int) y)) {
				return b;
			}
		}
		return null;
	}
}
