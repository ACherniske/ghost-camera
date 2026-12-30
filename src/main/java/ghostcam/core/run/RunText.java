package ghostcam.core.run;

import ghostcam.core.run.RunClock.State;

/** What the clock of a run says, and how it gets longer. */
public final class RunText {
	/** So many ticks it takes to make room for more. */
	public static final int GROWS = 7;

	private static final int SECOND = 20;
	private static final int MINUTE = 60 * SECOND;
	private static final int HOUR = 60 * MINUTE;
	/** From here on there is one digit more. */
	private static final int[] LONGER = {10 * MINUTE, HOUR, 10 * HOUR, 100 * HOUR};

	private RunText() {
	}

	public static String of(State state, int ticks) {
		return state == State.RUNNING ? time(ticks) : "%s.%02d".formatted(time(ticks), ticks % SECOND * 100 / SECOND);
	}

	/** Hours only if there are any. */
	public static String time(int ticks) {
		int seconds = ticks / SECOND;
		return seconds < 3600 ? "%d:%02d".formatted(seconds / 60, seconds % 60) : "%d:%02d:%02d".formatted(seconds / 3600, seconds / 60 % 60, seconds % 60);
	}

	/** What it said before it got as long as it is; the same if it always was. */
	public static String shorter(State state, int ticks) {
		int from = state == State.RUNNING ? longerSince(ticks) : -1;
		return time(from < 0 ? ticks : from - 1);
	}

	/**
	 * How much of the room for the longer text is there, from 0 to 1.
	 *
	 * @param since ticks since the run started or stopped
	 */
	public static double grown(State state, int ticks, double partialTick, double since) {
		int from = longerSince(ticks);
		if (state == State.RUNNING && from < 0) {
			return 1;
		}
		double part = Math.clamp((state == State.RUNNING ? ticks + partialTick - from : since) / GROWS, 0, 1);
		return part * part * (3 - 2 * part);
	}

	private static int longerSince(int ticks) {
		int since = -1;
		for (int from : LONGER) {
			since = ticks >= from ? from : since;
		}
		return since;
	}
}
