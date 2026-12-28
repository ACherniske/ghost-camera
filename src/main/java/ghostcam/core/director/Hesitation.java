package ghostcam.core.director;

/** Notices when somebody who was going somewhere stops all at once, or turns back. */
public final class Hesitation {
	/** Blocks a second of somebody who goes, and of somebody who stands. */
	private static final double GOES = 2.5;
	private static final double STANDS = 0.5;
	/** Seconds it must have gone on before, and stood since. */
	private static final double WENT = 1;
	private static final double STOOD = 0.6;
	/** The cosine of how far one turns who turns back. */
	private static final double BACK = -0.6;
	/** How much of the way before is kept each tick. */
	private static final double KEPT = 0.9;

	private double x;
	private double z;
	private double goes = Double.NaN;
	private double wentUntil = Double.NEGATIVE_INFINITY;
	private double stands = Double.NaN;

	public void reset() {
		x = z = 0;
		goes = stands = Double.NaN;
		wentUntil = Double.NEGATIVE_INFINITY;
	}

	/** Once per game tick: how fast it goes. Whether it has just hesitated. */
	public boolean tick(double vx, double vz, double seconds) {
		double speed = Math.hypot(vx, vz);
		double before = Math.hypot(x, z);
		if (speed >= GOES) {
			stands = Double.NaN;
			boolean back = before >= GOES / 2 && (vx * x + vz * z) / (speed * before) <= BACK;
			boolean hesitates = back && seconds - wentUntil < WENT;
			if (back || Double.isNaN(goes)) {
				goes = seconds;
				x = vx;
				z = vz;
				if (back) {
					wentUntil = Double.NEGATIVE_INFINITY;
				}
			}
			if (seconds - goes >= WENT) {
				wentUntil = seconds;
			}
			x = x * KEPT + vx * (1 - KEPT);
			z = z * KEPT + vz * (1 - KEPT);
			return hesitates;
		}
		if (speed > STANDS) {
			stands = Double.NaN;
			return false;
		}
		if (Double.isNaN(stands)) {
			stands = seconds;
		}
		if (seconds - stands < STOOD) {
			return false;
		}
		boolean hesitates = seconds - wentUntil < WENT;
		reset();
		stands = seconds;
		return hesitates;
	}
}
