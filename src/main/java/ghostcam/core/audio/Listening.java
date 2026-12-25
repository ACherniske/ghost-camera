package ghostcam.core.audio;

import java.util.Optional;
import java.util.UUID;

/**
 * Whose ears a viewer uses.
 *
 * @param runner whether that is the player they follow; else it is the one nearest to the camera
 * @param broadcastGroup the voice chat group of the zone that may be heard, if any
 */
public record Listening(UUID viewer, UUID ears, boolean runner, Optional<String> broadcastGroup) {
}
