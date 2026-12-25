package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Pos;
import org.junit.jupiter.api.Test;

class GlideTest {
	private static final CameraPose FROM = new CameraPose(new Pos(0, 60, 0), 170, 0);
	private static final CameraPose TO = new CameraPose(new Pos(10, 80, -30), -170, 40);
	private static final double SECONDS = 4;
	private static final Glide GLIDE = new Glide(FROM, 70, TO, 30, SECONDS);

	@Test
	void startsAndEndsExactly() {
		assertEquals(FROM, GLIDE.pose(0));
		assertEquals(70, GLIDE.fov(0));
		assertEquals(TO, GLIDE.pose(SECONDS));
		assertEquals(30, GLIDE.fov(SECONDS));
		assertEquals(TO, GLIDE.pose(SECONDS + 5));
		assertEquals(30, GLIDE.fov(SECONDS + 5));
	}

	@Test
	void halfwayIsInTheMiddle() {
		CameraPose half = GLIDE.pose(SECONDS / 2);
		assertEquals(5, half.pos().x(), 1e-6);
		assertEquals(70, half.pos().y(), 1e-6);
		assertEquals(-15, half.pos().z(), 1e-6);
		assertEquals(20, half.pitch(), 1e-3);
		assertEquals(50, GLIDE.fov(SECONDS / 2), 1e-6);
	}

	@Test
	void turnsTheShortWay() {
		assertEquals(0, Math.IEEEremainder(GLIDE.pose(SECONDS / 2).yaw() - 180, 360), 1e-3);
	}

	@Test
	void startsAndStopsSoftly() {
		double tenth = SECONDS / 10;
		assertTrue(GLIDE.pose(tenth).pos().x() < 0.5, "slow at first");
		assertTrue(GLIDE.pose(9 * tenth).pos().x() > 9.5, "slow at the end");
	}
}
