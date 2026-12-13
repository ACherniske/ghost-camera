package ghostcam.core.zone;

import java.util.Optional;

/** Per-zone settings. {@code broadcastGroup} is the voice chat group whose audio may be mirrored. */
public record ZoneSettings(double holdSeconds, AudioMode defaultAudioMode, Optional<String> broadcastGroup) {
	public static ZoneSettings defaults() {
		return new ZoneSettings(4.0, AudioMode.RUNNER, Optional.empty());
	}
}
