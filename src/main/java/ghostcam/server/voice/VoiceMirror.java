package ghostcam.server.voice;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EntitySoundPacketEvent;
import de.maxhenkel.voicechat.api.events.LocationalSoundPacketEvent;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.SoundPacketEvent;
import de.maxhenkel.voicechat.api.events.StaticSoundPacketEvent;
import ghostcam.core.audio.Listening;
import ghostcam.core.audio.VoiceKind;
import ghostcam.core.audio.VoicePolicy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/** Copies the voice chat that one player hears to the viewers who use that player's ears. Runs on voice chat's threads. */
final class VoiceMirror {
	/** What is sent here comes back as events, and two viewers may even follow each other. */
	private static final ThreadLocal<Boolean> COPYING = ThreadLocal.withInitial(() -> false);

	private final Supplier<List<Listening>> listening;

	VoiceMirror(Supplier<List<Listening>> listening) {
		this.listening = listening;
	}

	void entity(EntitySoundPacketEvent event) {
		var packet = event.getPacket();
		VoiceKind kind = packet.isWhispering() ? VoiceKind.WHISPER : kind(event.getSource(), true);
		heard(event, kind, (api, viewer) -> api.sendEntitySoundPacketTo(viewer, packet));
	}

	void locational(LocationalSoundPacketEvent event) {
		var packet = event.getPacket();
		heard(event, kind(event.getSource(), true), (api, viewer) -> api.sendLocationalSoundPacketTo(viewer, packet));
	}

	void fixed(StaticSoundPacketEvent event) {
		var packet = event.getPacket();
		heard(event, kind(event.getSource(), false), (api, viewer) -> api.sendStaticSoundPacketTo(viewer, packet));
	}

	/** Voice chat does not send players their own voice, but it belongs to the film. */
	void spoken(MicrophonePacketEvent event) {
		var speaker = event.getSenderConnection();
		if (COPYING.get() || speaker == null || event.isCancelled()) {
			return;
		}
		UUID id = speaker.getPlayer().getUuid();
		var packet = event.getPacket();
		VoiceKind kind = packet.isWhispering() ? VoiceKind.WHISPER : speaker.getGroup() != null ? VoiceKind.GROUP : VoiceKind.PROXIMITY;
		copy(event.getVoicechat(), id, kind, speaker.getGroup(), (api, viewer) -> api.sendEntitySoundPacketTo(viewer, packet.entitySoundPacketBuilder().entityUuid(id).build()));
	}

	/** Anything not known for sure is private. */
	private static VoiceKind kind(String source, boolean somewhere) {
		return switch (source) {
			case SoundPacketEvent.SOURCE_GROUP -> VoiceKind.GROUP;
			case SoundPacketEvent.SOURCE_PROXIMITY -> somewhere ? VoiceKind.PROXIMITY : VoiceKind.PRIVATE;
			case SoundPacketEvent.SOURCE_PLUGIN -> somewhere ? VoiceKind.WORLD_AUDIO : VoiceKind.PRIVATE;
			default -> VoiceKind.PRIVATE;
		};
	}

	private void heard(SoundPacketEvent<?> event, VoiceKind kind, BiConsumer<VoicechatServerApi, VoicechatConnection> send) {
		var receiver = event.getReceiverConnection();
		if (COPYING.get() || receiver == null || event.isCancelled()) {
			return;
		}
		UUID id = receiver.getPlayer().getUuid();
		var sender = event.getSenderConnection();
		copy(event.getVoicechat(), id, kind, sender == null ? null : sender.getGroup(), send);
		boolean usesOthersEars = listening.get().stream().anyMatch(l -> l.runner() && l.viewer().equals(id));
		if (usesOthersEars && (kind == VoiceKind.PROXIMITY || kind == VoiceKind.WHISPER || kind == VoiceKind.WORLD_AUDIO)) {
			event.cancel();
		}
	}

	private void copy(VoicechatServerApi api, UUID ears, VoiceKind kind, @Nullable Group group, BiConsumer<VoicechatServerApi, VoicechatConnection> send) {
		for (Listening l : listening.get()) {
			if (!l.ears().equals(ears) || !VoicePolicy.shouldMirror(kind, Optional.ofNullable(group).map(Group::getName), l.broadcastGroup())) {
				continue;
			}
			VoicechatConnection viewer = api.getConnectionOf(l.viewer());
			if (viewer == null || !viewer.isConnected() || viewer.isDisabled() || kind == VoiceKind.GROUP && sameGroup(viewer.getGroup(), group)) {
				continue;
			}
			COPYING.set(true);
			try {
				send.accept(api, viewer);
			} finally {
				COPYING.set(false);
			}
		}
	}

	private static boolean sameGroup(@Nullable Group a, @Nullable Group b) {
		return a != null && b != null && a.getId().equals(b.getId());
	}
}
