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

	/** Who is higher than a jump flies: with each tick this much is left of what they are ahead. */
	private static final double FLIES = 0.6;
	/** How far behind a picture may be, at most and in a fast fall, and the blocks per second between which it changes. */
	private static final double MOST_BEHIND = 1;
	private static final double LEAST_BEHIND = 0.2;
	private static final double SLOW = 3;
	private static final double FAST = 10;
	/** How much of the old speed is kept each tick: one step up is not fast. */
	private static final double SPEED_KEPT = 0.85;
	private static final double TICKS_PER_SECOND = 20;

	private double level = Double.NaN;
	private double last = Double.NaN;
	private double ahead;
	private boolean flies;
	private double speed;
	private double first;
	private double shown = Double.NaN;

	/** Once per game tick: how high the eyes are, and whether they stand on something. Down it goes with them. */
	public double tick(double eyes, boolean stands) {
		last = level;
		if (stands || Double.isNaN(level)) {
			level = eyes;
			flies = false;
		} else {
			flies |= eyes - level > JUMP;
			level = flies ? eyes - Math.max(0, ahead) * FLIES : Math.min(level, eyes);
		}
		ahead = eyes - level;
		speed = speed * SPEED_KEPT + (Double.isNaN(last) ? 0 : level - last) * TICKS_PER_SECOND * (1 - SPEED_KEPT);
		return level;
	}

	/** For a picture this many seconds after the last one, at this part of the current tick. NaN before the first tick. */
	public double frame(double seconds, float partialTick) {
		if (Double.isNaN(shown)) {
			first = shown = level;
			return shown;
		}
		double now = Double.isNaN(last) ? level : last + (level - last) * partialTick;
		double left = Math.exp(-seconds / EASE);
		double fast = Math.clamp((Math.abs(speed) - SLOW) / (FAST - SLOW), 0, 1);
		double behind = MOST_BEHIND + (LEAST_BEHIND - MOST_BEHIND) * fast;
		first = Math.clamp(now + (first - now) * left, now - behind, now + behind);
		shown = Math.clamp(first + (shown - first) * left, now - behind, now + behind);
		return shown;
	}

	/** Blocks per second up, or down if negative, without jumps. */
	public double speed() {
		return speed;
	}

	/** The next picture is there at once. */
	public void cut() {
		shown = Double.NaN;
	}

	/** Forgets whom it was about. */
	public void reset() {
		level = last = shown = Double.NaN;
		flies = false;
		ahead = speed = 0;
	}
}
