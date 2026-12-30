package ghostcam.core.director;

/** Notices when somebody has just made it over lava or a deep hole. */
public final class CloseCall {
	/** Who lands further down than this has not made it over. */
	private static final double LOWER = 1.5;

	private double from = Double.NaN;
	private boolean over;

	public void reset() {
		from = Double.NaN;
		over = false;
	}

	/**
	 * Once per game tick.
	 *
	 * @param stands whether it is on the ground
	 * @param over whether there is something bad under it
	 * @return whether it has made it
	 */
	public boolean tick(boolean stands, boolean over, double y) {
		if (!stands) {
			this.over |= over && !Double.isNaN(from);
			return false;
		}
		boolean made = this.over && y >= from - LOWER;
		this.over = false;
		from = y;
		return made;
	}

	/** Whether it is in the middle of it. */
	public boolean over() {
		return over;
	}
}
