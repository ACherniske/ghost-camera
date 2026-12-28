package ghostcam.core.run;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ghostcam.core.run.RunClock.State;
import org.junit.jupiter.api.Test;

class RunClockTest {
	private final RunClock clock = new RunClock();
	private int tick;

	private void run(String place, int ticks) {
		for (int i = 0; i < ticks; i++) {
			clock.tick(place, true, ++tick);
		}
	}

	private void is(State state, int ticks) {
		assertEquals(state, clock.state());
		assertEquals(ticks, clock.ticks(tick));
	}

	@Test
	void goesFromComingInToLeaving() {
		run(null, 5);
		is(State.NONE, 0);
		run("dungeon", 41);
		is(State.RUNNING, 40);
		run(null, RunClock.GAP);
		is(State.RUNNING, 40 + RunClock.GAP);
		run(null, 2);
		is(State.FINISHED, 41);
		run(null, RunClock.SHOWN);
		is(State.NONE, 0);
	}

	@Test
	void aGapBetweenTwoRoomsIsNoEnd() {
		run(null, 1);
		run("dungeon", 20);
		// A short one is not even seen, and after a longer one the result was wrong.
		run(null, 50);
		is(State.RUNNING, 69);
		run("dungeon", 10);
		run(null, 100);
		is(State.FINISHED, 80);
		run("dungeon", 10);
		is(State.RUNNING, 189);
	}

	@Test
	void afterTheResultANewRunBegins() {
		run(null, 1);
		run("dungeon", 20);
		run(null, RunClock.SHOWN + 5);
		run("dungeon", 3);
		is(State.RUNNING, 2);
	}

	@Test
	void anotherZoneIsAnotherRun() {
		run(null, 1);
		run("dungeon", 20);
		run("maze", 3);
		is(State.RUNNING, 2);
	}

	@Test
	void backInTheFirstZoneIsAnotherRunToo() {
		run(null, 1);
		run("dungeon", 20);
		run(null, 5);
		run("dungeon", 5);
		run("maze", 5);
		run("dungeon", 3);
		is(State.RUNNING, 2);
	}

	@Test
	void whoeverJoinsThereHasNotComeIn() {
		run("dungeon", 20);
		is(State.NONE, 0);
		run(null, 1);
		run("dungeon", 2);
		is(State.RUNNING, 1);
	}

	@Test
	void deathEndsIt() {
		run(null, 1);
		run("dungeon", 21);
		clock.tick("dungeon", false, ++tick);
		clock.tick("dungeon", false, ++tick);
		is(State.DIED, 21);
		run("dungeon", 5);
		is(State.DIED, 21);
		run(null, 5);
		run("dungeon", 4);
		is(State.RUNNING, 3);
	}
}
