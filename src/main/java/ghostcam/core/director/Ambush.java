package ghostcam.core.director;

import ghostcam.core.geom.Pos;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Knows which mobs the target has noticed, and from where to show one that it has not. */
public final class Ambush {
	/** Nearer, the mob is there already; further, it is too small to see coming. */
	private static final double NEAR = 2.5;
	private static final double FAR = 14;
	/** How straight the mob looks at the target (the cosine of about 45 degrees), and by how many blocks a second it comes closer. */
	private static final double FACING = 0.7;
	private static final double APPROACH = 1;
	/** The cosine of how far from the middle of its view the target notices a mob. */
	private static final double VIEW = 0.5;
	/** Seconds until a mob that went out of sight is a surprise again. */
	private static final double FORGOTTEN = 10;
	/** Seconds after a hit in which nobody is taken by surprise. */
	private static final double ALERT = 3;
	/** Seconds until enough is known of what the target has seen. */
	private static final double WATCHED = 3;

	/** Degrees off the line from the mob through the target at which a camera is tried, the best first. */
	public static final List<Integer> ANGLES = List.of(25, -25, 45, -45, 65, -65);
	public static final double DISTANCE = 3.5;
	static final double HEIGHT = 0.8;
	/** Degrees from the middle of the picture at which the mob is still well inside. */
	private static final double FRAME = 45;

	private final Map<UUID, Double> seen = new HashMap<>();
	private double started;
	private double lastHurt = Double.NEGATIVE_INFINITY;

	/** A new target. */
	public void start(double seconds) {
		seen.clear();
		started = seconds;
		lastHurt = Double.NEGATIVE_INFINITY;
	}

	public void hurt(double seconds) {
		lastHurt = seconds;
	}

	/**
	 * Whether the target notices a mob.
	 *
	 * @param looking 1 if the target looks straight at the mob, -1 if straight away
	 * @param clear whether nothing is between them
	 * @param busy whether a chest covers its view
	 */
	public static boolean inView(double looking, boolean clear, boolean busy) {
		return clear && !busy && looking >= VIEW;
	}

	public void saw(UUID mob, double seconds) {
		seen.put(mob, seconds);
	}

	/** Whether a mob that nothing hides takes the target by surprise; the parameters are those of {@link Danger#hunts}. */
	public boolean surprises(UUID mob, double distance, double facing, boolean aggressive, double closing, double seconds) {
		return distance >= NEAR && distance <= FAR && facing >= FACING && (aggressive || closing >= APPROACH)
				&& seconds - started >= WATCHED && seconds - lastHurt >= ALERT
				&& seconds - seen.getOrDefault(mob, Double.NEGATIVE_INFINITY) >= FORGOTTEN;
	}

	/** Minecraft's angle from the target to the mob, turned by {@code off} degrees. */
	public static double yaw(Pos eyes, Pos mob, double off) {
		return Math.toDegrees(Math.atan2(eyes.x() - mob.x(), mob.z() - eyes.z())) + off;
	}

	/** Where a camera is that looks at the eyes in this direction, a little from above. */
	public static Pos camera(Pos eyes, double yaw, double distance) {
		double pitch = Math.atan2(HEIGHT, DISTANCE);
		double turn = Math.toRadians(yaw);
		return new Pos(eyes.x() + Math.sin(turn) * Math.cos(pitch) * distance, eyes.y() + Math.sin(pitch) * distance,
				eyes.z() - Math.cos(turn) * Math.cos(pitch) * distance);
	}

	/** Whether a camera that looks at the eyes also has the mob well in the picture. */
	public static boolean framed(Pos camera, Pos eyes, Pos mob) {
		double ax = eyes.x() - camera.x(), ay = eyes.y() - camera.y(), az = eyes.z() - camera.z();
		double bx = mob.x() - camera.x(), by = mob.y() - camera.y(), bz = mob.z() - camera.z();
		double lengths = Math.sqrt((ax * ax + ay * ay + az * az) * (bx * bx + by * by + bz * bz));
		return lengths > 0 && (ax * bx + ay * by + az * bz) / lengths >= Math.cos(Math.toRadians(FRAME));
	}
}
