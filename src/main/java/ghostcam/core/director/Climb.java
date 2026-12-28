package ghostcam.core.director;

/** Whether somebody goes up or down stairs. A block or two on uneven ground is no stair, and neither is a jump or a fall. */
public final class Climb {
	/** No step is higher than this. */
	private static final double A_STEP = 1.3;
	/** Blocks one way that make a stair, and ticks without a step after which it is over. */
	private static final double A_STAIR = 2.5;
	private static final int OVER = 20;
	/** How much of the old speed is kept each tick. */
	private static final double KEPT = 0.95;
	private static final double TICKS_PER_SECOND = 20;

	private double ground = Double.NaN;
	private double speed;
	private double total;
	private int still;

	/** Once per game tick, with the height of the feet: blocks per second up, or down if negative; 0 if it is no stair. */
	public double tick(double y, boolean stands) {
		double step = 0;
		if (stands) {
			step = Double.isNaN(ground) || Math.abs(y - ground) > A_STEP ? 0 : y - ground;
			ground = y;
		}
		speed = speed * KEPT + step * TICKS_PER_SECOND * (1 - KEPT);
		still = step == 0 ? still + 1 : 0;
		if (still > OVER || step * total < 0) {
			total = 0;
		}
		total += step;
		return Math.abs(total) >= A_STAIR && total * speed > 0 ? speed : 0;
	}

	public void reset() {
		ground = Double.NaN;
		speed = total = still = 0;
	}
}
