package ghostcam.core.zone;

import java.util.Optional;

/** Per-zone settings. {@code broadcastGroup} is the voice chat group whose audio may be mirrored, {@code timer} where runs are timed. */
public record ZoneSettings(double holdSeconds, AudioMode defaultAudioMode, Optional<String> broadcastGroup, RunTimer timer) {
	public static ZoneSettings defaults() {
		return new ZoneSettings(4.0, AudioMode.RUNNER, Optional.empty(), RunTimer.OFF);
	}

	ZoneSettings withBroadcastGroup(Optional<String> group) {
		return new ZoneSettings(holdSeconds, defaultAudioMode, group, timer);
	}

	ZoneSettings withTimer(RunTimer timer) {
		return new ZoneSettings(holdSeconds, defaultAudioMode, broadcastGroup, timer);
	}
}
