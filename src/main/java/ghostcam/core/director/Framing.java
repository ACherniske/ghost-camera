package ghostcam.core.director;

import ghostcam.core.geom.Pos;

/** Whether a shot shows its target well. */
public final class Framing {
	/** How much of its distance a shot needs, and how little ends it. */
	private static final double ROOMY = 0.7;
	private static final double SQUEEZED = 0.45;
	/** How much of the picture's height a target needs in a saved camera, and how little ends the shot. */
	private static final double BIG = 0.08;
	private static final double LOST = 0.065;

	private Framing() {
	}

	/** Where a shot that goes with its target begins, round a target that looks in the direction {@code yaw}. */
	public static Pos place(Shot shot, Pos eyes, double yaw) {
		double pitch = Math.atan2(shot.height(), shot.distance());
		double turn = Math.toRadians(yaw + shot.yawOffset());
		double distance = distance(shot);
		return new Pos(eyes.x() + Math.sin(turn) * Math.cos(pitch) * distance, eyes.y() + Math.sin(pitch) * distance,
				eyes.z() - Math.cos(turn) * Math.cos(pitch) * distance);
	}

	/** How far down the camera of a shot that goes with its target looks, in degrees. */
	public static double pitch(Shot shot) {
		return Math.toDegrees(Math.atan2(shot.height(), shot.distance()));
	}

	/** How far the camera of a shot that goes with its target is from the eyes. */
	public static double distance(Shot shot) {
		return shot.kind() == Shot.Kind.ORBIT || shot.kind() == Shot.Kind.HIGH || shot.kind() == Shot.Kind.SILHOUETTE ? shot.distance() : Math.hypot(shot.distance(), shot.height());
	}

	/** Whether walls that leave {@code clear} blocks of the wanted ones leave enough. */
	public static boolean roomy(double clear, double wanted) {
		return clear >= wanted * ROOMY;
	}

	public static boolean squeezed(double clear, double wanted) {
		return clear < wanted * SQUEEZED;
	}

	/** With less room than this the shot is squeezed. */
	public static double squeezed(Shot shot) {
		return distance(shot) * SQUEEZED;
	}

	/** How much of the picture's height something takes up in the middle of it. */
	public static double part(double height, double distance, double fov) {
		return height / (2 * distance * Math.tan(Math.toRadians(fov) / 2));
	}

	/** How much of the whole picture something fills in the middle of it, from 0 to 1. {@code aspect} is how wide the picture is for its height. */
	public static double filled(double width, double height, double distance, double fov, double aspect) {
		double near = Math.max(distance, 0.05);
		return Math.min(1, part(height, near, fov)) * Math.min(1, part(width, near, fov) / aspect);
	}

	public static boolean big(double part) {
		return part >= BIG;
	}

	public static boolean lost(double part) {
		return part < LOST;
	}

	/** By how many degrees the middle of the picture may be below the eyes. */
	static final double HEAD_ROOM = 22;

	/** Degrees a camera looks further down than it does, to have the body in the picture, if it already looks {@code below} the eyes by so many. */
	public static double aimBelow(double wanted, double below) {
		return Math.min(wanted, Math.max(0, HEAD_ROOM - Math.max(0, below)));
	}
}
