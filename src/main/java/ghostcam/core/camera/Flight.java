package ghostcam.core.camera;

import ghostcam.core.geom.Pos;

/**
 * Turns movement input into smooth camera motion. The path depends on elapsed
 * time only, not on how many frames it is split into. It knows nothing of zones:
 * the caller limits the result with {@link ZoneBounds}.
 */
public final class Flight {
	public static final double MIN_SPEED = 1;
	public static final double MAX_SPEED = 100;
	private static final double NOTCH = 1.2;
	private static final double FAST = 3;
	/** Seconds in which velocity covers about 63% of the way to its target, with normal smoothing. */
	private static final double EASE = 0.1;

	private double startSpeed = ClientSettings.DEFAULTS.startSpeed();
	private double speed = startSpeed;
	private double ease = EASE;
	private double vx;
	private double vy;
	private double vz;

	/** Each axis is -1..1; {@code up} is world up, whatever the camera looks at. */
	public record Input(double forward, double left, double up, boolean fast) {
	}

	/** Where the camera is after {@code seconds} of this input. */
	public Pos step(CameraPose from, Input in, double seconds) {
		double length = Math.sqrt(in.forward() * in.forward() + in.left() * in.left() + in.up() * in.up());
		double target = speed * (in.fast() ? FAST : 1) / Math.max(1, length);
		double yaw = Math.toRadians(from.yaw());
		double sin = Math.sin(yaw);
		double cos = Math.cos(yaw);
		double tx = (in.left() * cos - in.forward() * sin) * target;
		double ty = in.up() * target;
		double tz = (in.forward() * cos + in.left() * sin) * target;

		// Exact integral of the easing, so frame rate does not matter.
		double left = ease == 0 ? 0 : Math.exp(-seconds / ease);
		double eased = ease * (1 - left);
		var to = new Pos(
				from.pos().x() + tx * seconds + (vx - tx) * eased,
				from.pos().y() + ty * seconds + (vy - ty) * eased,
				from.pos().z() + tz * seconds + (vz - tz) * eased);
		vx = tx + (vx - tx) * left;
		vy = ty + (vy - ty) * left;
		vz = tz + (vz - tz) * left;
		return to;
	}

	/** Flies at this speed from now on, unless it was the start speed already: then the wheel may have changed it since. */
	public void setStartSpeed(double startSpeed) {
		if (startSpeed != this.startSpeed) {
			this.startSpeed = startSpeed;
			speed = startSpeed;
		}
	}

	/** 1 is normal, 0 starts and stops at once. */
	public void setSmoothing(double smoothing) {
		ease = EASE * smoothing;
	}

	/** Forgets all motion, for cuts and jumps. */
	public void stop() {
		vx = 0;
		vy = 0;
		vz = 0;
	}

	/** Normal flying speed in blocks a second. */
	public double speed() {
		return speed;
	}

	/** Changes the speed by scroll-wheel notches; negative is slower. */
	public void changeSpeed(int notches) {
		speed = Math.clamp(speed * Math.pow(NOTCH, notches), MIN_SPEED, MAX_SPEED);
	}
}
