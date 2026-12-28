package ghostcam.core.director;

import org.jspecify.annotations.Nullable;

/**
 * The hand on the automatic camera. {@code Follow} decides where the camera is; this decides what the lens does and how
 * far the picture is turned away from the target: room in the direction it goes, the mob it fights, a breathing hand,
 * and a jolt when something hits. It starts afresh with every shot, so a cut never shows a move left from the last one.
 */
public final class Operator {
	/** What a frame is turned and zoomed by. A smaller scale is a longer lens. */
	public record Look(double yaw, double pitch, double fovScale) {
		public static final Look NONE = new Look(0, 0, 1);
	}

	/**
	 * What the operator sees.
	 *
	 * @param yaw where the camera looks without the operator
	 * @param fov the shot's field of view in degrees, from top to bottom
	 * @param heading which way the target goes
	 * @param speed its blocks a second
	 * @param danger whether something is after it
	 * @param mob degrees from the target to the mob it fights, as seen from the camera, or NaN
	 * @param part how much of the picture's height the target takes up
	 * @param aimYaw degrees from the eyes of the target to what a close-up is of, or a camera by its feet looks at
	 * @param aimPitch the same up and down
	 */
	public record View(double yaw, double fov, double heading, double speed, boolean danger, double mob, double part, double aimYaw, double aimPitch) {
		public View(double yaw, double fov, double heading, double speed, boolean danger, double mob, double part) {
			this(yaw, fov, heading, speed, danger, mob, part, 0, 0);
		}
	}

	/** Seconds in which a move covers about 63% of the way. */
	private static final double EASE = 0.8;
	/** The same for looking up and down: a camera that is near must be quicker. */
	private static final double AIMS = 0.25;
	private static final double RUNNING = 5;
	private static final double MOVING = 1;
	/** The part of the picture's height by which a runner is moved from the middle. */
	private static final double LEAD = 0.16;
	/** A mob further to the side than this does not fit anyway. */
	private static final double WITH_MOB = 60;
	private static final double MOST_TURN = 14;

	private static final double WIDE = 1.12;
	private static final double TIGHT = 0.88;
	/** The long lenses of close-ups. */
	private static final double FACE = 0.55;
	private static final double HAND = 0.75;
	/** How far a calm shot goes in by its end. */
	private static final double PUSH = 0.12;
	/** How tall a target should be in a saved camera, and how far that may zoom in. */
	private static final double TALL = 0.16;
	private static final double MOST_ZOOM = 0.5;

	/** How far the picture goes in on somebody who died, and in how many seconds. */
	private static final double HOLD = 0.25;
	private static final double HOLD_SECONDS = 4.5;

	private static final double SWAY = 0.35;
	private static final double SHAKE = 2.2;
	/** How much of a jolt is gone in a second. */
	private static final double CALMS = 1.4;

	private @Nullable Shot shot;
	private double shown;
	private double clock;
	private double yaw;
	private double aim;
	private double scale;
	private double jolt;
	private Look last = Look.NONE;
	private double held;

	/** Something shakes the ground: 1 is an explosion next to the camera. */
	public void jolt(double strength) {
		jolt = Math.clamp(jolt + strength, 0, 1);
	}

	/** Forgets the shot and any jolt. */
	public void reset() {
		shot = null;
		jolt = 0;
	}

