package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ClimbTest {
	private final Climb climb = new Climb();

	/** Half a block every four ticks. */
	private double stairs(double from, double by, int steps) {
		double last = 0;
		for (int i = 0; i <= steps * 4; i++) {
			last = climb.tick(from + by * (i / 4), true);
		}
		return last;
	}

	@Test
	void stairsAreToldBothWays() {
		assertTrue(stairs(64, 0.5, 8) > 1);
		climb.reset();
		assertTrue(stairs(64, -0.5, 8) < -1);
	}

	@Test
	void aBlockOrTwoIsNoStair() {
		assertEquals(0, stairs(64, 1, 2));
		for (int i = 0; i < 40; i++) {
			climb.tick(66, true);
		}
		assertEquals(0, stairs(66, 1, 2), "nor two more later");
	}

	@Test
	void unevenGroundIsNoStair() {
		for (int i = 0; i < 200; i++) {
			assertEquals(0, climb.tick(64 + i / 4 % 2, true), "at " + i);
		}
	}

	@Test
	void jumpsAndFallsAreNoStair() {
		for (int i = 0; i < 100; i++) {
			assertEquals(0, climb.tick(64 + Math.sin(i % 12 / 12.0 * Math.PI), i % 12 == 0));
		}
		assertEquals(0, climb.tick(54, true));
	}

	@Test
	void itEndsSoonAfterTheStairs() {
		stairs(64, 0.5, 8);
		double last = 1;
		for (int i = 0; i < 25; i++) {
			last = climb.tick(68, true);
		}
		assertEquals(0, last);
	}
}
