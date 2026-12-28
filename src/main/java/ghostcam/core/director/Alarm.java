package ghostcam.core.director;

/** How strongly the edge of the picture shows that somebody is nearly dead: at each hit, and then only as a glow, or it is all one sees for minutes. */
public final class Alarm {
	private static final double GLOW = 0.15;
	/** Seconds in which it fades after a hit, and in which the picture follows. */
	private static final double FADES = 0.9;
	private static final double FOLLOWS = 0.1;

	private double flash;
	private double shown;

	public void reset() {
		flash = shown = 0;
	}

	public void hit() {
		flash = 1.3;
	}

	/** @param low whether there is little health left */
	public double step(boolean low, double seconds) {
		double wanted = low ? GLOW + (1 - GLOW) * Math.min(1, flash) : 0;
		flash *= Math.exp(-seconds / FADES);
		shown += (wanted - shown) * (1 - Math.exp(-seconds / FOLLOWS));
		return shown < 0.001 ? 0 : shown;
	}
}
