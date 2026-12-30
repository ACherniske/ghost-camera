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
	private static final double FRAME_HIGH = 28;

	/** The cosine of how far from the middle of its view the target looks at a mob, how far away, and seconds until it sees it anew. */
	private static final double LOOKS = 0.8;
	private static final double SPOTS = 16;
	private static final double ANEW = 8;
	/** By how many blocks a second a mob must walk towards the target to be worth a picture, how near it need not, and after how many seconds without it is not any more. */
	private static final double COMES = 0.6;
	private static final double THERE = 4;
	private static final double IDLE = 0.8;
	private static final double SURE = 0.8;
	/** So long a shot of it goes on without it: one that flashes by is worse. */
	private static final double PATIENCE = 2;

	private final Map<UUID, Double> seen = new HashMap<>();
	private final Map<UUID, Double> looked = new HashMap<>();
	private final Map<UUID, Double> came = new HashMap<>();
	/** Since when it has come without a pause. */
	private final Map<UUID, Double> coming = new HashMap<>();
	private double started;
	private double lastHurt = Double.NEGATIVE_INFINITY;

	/** A new target. */
	public void start(double seconds) {
		seen.clear();
		looked.clear();
		came.clear();
		coming.clear();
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

	/** The target may look at a mob that nothing hides. Whether it has just come to see it. */
	public boolean spots(UUID mob, double looking, double distance, double seconds) {
		if (looking < LOOKS || distance > SPOTS) {
			return false;
		}
		Double before = looked.put(mob, seconds);
		return before == null || seconds - before >= ANEW;
	}

	/** @param towards by how many blocks a second the mob walks towards the target */
	public void walks(UUID mob, double towards, double distance, double seconds) {
		if (towards >= COMES || distance <= THERE) {
			if (!comes(mob, seconds)) {
				coming.put(mob, seconds);
			}
			came.put(mob, seconds);
		}
	}

	/** Whether a mob really comes for the target, and does not just stand about. */
	public boolean comes(UUID mob, double seconds) {
		return seconds - came.getOrDefault(mob, Double.NEGATIVE_INFINITY) <= IDLE;
	}

	/** Whether a mob has come for so long that a shot of it is not over at once. */
	public boolean keepsComing(UUID mob, double seconds) {
		return comes(mob, seconds) && seconds - coming.getOrDefault(mob, seconds) >= SURE;
	}

	/** Whether a mob came for the target until a moment ago. */
	public boolean justCame(UUID mob, double seconds) {
		return seconds - came.getOrDefault(mob, Double.NEGATIVE_INFINITY) <= PATIENCE;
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
		double higher = Math.toDegrees(Math.atan2(by, Math.hypot(bx, bz)) - Math.atan2(ay, Math.hypot(ax, az)));
		return lengths > 0 && Math.abs(higher) <= FRAME_HIGH && (ax * bx + ay * by + az * bz) / lengths >= Math.cos(Math.toRadians(FRAME));
	}
}
