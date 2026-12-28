package ghostcam.core.run;

import org.jspecify.annotations.Nullable;

/** Times one player's run: from coming into a timed place until they have left it, or died. */
public final class RunClock {
	/** The number of these is sent. */
	public enum State {
		NONE, RUNNING, FINISHED, DIED
	}

	/** Whoever is back after so many ticks was only between two rooms, and nothing is told of it. */
	public static final int GAP = 3 * 20;
	/** For so many ticks after they went out the result is told, and a run goes on if they come back. */
	public static final int SHOWN = 10 * 20;

	private State state = State.NONE;
	private int start;
	private int end;
	private boolean known;
	private @Nullable String place;
	/** The zone that the player went out of last. */
	private @Nullable String left;
	private int out;

	/**
	 * Once per tick.
	 *
	 * @param now the zone in whose timed part the player is, or null
	 */
	public void tick(@Nullable String now, boolean alive, int tick) {
		if ((state == State.FINISHED || state == State.DIED) && tick - end > SHOWN) {
			state = State.NONE;
		}
		if (!alive) {
			stop(State.DIED, tick);
			return;
		}
		if (place != null && !place.equals(now)) {
			left = place;
			out = tick;
		}
		// Whoever joins or comes back to life there has not come in.
		if (known && now != null && !now.equals(place)) {
			if (state != State.RUNNING && state != State.FINISHED || !now.equals(left)) {
				start = tick;
			}
			state = State.RUNNING;
		} else if (now == null && tick - out > GAP) {
			stop(State.FINISHED, out);
		}
		known = true;
		place = now;
	}

	private void stop(State result, int tick) {
		if (state == State.RUNNING) {
			state = result;
			end = tick;
		}
	}

	public State state() {
		return state;
	}

	/** How long the run has lasted. */
	public int ticks(int tick) {
		return state == State.NONE ? 0 : (state == State.RUNNING ? tick : end) - start;
	}
}
