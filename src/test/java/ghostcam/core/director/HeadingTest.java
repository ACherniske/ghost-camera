package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HeadingTest {
	private static final double TICK = 0.05;
	private final Heading heading = new Heading();

	/** Moves at so many blocks a second in the direction {@code way}, looking in the direction {@code look}. */
	private void go(double seconds, double speed, double way, double look) {
		double rad = Math.toRadians(way);
		for (int i = 0; i < Math.round(seconds / TICK); i++) {
			heading.step(-Math.sin(rad) * speed, Math.cos(rad) * speed, look, TICK);
		}
	}

	private void assertHeading(double expected) {
		assertEquals(0, Math.IEEEremainder(heading.yaw(1) - expected, 360), 0.01, "was " + heading.yaw(1));
	}

	@Test
	void startsWithTheLook() {
		go(TICK, 0, 0, 70);
		assertHeading(70);
	}

	@Test
	void isTheWayOfWhoRunsWhateverTheyLookAt() {
		go(1, 5.6, 90, 90);
		go(1, 5.6, 90, 90 + 150);
		assertHeading(90);
	}

	@Test
	void isTheWayOfWhoWalksAndLooksAbout() {
		go(1, 4.3, 0, 0);
		go(1, 4.3, 0, 80);
		assertHeading(0);
	}

	@Test
	void doesNotShowTheFaceOfWhoWalksBackwards() {
		go(1, 4.3, 0, 0);
		go(1, 3, 180, 0);
		assertHeading(0);
		go(3, 3, 180, 0);
		assertHeading(0);
	}

	@Test
	void turnsAroundAfterAWhileWithWhoBacksOff() {
		go(1, 4.3, 0, 0);
		// Turned round to a mob, and backs off from it.
		go(1, 3, 0, 180);
		assertHeading(0);
		go(1, 3, 0, 180);
		assertHeading(180);
	}

	@Test
	void smallTurnsOfWhoStandsAreNoReasonToMove() {
		go(1, 0, 0, 0);
		go(1, 0, 0, 40);
		assertHeading(0);
		go(1, 0, 0, 60);
		assertHeading(60);
	}

	@Test
	void countsTheTurnTheShortWay() {
		go(1, 0, 0, 170);
		go(1, 0, 0, -160);
		assertHeading(170);
	}

	@Test
	void isEvenBetweenTicks() {
		go(1, 5.6, 170, 170);
		go(TICK, 5.6, -170, -170);
		assertEquals(0, Math.IEEEremainder(heading.yaw(0.5F) - 180, 360), 0.01);
	}

	@Test
	void forgetsAfterAReset() {
		go(1, 5.6, 90, 90);
		heading.reset();
		go(TICK, 0, 0, 100);
		assertHeading(100);
	}
}
