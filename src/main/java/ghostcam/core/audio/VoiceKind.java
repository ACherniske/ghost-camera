package ghostcam.core.audio;

/** What kind of voice-chat audio a packet carries. WORLD_AUDIO = discs, note-block heads, goat horns. */
public enum VoiceKind {
	PROXIMITY,
	WHISPER,
	WORLD_AUDIO,
	GROUP,
	PRIVATE
}
