package ghostcam.core.camera;

import ghostcam.core.geom.Pos;
import java.util.Optional;

/** Where in the picture something is. */
public final class Projection {
	/** From -1 at the left and at the bottom to 1 at the right and at the top. */
	public record Point(double x, double y) {
	}

	private Projection() {
	}

	/**
	 * Where {@code at} is seen, also outside the picture; empty for what is behind the camera.
	 *
	 * @param fov degrees from top to bottom
	 * @param aspect width by height
	 */
	public static Optional<Point> of(Pos at, CameraPose camera, double fov, double aspect) {
		double x = at.x() - camera.pos().x();
		double y = at.y() - camera.pos().y();
		double z = at.z() - camera.pos().z();
		double yaw = Math.toRadians(camera.yaw());
		double pitch = Math.toRadians(camera.pitch());
		double right = -x * Math.cos(yaw) - z * Math.sin(yaw);
		double level = -x * Math.sin(yaw) + z * Math.cos(yaw);
		double ahead = level * Math.cos(pitch) - y * Math.sin(pitch);
		double up = level * Math.sin(pitch) + y * Math.cos(pitch);
		if (ahead < 0.05) {
			return Optional.empty();
		}
		double scale = ahead * Math.tan(Math.toRadians(fov) / 2);
		return Optional.of(new Point(right / (scale * aspect), up / scale));
	}
}
