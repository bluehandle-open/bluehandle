package com.whyun.event;

/**
 * 数字摇杆的方向计算：把手指相对圆心的偏移换算成要按住的方向键。
 * <p>
 * 圆心是手指落下的位置（浮动圆心）。离圆心超过按下线才开始按键，退回回中线以内才全部松开；
 * 一圈分成 8 个 45° 的扇区，正向按一个键，斜向按两个键，越过扇区边界一定角度才换扇区。
 * 两处回差都是为了手指停在分界线附近时按键不来回跳。
 * <p>
 * 不依赖 android.*，可以直接在电脑上跑单测。坐标系与屏幕一致：x 向右、y 向下。
 */
public class JoystickMapper {

	public static final int UP = 1;
	public static final int RIGHT = 2;
	public static final int DOWN = 4;
	public static final int LEFT = 8;
	/** 遍历方向用 */
	public static final int[] DIRECTIONS = { UP, RIGHT, DOWN, LEFT };

	/** 按下线：离圆心超过半径的这个比例才开始按键 */
	public static final float PRESS_RATIO = 0.18f;
	/** 回中线：按键中退回这个比例以内才松开全部 */
	public static final float RELEASE_RATIO = 0.14f;
	/** 扇区回差：越过扇区边界这么多度才换扇区 */
	public static final float SECTOR_HYSTERESIS_DEG = 4f;

	private static final float SECTOR_DEG = 45f;
	/** 扇区 0 为正上，顺时针排列 */
	private static final int[] SECTOR_MASK = { UP, UP | RIGHT, RIGHT, RIGHT | DOWN, DOWN, DOWN | LEFT, LEFT,
			LEFT | UP };

	private float radius = 1f;
	private float centerX;
	private float centerY;
	/** 当前扇区，-1 表示在死区内 */
	private int sector = -1;
	private int held;
	private int released;
	private int pressed;
	private float knobX;
	private float knobY;

	/** 摇杆半径（像素），推到这个距离算推满 */
	public void setRadius(float radius) {
		this.radius = Math.max(1f, radius);
	}

	public float getRadius() {
		return radius;
	}

	/** 手指落下：以落点为圆心。调用前若还有按住的方向，先用 {@link #reset()} 取出并松开 */
	public void start(float x, float y) {
		centerX = x;
		centerY = y;
		sector = -1;
		held = 0;
		released = 0;
		pressed = 0;
		knobX = 0;
		knobY = 0;
	}

	/**
	 * 手指移动到 (x, y)。
	 *
	 * @return 按住的方向是否有变化；有变化时用 {@link #getReleased()} 和 {@link #getPressed()} 取本次要松开和要按下的方向，
	 *         发送时先松开、再按下
	 */
	public boolean move(float x, float y) {
		float dx = x - centerX;
		float dy = y - centerY;
		float dist = (float) Math.sqrt(dx * dx + dy * dy);
		if (dist > radius) {
			knobX = dx * radius / dist;
			knobY = dy * radius / dist;
		} else {
			knobX = dx;
			knobY = dy;
		}

		if (sector < 0) {
			if (dist > radius * PRESS_RATIO) {
				sector = nearestSector(angleOf(dx, dy));
			}
		} else if (dist < radius * RELEASE_RATIO) {
			sector = -1;
		} else {
			float angle = angleOf(dx, dy);
			float off = Math.abs(normalize(angle - sector * SECTOR_DEG));
			if (off > SECTOR_DEG / 2 + SECTOR_HYSTERESIS_DEG) {
				sector = nearestSector(angle);
			}
		}

		int target = sector < 0 ? 0 : SECTOR_MASK[sector];
		released = held & ~target;
		pressed = target & ~held;
		held = target;
		return (released | pressed) != 0;
	}

	/** 手指抬起、触摸被取消或断线：返回还按着的方向（调用方负责松开），并回到未按下状态 */
	public int reset() {
		int was = held;
		sector = -1;
		held = 0;
		released = 0;
		pressed = 0;
		knobX = 0;
		knobY = 0;
		return was;
	}

	/** 最近一次 {@link #move} 要松开的方向 */
	public int getReleased() {
		return released;
	}

	/** 最近一次 {@link #move} 要按下的方向 */
	public int getPressed() {
		return pressed;
	}

	/** 当前按住的方向 */
	public int getHeld() {
		return held;
	}

	public float getCenterX() {
		return centerX;
	}

	public float getCenterY() {
		return centerY;
	}

	/** 摇杆头相对圆心的偏移，超出半径时停在边缘 */
	public float getKnobX() {
		return knobX;
	}

	public float getKnobY() {
		return knobY;
	}

	/** 正上为 0°，顺时针增加，范围 [0, 360) */
	private static float angleOf(float dx, float dy) {
		float deg = (float) Math.toDegrees(Math.atan2(dx, -dy));
		return deg < 0 ? deg + 360f : deg;
	}

	private static int nearestSector(float angle) {
		return Math.round(angle / SECTOR_DEG) % 8;
	}

	/** 把角度差折算到 (-180, 180] */
	private static float normalize(float deg) {
		while (deg > 180f) {
			deg -= 360f;
		}
		while (deg <= -180f) {
			deg += 360f;
		}
		return deg;
	}
}
