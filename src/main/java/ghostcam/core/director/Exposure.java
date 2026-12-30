package ghostcam.core.director;

/** How much the darkest parts of the picture are lifted. As an eye does, it gets used to the dark slowly. */
public final class Exposure {
	/** From this light level on nothing is lifted. */
	private static final double LIT = 14;
	/** The least light there is in complete darkness, of 1, at full strength. */
	private static final double MOST = 0.25;
	/** Which part of the way it goes each tick: most of it in a second and a half. */
	private static final double PART = 0.08;

	private double lift;

	/** Once per game tick: the light where the target is, 0 to 15, and how strong this is to be, 0 to 1. */
	public void tick(int light, double strength) {
		double wanted = MOST * strength * Math.clamp(1 - light / LIT, 0, 1);
		lift += (wanted - lift) * PART;
	}

	public void reset() {
		lift = 0;
	}

	/** The least light there is anywhere in the picture, of 1. */
	public double lift() {
		return lift;
	}
}
