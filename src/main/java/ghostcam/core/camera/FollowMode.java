package ghostcam.core.camera;

/** How the camera follows a target. */
public enum FollowMode {
	/** Behind the target, turning with it. */
	CHASE,
	/** Around the target, at an angle the user picks. */
	ORBIT,
	/** Stays where it is and turns to the target. */
	LOOK_AT,
	/** Through the target's eyes. */
	FIRST_PERSON
}
