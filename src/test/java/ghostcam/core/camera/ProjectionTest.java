package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.geom.Pos;
import org.junit.jupiter.api.Test;

class ProjectionTest {
	private static void assertAt(double x, double y, Pos at, CameraPose camera, double aspect) {
		var point = Projection.of(at, camera, 90, aspect).orElseThrow();
		assertEquals(x, point.x(), 1e-6);
		assertEquals(y, point.y(), 1e-6);
	}

	@Test
	void whatIsLookedAtIsInTheMiddle() {
		assertAt(0, 0, new Pos(0, 64, 10), new CameraPose(new Pos(0, 64, 0), 0, 0), 2);
		assertAt(0, 0, new Pos(-7, 57, 0), new CameraPose(new Pos(0, 64, 0), 90, 45), 2);
	}

	@Test
	void westIsRightOfWhoLooksSouth() {
		assertAt(0.5, 0, new Pos(-10, 64, 10), new CameraPose(new Pos(0, 64, 0), 0, 0), 2);
		assertAt(-0.5, 0.5, new Pos(10, 69, 10), new CameraPose(new Pos(0, 64, 0), 0, 0), 2);
	}

	@Test
	void whatIsBehindIsNotSeen() {
		assertTrue(Projection.of(new Pos(0, 64, -5), new CameraPose(new Pos(0, 64, 0), 0, 0), 90, 2).isEmpty());
	}
}
