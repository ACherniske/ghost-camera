package ghostcam.core.director;

import org.jspecify.annotations.Nullable;

/**
 * Something that the viewer must see together with the target to understand what it does.
 *
 * @param yawOffset degrees from right behind the target to where a camera shows both of them, or null if there is no such place
 */
public record Point(Reason reason, @Nullable Double yawOffset) {
	public enum Reason {
		/** It is on the way of the target, which may get hurt there. */
		HAZARD,
		/** It nearly hurt the target. */
		CLOSE,
		/** The target looked at it and stopped or turned back. */
		HESITATES
	}
}
