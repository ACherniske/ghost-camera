package ghostcam.core.audio;

import java.util.Locale;
import java.util.Optional;

/**
 * Which voice audio may be mirrored to a ghost viewer (spec §7.4): proximity and world audio yes;
 * whispers and private audio never; group audio only from the zone's broadcast group.
 */
public final class VoicePolicy {
	private VoicePolicy() {
	}

	public static boolean shouldMirror(VoiceKind kind, Optional<String> packetGroup, Optional<String> broadcastGroup) {
		return switch (kind) {
			case PROXIMITY, WORLD_AUDIO -> true;
			case WHISPER, PRIVATE -> false;
			case GROUP -> packetGroup.isPresent() && broadcastGroup.isPresent()
					&& normalize(packetGroup.get()).equals(normalize(broadcastGroup.get()));
		};
	}

	private static String normalize(String group) {
		return group.trim().toLowerCase(Locale.ROOT);
	}
}
