package ghostcam.core.camera;

/**
 * How high the eyes of somebody are who does not jump. A camera that went along with every jump, or only looked after it,
 * would rock like a boat.
 */
public final class Level {
	/** Higher than this above the ground is no jump. */
	private static final double JUMP = 1.6;
	/** Seconds in which a picture gets there, twice one after the other so that it neither starts nor stops with a jerk. */
	private static final double EASE = 0.08;

	private double level = Double.NaN;
	private double first;
	private double shown = Double.NaN;

	/** Once per game tick: how high the eyes are, and whether they stand on something. Down it goes with them. */
	public double tick(double eyes, boolean stands) {
		level = stands || Double.isNaN(level) ? eyes : Math.clamp(level, eyes - JUMP, eyes);
		return level;
	}

	/** For a picture this many seconds after the last one. NaN before the first tick. */
	public double frame(double seconds) {
		if (Double.isNaN(shown)) {
			first = shown = level;
			return shown;
		}
		double left = Math.exp(-seconds / EASE);
		first = level + (first - level) * left;
		shown = first + (shown - first) * left;
		return shown;
	}

	/** The next picture is there at once. */
	public void cut() {
		shown = Double.NaN;
	}

	/** Forgets whom it was about. */
	public void reset() {
		level = shown = Double.NaN;
	}
}
