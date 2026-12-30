package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.director.Shot.End;
import ghostcam.core.director.Shot.Kind;
import org.junit.jupiter.api.Test;

class MovingShotTest {
	private static final Shot CRANE = new Shot(Kind.CRANE, 0, 20, 4, -0.5, 3, 6, new End(14, 7.5));

	@Test
	void aStillShotStays() {
		Shot still = new Shot(Kind.HERO, 0, 150, 3, -1, 0, 6);
		assertSame(still, still.after(3));
	}

	@Test
	void aCraneGoesFromOneEndToTheOtherAndRests() {
		assertEquals(4, CRANE.after(0).distance(), 1e-9);
		assertEquals(-0.5, CRANE.after(0).height(), 1e-9);
		assertEquals(9, CRANE.after(6 * 0.85 / 2).distance(), 1e-9);
		assertEquals(3.5, CRANE.after(6 * 0.85 / 2).height(), 1e-9);
		assertEquals(14, CRANE.after(5.2).distance(), 1e-9);
		assertEquals(7.5, CRANE.after(60).height(), 1e-9);
		assertEquals(20, CRANE.after(3).yawOffset());
	}

	@Test
	void aCraneNeverJerks() {
		double before = CRANE.after(0).distance();
		double fastest = 0;
		for (double t = 0.05; t < 6; t += 0.05) {
			double now = CRANE.after(t).distance();
			assertTrue(now >= before - 1e-9, "only outwards");
			fastest = Math.max(fastest, now - before);
			before = now;
		}
		assertTrue(CRANE.after(0.05).distance() - 4 < 0.02, "sets off gently");
		assertTrue(fastest < 0.16, "was " + fastest * 20 + " blocks a second");
	}

	/** From behind her over her head to before her face, without a quick turn. */
	@Test
	void aPassGoesOverHerWithoutAWhip() {
		Shot pass = new Shot(Kind.PASS_OVER, 0, 24, 4.4, 0.7, 0, 6, new End(3.4, 0.2));
		assertEquals(24, pass.after(0).yawOffset(), 1e-9);
		assertEquals(4.4, pass.after(0).distance(), 1e-9);
		assertTrue(pass.after(6).yawOffset() > 145, "looks back at her, was " + pass.after(6).yawOffset());
		assertEquals(0.2, pass.after(6).height(), 1e-9);
		double before = 24;
		double highest = 0;
		for (double t = 0.05; t < 6; t += 0.05) {
			Shot now = pass.after(t);
			assertTrue(now.yawOffset() >= before - 1e-9 && now.yawOffset() - before < 4, "turns by " + (now.yawOffset() - before) + " in a tick");
			assertTrue(Math.hypot(now.distance(), now.height()) > 1.7, "never in her face");
			highest = Math.max(highest, now.height());
			before = now.yawOffset();
		}
		assertTrue(highest > 1.2, "over her, was " + highest);
	}
}
