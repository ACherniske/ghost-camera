package ghostcam.server.voice;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EntitySoundPacketEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.LocationalSoundPacketEvent;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.StaticSoundPacketEvent;
import ghostcam.GhostCam;
import ghostcam.server.GhostSessions;

/** Only loaded by Simple Voice Chat, so the mod works without it. */
public final class GhostVoicePlugin implements VoicechatPlugin {
	/** After other plugins, so that what they cancel is not copied. */
	private static final int LAST = -1000;

	@Override
	public String getPluginId() {
		return GhostCam.MOD_ID;
	}

	@Override
	public void registerEvents(EventRegistration registration) {
		var mirror = new VoiceMirror(GhostSessions::listening);
		registration.registerEvent(EntitySoundPacketEvent.class, mirror::entity, LAST);
		registration.registerEvent(LocationalSoundPacketEvent.class, mirror::locational, LAST);
		registration.registerEvent(StaticSoundPacketEvent.class, mirror::fixed, LAST);
		registration.registerEvent(MicrophonePacketEvent.class, mirror::spoken, LAST);
	}
}
