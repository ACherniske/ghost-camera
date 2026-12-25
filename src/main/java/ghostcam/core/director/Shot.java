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
 * {@link Kind#MONSTER} looks up at a big mob that comes for the target.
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

	public enum Kind {
		CHASE, SIDE, ORBIT, CAMERA, FIRST_PERSON, HUNTER, SURPRISE, PURSUIT, HERO, HIGH, TOP, CRANE, REVEAL, MONSTER
	}

	/** Blocks behind and above the eyes, as in the shot itself. */
	public record End(double distance, double height) {
	}

	public Shot(Kind kind, int camera, double yawOffset, double distance, double height, double turn, double seconds) {
		this(kind, camera, yawOffset, distance, height, turn, seconds, null);
	}

	/** The shot as it is so many seconds after the cut. */
	public Shot after(double shown) {
		if (end == null) {
			return this;
		}
		double part = Math.clamp(shown / (seconds * MOVES), 0, 1);
		part = part * part * (3 - 2 * part);
		return new Shot(kind, camera, yawOffset, distance + (end.distance() - distance) * part, height + (end.height() - height) * part, turn, seconds);
	}
}
