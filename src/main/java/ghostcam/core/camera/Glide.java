package ghostcam.core.camera;

import ghostcam.core.geom.Pos;

/** A move from one shot to another that starts and stops softly and turns the short way round. It takes {@code seconds}. */
public record Glide(CameraPose from, double fromFov, CameraPose to, double toFov, double seconds) {
	/** The shot this long after the start. */
	public CameraPose pose(double time) {
		if (time >= seconds) {
			return to;
		}
		double part = part(time);
		Pos a = from.pos();
		Pos b = to.pos();
		return new CameraPose(
				new Pos(a.x() + (b.x() - a.x()) * part, a.y() + (b.y() - a.y()) * part, a.z() + (b.z() - a.z()) * part),
				(float) (from.yaw() + Math.IEEEremainder(to.yaw() - from.yaw(), 360) * part),
				(float) (from.pitch() + (to.pitch() - from.pitch()) * part));
	}

	public double fov(double time) {
		return time >= seconds ? toFov : fromFov + (toFov - fromFov) * part(time);
	}

	private double part(double time) {
		double t = time / seconds;
		return t * t * (3 - 2 * t);
	}
}
