package ghostcam.core.director;

/** Whether the target is in danger. It stays so for a while after the last sign, so the camera does not flutter. */
public final class Danger {
	private static final double LASTS = 4;
	/** How near a hunter is, and how straight it looks at the target (the cosine of about 45 degrees). */
	private static final double NEAR = 16;
	private static final double FACING = 0.7;

	private double lastSign = Double.NEGATIVE_INFINITY;

	/**
	 * Whether a hostile mob seems to be after the target.
	 *
	 * @param facing 1 if it looks straight at the target, -1 if straight away
	 * @param aggressive whether Minecraft shows it as attacking someone
	 * @param closing blocks a second by which it comes nearer
	 */
	public static boolean hunts(double distance, double facing, boolean aggressive, double closing) {
		return distance <= NEAR && facing >= FACING && (aggressive || closing > 0);
	}

	public void reset() {
		lastSign = Double.NEGATIVE_INFINITY;
	}

	public boolean step(boolean sign, double seconds) {
		if (sign) {
			lastSign = seconds;
		}
		return seconds - lastSign < LASTS;
	}
}
