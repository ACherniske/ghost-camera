package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.geom.Pos;
import org.junit.jupiter.api.Test;

class StepsAsideTest {
	private static final Reveal.Room OPEN = StepsAsideTest::distance;

	private double least = 9;
	private double step;

	private static double distance(Pos a, Pos b) {
		return Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
	}

	/** She runs along z past x = beside for three seconds, and jumps from {@code jumps} on. */
	private Pos run(double beside, double jumps, Reveal.Room room) {
		var aside = new StepsAside();
		Pos at = new Pos(0, 0.9, 0);
		for (int i = 0; i < 180; i++) {
			double z = -10 + 7 * i / 60.0;
			Pos eyes = new Pos(beside, 1.6 + (z > jumps ? Math.min(1.2, (z - jumps) * 0.8) : 0), z);
			Pos to = aside.frame(at, eyes, 1 / 60.0, room);
			step = Math.max(step, distance(at, to));
			at = to;
			least = Math.min(least, distance(at, eyes));
		}
		return at;
	}

	@Test
	void staysWhereNobodyRunsIntoIt() {
		assertEquals(new Pos(0, 0.9, 0), run(1.6, 100, OPEN));
	}

	@Test
	void stepsAsideSoftlyForWhoRunsAtIt() {
		Pos at = run(0.2, 100, OPEN);
		assertTrue(least > 1.4, "as near as " + least);
		assertTrue(at.x() < -1 && Math.abs(at.z()) < 0.1, "to its own side, was " + at);
		assertTrue(step < 0.2, "in steps of " + step);
	}

	@Test
	void risesWithWhoJumpsOverIt() {
		Pos at = run(0.2, -3, OPEN);
		assertTrue(least > 1.4 && at.y() > 1.7, "as near as " + least + " at " + at);
	}

	@Test
	void goesToTheOtherSideWhereAWallIs() {
		Reveal.Room wall = (from, to) -> to.x() < -0.5 && from.x() >= -0.5 ? distance(from, to) * (from.x() + 0.5) / (from.x() - to.x()) : distance(from, to);
		Pos at = run(0.2, 100, wall);
		assertTrue(at.x() > 1.4 && least > 1.2, "as near as " + least + " at " + at);
	}

	/** Right beside it there is a pillar: behind that it would not see her any more. */
	@Test
	void doesNotStepBehindAPillar() {
		Reveal.Room pillar = (from, to) -> {
			for (int i = 0; i <= 400; i++) {
				double part = i / 400.0;
				double x = from.x() + (to.x() - from.x()) * part;
				double z = from.z() + (to.z() - from.z()) * part;
				if (x < -0.5 && x > -2.5 && z < -1 && z > -2) {
					return distance(from, to) * part;
				}
			}
			return distance(from, to);
		};
		var aside = new StepsAside();
		Pos at = new Pos(0, 0.9, 0);
		for (int i = 0; i < 90; i++) {
			Pos eyes = new Pos(0.2, 1.6, -10 + 7 * i / 60.0);
			at = aside.frame(at, eyes, 1 / 60.0, pillar);
			assertTrue(pillar.clear(eyes, at) >= distance(eyes, at) - 0.01, "hidden at " + at + " from " + eyes);
		}
		assertTrue(at.x() > 1, "it goes to the other side, was " + at);
	}
}
