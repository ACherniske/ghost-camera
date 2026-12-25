package ghostcam.core.camera;

import ghostcam.core.geom.Pos;

/** A move from one shot to another that starts and stops softly and turns the short way round. */
public record Glide(CameraPose from, double fromFov, CameraPose to, double toFov) {
	public static final double SECONDS = 1.5;

	/** The shot this long after the start. */
	public CameraPose pose(double seconds) {
		if (seconds >= SECONDS) {
			return to;
		}
		double part = part(seconds);
		Pos a = from.pos();
		Pos b = to.pos();
		return new CameraPose(
				new Pos(a.x() + (b.x() - a.x()) * part, a.y() + (b.y() - a.y()) * part, a.z() + (b.z() - a.z()) * part),
				(float) (from.yaw() + Math.IEEEremainder(to.yaw() - from.yaw(), 360) * part),
				(float) (from.pitch() + (to.pitch() - from.pitch()) * part));
	}

	public double fov(double seconds) {
		return seconds >= SECONDS ? toFov : fromFov + (toFov - fromFov) * part(seconds);
	}

	private static double part(double seconds) {
		double t = seconds / SECONDS;
		return t * t * (3 - 2 * t);
	}
}