	/**
	 * Once a frame.
	 *
	 * @param motion how much the hand moves: 1 is normal, 0 is a tripod
	 */
	public Look frame(Shot shot, View view, double seconds, double motion) {
		boolean cut = shot != this.shot;
		this.shot = shot;
		shown = cut ? 0 : shown + seconds;
		clock += seconds;
		jolt = Math.max(0, jolt - CALMS * seconds);
		if (shot.kind() == Shot.Kind.FIRST_PERSON || shot.kind() == Shot.Kind.HUNTER) {
			// These are somebody's eyes, not a camera.
			last = Look.NONE;
			return last;
		}
		double keep = cut ? 0 : Math.exp(-seconds / EASE);
		yaw = turn(shot, view) + (yaw - turn(shot, view)) * keep;
		aim = view.aimPitch() + (aim - view.aimPitch()) * (cut ? 0 : Math.exp(-seconds / AIMS));
		scale = lens(shot, view) + (scale - lens(shot, view)) * keep;
		double push = moves(shot) || view.danger() || view.speed() > RUNNING ? 1 : 1 - PUSH * smooth(shown / shot.seconds());
		double hand = SWAY * motion * (shot.kind() == Shot.Kind.CAMERA ? 0.4 : 0.5 + 0.5 * Math.min(1, view.speed() / RUNNING));
		double shake = SHAKE * motion * jolt * jolt;
		// Waves that never meet again look like chance, and are the same at any frame rate.
		double x = hand * (Math.sin(clock * 0.9) + 0.6 * Math.sin(clock * 2.3 + 1)) + shake * (Math.sin(clock * 61) + 0.5 * Math.sin(clock * 97 + 2)) / 1.5;
		double y = 0.7 * hand * (Math.sin(clock * 1.1 + 2) + 0.6 * Math.sin(clock * 2.9)) + shake * (Math.sin(clock * 71 + 1) + 0.5 * Math.sin(clock * 89)) / 1.5;
		held = 0;
		last = new Look(yaw + view.aimYaw() + x, aim + y, Math.max(MOST_ZOOM, scale * push));
		return last;
	}

	/** Once a frame while the target is gone: the last picture is held, and goes in on what is left. */
	public Look hold(double seconds) {
		if (shot == null || last.equals(Look.NONE) && (shot.kind() == Shot.Kind.FIRST_PERSON || shot.kind() == Shot.Kind.HUNTER)) {
			return Look.NONE;
		}
		held += seconds;
		return new Look(last.yaw(), last.pitch(), Math.max(MOST_ZOOM, last.fovScale() * (1 - HOLD * smooth(held / HOLD_SECONDS))));
	}

	/** Degrees the picture turns away from the target: halfway to the mob it fights, or else to where it goes. */
	private static double turn(Shot shot, View view) {
		switch (shot.kind()) {
			// From above it would roll the picture, a mob's entrance is not about the target, and the others are too near or turn fast.
			case TOP, MONSTER, FACE, HAND, FLY_BY, PASS_OVER -> {
				return 0;
			}
			case CHASE, SIDE, ORBIT, CAMERA, FIRST_PERSON, HUNTER, SURPRISE, PURSUIT, HERO, HIGH, CRANE, REVEAL, STAIRS, TOGETHER, LOW, DOORWAY, SILHOUETTE -> {
			}
		}
		if (Math.abs(view.mob()) <= WITH_MOB) {
			return Math.clamp(view.mob() / 2, -MOST_TURN, MOST_TURN);
		}
		if (view.speed() <= MOVING) {
			return 0;
		}
		double across = Math.sin(Math.toRadians(view.heading() - view.yaw()));
		return LEAD * view.fov() * across * Math.min(1, view.speed() / RUNNING);
	}

	/** Whether the camera itself makes the move of the shot. */
	private static boolean moves(Shot shot) {
		return shot.end() != null || switch (shot.kind()) {
			case CRANE, REVEAL, MONSTER, FLY_BY -> true;
			case CHASE, SIDE, ORBIT, CAMERA, FIRST_PERSON, HUNTER, SURPRISE, PURSUIT, HERO, HIGH, TOP, STAIRS, TOGETHER, FACE, HAND, PASS_OVER, LOW, DOORWAY, SILHOUETTE -> false;
		};
	}

	private static double lens(Shot shot, View view) {
		return switch (shot.kind()) {
			case CAMERA -> Math.clamp(view.part() / TALL, MOST_ZOOM, 1);
			case CHASE, SIDE, PURSUIT, STAIRS -> view.danger() ? view.speed() > MOVING ? WIDE : TIGHT : 1;
			case ORBIT, SURPRISE, FIRST_PERSON, HUNTER, HERO, HIGH, TOP, CRANE, REVEAL, MONSTER, TOGETHER, FLY_BY, PASS_OVER, DOORWAY, SILHOUETTE -> 1;
			case LOW -> WIDE;
			case FACE -> FACE;
			case HAND -> HAND;
		};
	}

	private static double smooth(double part) {
		double p = Math.clamp(part, 0, 1);
		return p * p * (3 - 2 * p);
	}
}
