package ghostcam.core.director;

/** Something that has just happened to the target, and is worth a shot of its own. */
public enum Event {
	/** It has come into a big room. */
	ROOM,
	/** It has picked something up. */
	FOUND,
	/** It has little health left. */
	WEAK,
	/** It opens a chest or a door, or pulls a lever. */
	USES,
	/** Something has hurt it. */
	HURT
}
