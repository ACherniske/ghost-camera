package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LevelTest {
	private final Level level = new Level();

	@Test
	void aJumpChangesNothing() {
		level.tick(71.62, true);
		for (double up : new double[] {0.42, 0.75, 1.0, 1.17, 1.25, 1.18, 1.02, 0.79, 0.49, 0.12}) {
			assertEquals(71.62, level.tick(71.62 + up, false));
		}
		assertEquals(71.62, level.tick(71.62, true));
	}

	@Test
	void aStepUpAndAFallCount() {
		level.tick(71.62, true);
		level.tick(72.8, false);
		assertEquals(72.62, level.tick(72.62, true));
		assertEquals(71.9, level.tick(71.9, false), "falls along");
		assertEquals(60, level.tick(60, false));
	}

	@Test
	void whoFliesUpIsFollowed() {
		level.tick(71.62, true);
		assertTrue(level.tick(80, false) > 78);
	}

	@Test
	void picturesGoThereSmoothly() {
		level.tick(71.62, true);
		assertEquals(71.62, level.frame(1.0 / 60, 1));
		level.tick(72.62, true);
		double before = level.frame(1.0 / 60, 1);
		assertTrue(before < 71.8, "no jump, was " + before);
		for (int i = 0; i < 60; i++) {
			double next = level.frame(1.0 / 60, 1);
			assertTrue(next >= before && next - before < 0.12, "no jerk, was " + (next - before));
			before = next;
		}
		assertEquals(72.62, before, 0.01);
	}

	@Test
	void afterACutItIsThereAtOnce() {
		level.tick(71.62, true);
		level.frame(1.0 / 60, 1);
		level.tick(75.62, true);
		level.cut();
		assertEquals(75.62, level.frame(1.0 / 60, 1));
	}

	@Test
	void whoGoesOnUpIsNotKeptAtArmsLength() {
		level.tick(71.62, true);
		double eyes = 71.62;
		for (int i = 0; i < 12; i++) {
			eyes += 0.5;
			level.tick(eyes, false);
		}
		assertEquals(eyes, level.tick(eyes, false), 0.1, "that was no jump");
	}

	@Test
	void aPictureKeepsUpWithAFall() {
		double eyes = 71.62;
		level.tick(eyes, true);
		level.frame(1.0 / 60, 1);
		double fall = 0;
		for (int i = 0; i < 40; i++) {
			fall = Math.min(1.5, fall + 0.08);
			double before = eyes;
			eyes -= fall;
			level.tick(eyes, true);
			for (int f = 1; f <= 3; f++) {
				double there = before + (eyes - before) * f / 3;
				double shown = level.frame(1.0 / 60, f / 3f);
				assertTrue(shown - there < 1.05, "never far behind, was " + (shown - there));
				if (i > 20) {
					assertEquals(there, shown, 0.25);
				}
			}
		}
	}

	@Test
	void aJumpIsNoFallButACartDownASlopeIs() {
		var jumps = new Level();
		for (int i = 0; i < 40; i++) {
			double part = i % 12 / 12.0;
			jumps.tick(70 + 5 * part * (1 - part), i % 12 == 0);
			assertEquals(0, jumps.speed(), 0.1);
		}
		var cart = new Level();
		for (int i = 0; i < 20; i++) {
			cart.tick(70 - 0.4 * i, true);
		}
		assertTrue(cart.speed() < -5, "was " + cart.speed());
	}
}
