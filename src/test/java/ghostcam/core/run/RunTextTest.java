package ghostcam.core.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.run.RunClock.State;
import org.junit.jupiter.api.Test;

class RunTextTest {
	private static final int TEN_MINUTES = 10 * 60 * 20;
	private static final int HOUR = 60 * 60 * 20;

	private static void grows(int ticks, String before, String after) {
		assertEquals(before, RunText.of(State.RUNNING, ticks - 1));
		assertEquals(after, RunText.of(State.RUNNING, ticks));
		assertEquals(before, RunText.shorter(State.RUNNING, ticks));
		assertEquals(0, RunText.grown(State.RUNNING, ticks, 0, 5000), 1e-9);
		assertEquals(0.5, RunText.grown(State.RUNNING, ticks + RunText.GROWS / 2, RunText.GROWS % 2 / 2.0, 5000), 1e-9);
		assertEquals(1, RunText.grown(State.RUNNING, ticks + RunText.GROWS, 0, 5000), 1e-9);
	}

	@Test
	void growsWhenThereIsOneMoreDigit() {
		grows(TEN_MINUTES, "9:59", "10:00");
		grows(HOUR, "59:59", "1:00:00");
		grows(10 * HOUR, "9:59:59", "10:00:00");
	}

	@Test
	void staysAsLongBetween() {
		for (int ticks : new int[] {0, 1200, TEN_MINUTES - 1}) {
			assertEquals(1, RunText.grown(State.RUNNING, ticks, 0, 0), 1e-9);
			assertEquals(RunText.of(State.RUNNING, ticks), RunText.shorter(State.RUNNING, ticks));
		}
	}

	/** A picture at the very end of a tick still says the time before. */
	@Test
	void staysAsLongAtTheEndOfTheLastTick() {
		for (int ticks : new int[] {TEN_MINUTES - 1, HOUR - 1, 10 * HOUR - 1}) {
			assertEquals(1, RunText.grown(State.RUNNING, ticks, 1, 5000), 1e-9);
		}
	}

	@Test
	void resultGrowsByItsHundredths() {
		assertEquals("4:07.35", RunText.of(State.FINISHED, 4947));
		assertEquals("4:07", RunText.shorter(State.DIED, 4947));
		assertEquals(0, RunText.grown(State.FINISHED, 4947, 0, 0), 1e-9);
		assertEquals(1, RunText.grown(State.DIED, 4947, 0, RunText.GROWS), 1e-9);
	}

	@Test
	void neverGetsNarrower() {
		double before = 0;
		for (int quarter = 0; quarter < 80; quarter++) {
			double now = RunText.grown(State.RUNNING, TEN_MINUTES + quarter / 4, quarter % 4 / 4.0, 0);
			assertTrue(now >= before && now <= 1, "was " + now + " after " + before);
			before = now;
		}
	}
}
