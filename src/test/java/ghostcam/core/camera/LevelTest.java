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
		assertEquals(71.62, level.frame(1.0 / 60));
		level.tick(72.62, true);
		double before = level.frame(1.0 / 60);
		assertTrue(before < 71.8, "no jump, was " + before);
		for (int i = 0; i < 60; i++) {
			double next = level.frame(1.0 / 60);
			assertTrue(next >= before && next - before < 0.12, "no jerk, was " + (next - before));
			before = next;
		}
		assertEquals(72.62, before, 0.01);
	}

	@Test
	void afterACutItIsThereAtOnce() {
		level.tick(71.62, true);
		level.frame(1.0 / 60);
		level.tick(75.62, true);
		level.cut();
		assertEquals(75.62, level.frame(1.0 / 60));
	}
}
