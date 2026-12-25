package ghostcam.core.director;

import org.jspecify.annotations.Nullable;

/**
 * A mob comes that the target has not noticed.
 *
 * @param yawOffset degrees from right behind the target to where a camera shows both of them, or null if there is no such place
 */
public record Surprise(@Nullable Double yawOffset) {
}
