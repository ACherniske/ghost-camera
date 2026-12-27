package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.geom.Pos;
import org.junit.jupiter.api.Test;

class TrailTest {
	private final Trail trail = new Trail();
	private Pos now = new Pos(0, 65, 0);

	private void walk(double x, double y, double z) {
		Pos from = now;
		double length = Math.hypot(Math.hypot(x, y), z);
		for (double d = 0.2; d <= length + 1e-9; d += 0.2) {
			now = new Pos(from.x() + x * d / length, from.y() + y * d / length, from.z() + z * d / length);
			trail.add(now);
		}
	}

	@Test
	void straightBackOnAStraightWay() {
		walk(0, 0, 10);
		Pos at = trail.back(now, 4);
		assertEquals(0, at.x(), 1e-6);
		assertEquals(6, at.z(), 0.01);
		assertTrue(trail.reaches(4));
	}

	@Test
	void goesRoundTheCornerSheWentRound() {
		walk(0, 0, 10);
		walk(6, 0, 0);
		Pos at = trail.back(now, 9);
		assertEquals(0, at.x(), 0.2);
		assertEquals(7, at.z(), 0.3);
	}

	@Test
	void isBelowHerOnTheWayUp() {
		walk(0, 0, 8);
		walk(0, 6, 6);
		assertEquals(now.y() - 4 * Math.sqrt(0.5), trail.back(now, 4).y(), 0.05);
	}

	@Test
	void movesWithoutJumps() {
		walk(0, 0, 10);
		Pos before = trail.back(now, 4);
		for (int i = 0; i < 40; i++) {
			walk(i < 20 ? 0.2 : 0, 0, i < 20 ? 0 : 0.2);
			Pos at = trail.back(now, 4);
			double step = Math.hypot(at.x() - before.x(), at.z() - before.z());
			assertTrue(step < 0.35, "a step of " + step);
			before = at;
		}
	}

	@Test
	void aTeleportIsNoWay() {
		walk(0, 0, 10);
		now = new Pos(100, 65, 0);
		trail.add(now);
		assertFalse(trail.reaches(1));
		assertEquals(100, trail.back(now, 4).x(), 1e-6);
	}

	@Test
	void theOldestIsForgotten() {
		walk(0, 0, 100);
		assertTrue(trail.reaches(20));
		assertFalse(trail.reaches(26));
	}

	/** A picture between two ticks shows her a little behind her newest place. */
	@Test
	void isSteadyBetweenTwoTicks() {
		walk(0, 0, 10);
		Pos before = trail.back(new Pos(0, 65, 9.6), 4);
		for (double z = 9.62; z <= 10; z += 0.02) {
			Pos at = trail.back(new Pos(0, 65, z), 4);
			assertEquals(0.02, at.z() - before.z(), 0.001, "at " + z);
			before = at;
		}
	}

	@Test
	void isSteadyWhileThePictureIsStillHigherUp() {
		var down = new Trail();
		Pos before = null;
		Pos last = null;
		for (int tick = 0; tick < 60; tick++) {
			var at = new Pos(94 + tick * 0.28, 90 - tick * 0.28, -46);
			down.add(at);
			for (int i = 1; before != null && tick > 30 && i <= 3; i++) {
				// The eyes in the picture come down a little later.
				var now = new Pos(before.x() + 0.28 * i / 3, before.y() - 0.28 * i / 3 + 0.5, -46);
				Pos camera = down.back(now, 4);
				if (last != null) {
					assertEquals(0.28 / 3, camera.x() - last.x(), 0.05, "at " + tick + " " + i);
				}
				last = camera;
			}
			before = at;
		}
	}

	@Test
	void isSteadyInAFall() {
		walk(0, 0, 10);
		double y = now.y();
		double most = 0;
		Pos before = trail.back(now, 4);
		for (int tick = 0; tick < 20; tick++) {
			trail.add(new Pos(0, y - (tick + 1) * 0.5, now.z()));
			for (int frame = 0; frame < 3; frame++) {
				// A picture is a little late.
				double shown = Math.min(y, y - (tick - 1 + (frame + 1) / 3.0) * 0.5);
				Pos at = trail.back(new Pos(0, shown, now.z()), 4);
				most = Math.max(most, distance(before, at));
				before = at;
			}
		}
		// Twice as far as she falls in a picture, once: over the edge the way is aslant.
		assertTrue(most < 0.35, "a step of " + most);
	}

	private static double distance(Pos a, Pos b) {
		return Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
	}
}
