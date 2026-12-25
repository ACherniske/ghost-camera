package ghostcam.core.director;

/**
 * One shot of the automatic camera.
 *
 * <p>{@link Kind#SURPRISE} stands still where it shows the target and a mob that comes up unnoticed.
 * {@link Kind#PURSUIT} goes ahead of a target that runs, and looks back at it and the mob after it.
 *
 * @param camera the number of the saved camera of a {@link Kind#CAMERA} shot, else 0
 * @param yawOffset degrees the camera is turned round the target, away from right behind it
 * @param height blocks the camera is above the eyes
 * @param turn degrees a second it goes round the target
 * @param seconds how long it is shown
 */
public record Shot(Kind kind, int camera, double yawOffset, double distance, double height, double turn, double seconds) {
	public enum Kind {
		CHASE, SIDE, ORBIT, CAMERA, FIRST_PERSON, HUNTER, SURPRISE, PURSUIT
	}

}
