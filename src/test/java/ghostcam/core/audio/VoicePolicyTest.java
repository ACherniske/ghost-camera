package ghostcam.core.audio;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class VoicePolicyTest {
	static final Optional<String> BROADCAST = Optional.of("Decked Out");

	@Test
	void proximityAndWorldAudioMirrored() {
		assertTrue(VoicePolicy.shouldMirror(VoiceKind.PROXIMITY, Optional.empty(), BROADCAST));
		assertTrue(VoicePolicy.shouldMirror(VoiceKind.WORLD_AUDIO, Optional.empty(), Optional.empty()));
	}

	@Test
	void whisperNeverMirrored() {
		assertFalse(VoicePolicy.shouldMirror(VoiceKind.WHISPER, Optional.empty(), BROADCAST));
		assertFalse(VoicePolicy.shouldMirror(VoiceKind.WHISPER, BROADCAST, BROADCAST));
	}

	@Test
	void privateNeverMirrored() {
		assertFalse(VoicePolicy.shouldMirror(VoiceKind.PRIVATE, BROADCAST, BROADCAST));
	}

	@Test
	void groupMirroredOnlyForBroadcastGroup() {
		assertTrue(VoicePolicy.shouldMirror(VoiceKind.GROUP, Optional.of("decked out "), BROADCAST));
		assertFalse(VoicePolicy.shouldMirror(VoiceKind.GROUP, Optional.of("Builders"), BROADCAST));
		assertFalse(VoicePolicy.shouldMirror(VoiceKind.GROUP, Optional.empty(), BROADCAST));
	}

	@Test
	void groupNotMirroredWhenZoneHasNoBroadcastGroup() {
		assertFalse(VoicePolicy.shouldMirror(VoiceKind.GROUP, Optional.of("Decked Out"), Optional.empty()));
	}
}
