package com.whyun.event;

import static com.whyun.event.JoystickMapper.DOWN;
import static com.whyun.event.JoystickMapper.LEFT;
import static com.whyun.event.JoystickMapper.RIGHT;
import static com.whyun.event.JoystickMapper.UP;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class JoystickMapperTest {

	private static final float R = 100f;
	private static final float CX = 500f;
	private static final float CY = 300f;

	private JoystickMapper mapper;

	@Before
	public void setUp() {
		mapper = new JoystickMapper();
		mapper.setRadius(R);
		mapper.start(CX, CY);
	}

	/** 按"正上为 0°、顺时针"的角度和占半径的比例移动手指 */
	private boolean moveTo(float deg, float ratio) {
		double rad = Math.toRadians(deg);
		float x = CX + (float) (Math.sin(rad) * R * ratio);
		float y = CY - (float) (Math.cos(rad) * R * ratio);
		return mapper.move(x, y);
	}

	@Test
	public void staysIdleInsidePressLine() {
		assertFalse(moveTo(0, 0.10f));
		assertFalse(moveTo(90, 0.17f));
		assertEquals(0, mapper.getHeld());
	}

	@Test
	public void pressesAfterCrossingPressLine() {
		assertTrue(moveTo(0, 0.19f));
		assertEquals(UP, mapper.getPressed());
		assertEquals(0, mapper.getReleased());
		assertEquals(UP, mapper.getHeld());
	}

	@Test
	public void keepsHoldingBetweenTheTwoLines() {
		moveTo(0, 0.5f);
		// 退到按下线以内、回中线以外：仍然按着
		assertFalse(moveTo(0, 0.16f));
		assertEquals(UP, mapper.getHeld());
		// 在两条线之间来回晃，不产生任何按键变化
		assertFalse(moveTo(0, 0.15f));
		assertFalse(moveTo(0, 0.17f));
	}

	@Test
	public void releasesInsideReleaseLine() {
		moveTo(0, 0.5f);
		assertTrue(moveTo(0, 0.13f));
		assertEquals(UP, mapper.getReleased());
		assertEquals(0, mapper.getPressed());
		assertEquals(0, mapper.getHeld());
		// 回中后要重新越过按下线才再按
		assertFalse(moveTo(0, 0.16f));
		assertTrue(moveTo(0, 0.19f));
		assertEquals(UP, mapper.getHeld());
	}

	@Test
	public void eightSectors() {
		int[] expected = { UP, UP | RIGHT, RIGHT, RIGHT | DOWN, DOWN, DOWN | LEFT, LEFT, LEFT | UP };
		for (int i = 0; i < 8; i++) {
			mapper.start(CX, CY);
			moveTo(i * 45, 0.8f);
			assertEquals("sector " + i, expected[i], mapper.getHeld());
		}
	}

	@Test
	public void firstSectorHasNoHysteresis() {
		// 从死区推出来时按最近的扇区算，边界就是 22.5°
		moveTo(22f, 0.8f);
		assertEquals(UP, mapper.getHeld());
		mapper.start(CX, CY);
		moveTo(23f, 0.8f);
		assertEquals(UP | RIGHT, mapper.getHeld());
	}

	@Test
	public void sectorBoundaryNeedsFourDegreesBeyond() {
		moveTo(0, 0.8f);
		// 边界在 22.5°，越过不到 4° 不换
		assertFalse(moveTo(26f, 0.8f));
		assertEquals(UP, mapper.getHeld());
		// 越过 4° 以上才换到右上：只多按一个右，上一直按着
		assertTrue(moveTo(27f, 0.8f));
		assertEquals(RIGHT, mapper.getPressed());
		assertEquals(0, mapper.getReleased());
		assertEquals(UP | RIGHT, mapper.getHeld());
		// 往回拉，同样要越过另一侧 4°（18.5° 以内）才换回去
		assertFalse(moveTo(19f, 0.8f));
		assertEquals(UP | RIGHT, mapper.getHeld());
		assertTrue(moveTo(18f, 0.8f));
		assertEquals(RIGHT, mapper.getReleased());
		assertEquals(0, mapper.getPressed());
		assertEquals(UP, mapper.getHeld());
	}

	@Test
	public void boundaryHysteresisAcrossZeroDegrees() {
		moveTo(315f, 0.8f);
		assertEquals(LEFT | UP, mapper.getHeld());
		// 左上与上的边界在 337.5°
		assertFalse(moveTo(341f, 0.8f));
		assertTrue(moveTo(342f, 0.8f));
		assertEquals(LEFT, mapper.getReleased());
		assertEquals(UP, mapper.getHeld());
		// 跨过 0° 继续顺时针，仍在"上"扇区内
		assertFalse(moveTo(10f, 0.8f));
		assertEquals(UP, mapper.getHeld());
	}

	@Test
	public void wobbleOnBoundaryDoesNotFlip() {
		moveTo(0, 0.8f);
		for (int i = 0; i < 20; i++) {
			assertFalse(moveTo(i % 2 == 0 ? 21f : 24f, 0.8f));
		}
		assertEquals(UP, mapper.getHeld());
	}

	@Test
	public void diagonalToCardinalOnlyReleasesOneKey() {
		moveTo(45f, 0.8f);
		assertEquals(UP | RIGHT, mapper.getHeld());
		assertTrue(moveTo(90f, 0.8f));
		assertEquals(UP, mapper.getReleased());
		assertEquals(0, mapper.getPressed());
		assertEquals(RIGHT, mapper.getHeld());
	}

	@Test
	public void flickToOppositeDiagonalSwapsBothKeys() {
		moveTo(45f, 1f);
		assertTrue(moveTo(225f, 1f));
		assertEquals(UP | RIGHT, mapper.getReleased());
		assertEquals(DOWN | LEFT, mapper.getPressed());
		assertEquals(DOWN | LEFT, mapper.getHeld());
	}

	@Test
	public void beyondRadiusKeepsDirectionAndClampsKnob() {
		assertTrue(moveTo(90f, 3f));
		assertEquals(RIGHT, mapper.getHeld());
		assertEquals(R, mapper.getKnobX(), 0.01f);
		assertEquals(0f, mapper.getKnobY(), 0.01f);
	}

	@Test
	public void knobFollowsFingerInsideRadius() {
		mapper.move(CX + 30f, CY - 40f);
		assertEquals(30f, mapper.getKnobX(), 0.01f);
		assertEquals(-40f, mapper.getKnobY(), 0.01f);
	}

	@Test
	public void resetReturnsHeldAndClears() {
		moveTo(135f, 0.8f);
		assertEquals(RIGHT | DOWN, mapper.reset());
		assertEquals(0, mapper.getHeld());
		assertEquals(0, mapper.reset());
		// reset 之后同一位置不会被当成"已经按着"
		assertTrue(moveTo(135f, 0.8f));
		assertEquals(RIGHT | DOWN, mapper.getPressed());
	}

	@Test
	public void startMovesTheCenter() {
		moveTo(0, 0.8f);
		mapper.reset();
		mapper.start(CX + 200f, CY + 50f);
		assertFalse(mapper.move(CX + 200f, CY + 50f));
		assertTrue(mapper.move(CX + 200f - 80f, CY + 50f));
		assertEquals(LEFT, mapper.getHeld());
	}

	@Test
	public void radiusScalesTheThresholds() {
		mapper.setRadius(200f);
		mapper.start(CX, CY);
		// 30px 在半径 100 时超过按下线，在半径 200 时没有
		assertFalse(mapper.move(CX + 30f, CY));
		assertTrue(mapper.move(CX + 37f, CY));
		assertEquals(RIGHT, mapper.getHeld());
	}
}
