package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.director.Shot.Kind;
import ghostcam.core.geom.Pos;
import org.junit.jupiter.api.Test;

class FramingTest {
	private static final Pos EYES = new Pos(10, 65, 20);

	private static void assertAt(double x, double y, double z, Pos is) {
		assertEquals(x, is.x(), 0.001);
		assertEquals(y, is.y(), 0.001);
		assertEquals(z, is.z(), 0.001);
	}

	@Test
	void chaseIsBehindAndAbove() {
		// The target looks south, to +z.
		assertAt(10, 68, 12, Framing.place(new Shot(Kind.CHASE, 0, 0, 8, 3, 0, 5), EYES, 0));
		assertAt(14, 65.5, 20, Framing.place(new Shot(Kind.SIDE, 0, 90, 4, 0.5, 0, 5), EYES, 0));
		assertAt(14, 65.5, 20, Framing.place(new Shot(Kind.SIDE, 0, 0, 4, 0.5, 0, 5), EYES, 90));
	}

	@Test
	void orbitHasItsDistanceFromTheEyes() {
		Pos at = Framing.place(new Shot(Kind.ORBIT, 0, 0, 5, 2.5, 12, 5), EYES, 0);
		assertEquals(5, Math.hypot(at.y() - 65, at.z() - 20), 0.001);
	}

	@Test
	void whatIsNearFillsThePicture() {
		double ravager = Framing.filled(1.95, 2.2, 1.2, 70, 16 / 9.0);
		assertTrue(ravager > 0.5 && ravager < 0.8, "a ravager in reach, was " + ravager);
		assertTrue(Framing.filled(0.6, 1.95, 2.5, 70, 16 / 9.0) < 0.1, "a zombie a few steps away");
		assertEquals(1, Framing.filled(2, 2, 0, 70, 16 / 9.0), 0.001);
	}

	@Test
	void wallsMayTakeALittle() {
		assertTrue(Framing.roomy(7, 10));
		assertFalse(Framing.roomy(6.9, 10));
		assertFalse(Framing.squeezed(4.5, 10));
		assertTrue(Framing.squeezed(4.4, 10));
	}

	@Test
	void farTargetIsADot() {
		double height = Framing.part(1.8, 10, 90);
		assertEquals(0.09, height, 0.001);
		assertTrue(Framing.big(0.08));
		assertFalse(Framing.big(0.079));
		assertFalse(Framing.lost(0.065));
		assertTrue(Framing.lost(0.064));
		assertTrue(Framing.big(Framing.part(1.8, 16, 70)));
		assertFalse(Framing.big(Framing.part(1.8, 17, 70)));
	}

	@Test
	void aLowAimLeavesTheHeadInThePicture() {
		assertEquals(12, Framing.aimBelow(12, 0), 1e-9, "there is room");
		assertEquals(Framing.HEAD_ROOM - 20, Framing.aimBelow(14, 20), 1e-9, "she jumps, and the picture is late already");
		assertEquals(0, Framing.aimBelow(14, 30), 1e-9, "it never turns further up than without");
		assertEquals(-3, Framing.aimBelow(-3, 30), 1e-9);
	}
}
