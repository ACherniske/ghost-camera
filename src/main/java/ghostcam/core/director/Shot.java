package ghostcam.core.director;

import org.jspecify.annotations.Nullable;

/**
 * One shot of the automatic camera.
 *
 * <p>{@link Kind#SURPRISE} stands still where it shows the target and a mob that comes up unnoticed.
 * {@link Kind#PURSUIT} goes ahead of a target that runs, and looks back at it and the mob after it.
 * {@link Kind#HERO} looks up at the target from low before it, and {@link Kind#HIGH} down on it from far up,
 * to show a place it has just come to. {@link Kind#TOP} looks straight down. {@link Kind#CRANE} rises from low and near
 * to high and far, or comes down. {@link Kind#REVEAL} slides out from behind something that hides the target.
 * {@link Kind#MONSTER} looks up at a big mob that comes for the target. {@link Kind#STAIRS} follows on the way the target
 * came: from about eye level on the way up, from above on the way down.
 *
 * <p>{@link Kind#TOGETHER} shows the target and a {@link Point} over its shoulder. {@link Kind#FACE} and {@link Kind#HAND} look
 * at these through a long lens. {@link Kind#FLY_BY} waits low beside the way and turns after the target, {@link Kind#DOORWAY}
 * waits in the room it comes into. {@link Kind#PASS_OVER} goes over it from behind and looks back at it. {@link Kind#LOW} runs
 * beside its feet. {@link Kind#SILHOUETTE} has it dark before a light.
 *
 * @param camera the number of the saved camera of a {@link Kind#CAMERA} shot, else 0
 * @param yawOffset degrees the camera is turned round the target, away from right behind it
 * @param height blocks the camera is above the eyes
 * @param turn degrees a second it goes round the target
 * @param seconds how long it is shown
 * @param end where a camera that comes nearer or rises ends, or null if it keeps its place
 */
public record Shot(Kind kind, int camera, double yawOffset, double distance, double height, double turn, double seconds, @Nullable End end) {
	/** The part of a shot in which its camera moves; then the picture rests. */
	private static final double MOVES = 0.85;
	/** Blocks by which it is higher when it is right over the target. */
	private static final double OVER = 0.9;

	public enum Kind {
		CHASE, SIDE, ORBIT, CAMERA, FIRST_PERSON, HUNTER, SURPRISE, PURSUIT, HERO, HIGH, TOP, CRANE, REVEAL, MONSTER, STAIRS,
		TOGETHER, FACE, HAND, FLY_BY, PASS_OVER, LOW, DOORWAY, SILHOUETTE
	}

	/** Blocks behind and above the eyes, as in the shot itself. */
	public record End(double distance, double height) {
	}

	public Shot(Kind kind, int camera, double yawOffset, double distance, double height, double turn, double seconds) {
		this(kind, camera, yawOffset, distance, height, turn, seconds, null);
	}

	/** The shot as it is so many seconds after the cut. */
	public Shot after(double shown) {
		if (kind == Kind.PASS_OVER && end != null) {
			return passed(end, shown);
		}
		double yaw = yawOffset + (goesAlong() ? turn * Math.min(shown, seconds) : 0);
		if (end == null) {
			return yaw == yawOffset ? this : new Shot(kind, camera, yaw, distance, height, turn, seconds);
		}
		double part = Math.clamp(shown / (seconds * MOVES), 0, 1);
		part = part * part * (3 - 2 * part);
		return new Shot(kind, camera, yaw, distance + (end.distance() - distance) * part, height + (end.height() - height) * part, turn, seconds);
	}

	/** Straight on, a little beside the target and higher in the middle, so that it does not turn round all at once. */
	private Shot passed(End end, double shown) {
		double part = Math.clamp(shown / (seconds * MOVES), 0, 1);
		part = part * part * (3 - 2 * part);
		double beside = distance * Math.sin(Math.toRadians(yawOffset));
		double behind = distance * Math.cos(Math.toRadians(yawOffset));
		double along = behind - (behind + end.distance()) * part;
		return new Shot(kind, camera, Math.toDegrees(Math.atan2(beside, along)), Math.hypot(beside, along), height + (end.height() - height) * part + OVER * Math.sin(Math.PI * part), turn, seconds);
	}

	/** Whether the camera goes along with the target as it goes, and turns only a little round it. */
	private boolean goesAlong() {
		return switch (kind) {
			case CHASE, SIDE, PURSUIT, HERO, STAIRS, FACE, LOW -> true;
			case ORBIT, CAMERA, FIRST_PERSON, HUNTER, SURPRISE, HIGH, TOP, CRANE, REVEAL, MONSTER, TOGETHER, HAND, FLY_BY, PASS_OVER, DOORWAY, SILHOUETTE -> false;
		};
	}

	/** Whether the camera follows behind, on the way the target came where there is no other. */
	public boolean follows() {
		return kind == Kind.CHASE || kind == Kind.STAIRS;
	}

	/** Whether the camera moves on into this shot from the one before, without a cut. */
	public boolean continues(@Nullable Shot before) {
		return before != null && before != this && follows() && before.follows();
	}
}
