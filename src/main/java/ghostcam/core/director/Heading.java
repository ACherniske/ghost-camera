package ghostcam.core.director;

/**
 * Which way a target goes, for a camera that moves along with it. A player looks about all the time; a camera that
 * turned with every look would never be still. Angles are Minecraft's: 0 is south, 90 is west.
 */
public final class Heading {
	/** Slower than this, a target stands about. */
	private static final double MOVING = 1;
	/** Nobody walks backwards or sideways as fast as this. */
	private static final double RUNNING = 4.8;
	/** Further from the look than this, the way is backwards. */
	private static final double FORWARDS = 100;
	/** How long someone may look back before the camera turns with them. */
	private static final double GLANCE = 1.5;
	/** How far someone who stands may turn before the camera follows. */
	private static final double STILL = 45;

	private boolean known;
	private double before;
	private double yaw;
	private double away;

	/** Starts again with the next look. */
	public void reset() {
		known = false;
	}

	/**
	 * Once a tick.
	 *
	 * @param x blocks a second to the east
	 * @param z blocks a second to the south
	 * @param look where the target looks
	 */
	public void step(double x, double z, double look, double seconds) {
		if (!known) {
			known = true;
			yaw = look;
			before = look;
			away = 0;
			return;
		}
		before = yaw;
		double speed = Math.hypot(x, z);
		double way = Math.toDegrees(Math.atan2(-x, z));
		if (speed >= RUNNING || speed >= MOVING && off(way, look) <= FORWARDS) {
			away = 0;
			yaw = way;
		} else if (speed >= MOVING) {
			away += seconds;
			if (away >= GLANCE) {
				yaw = look;
			}
		} else {
			away = 0;
			if (off(yaw, look) > STILL) {
				yaw = look;
			}
		}
	}

	/** Which way, between the last tick (0) and this one (1). */
	public float yaw(float partialTick) {
		return (float) (before + Math.IEEEremainder(yaw - before, 360) * partialTick);
	}

	private static double off(double a, double b) {
		return Math.abs(Math.IEEEremainder(a - b, 360));
	}
}
