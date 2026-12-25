package ghostcam.server.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.ServerPlayer;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EntitySoundPacketEvent;
import de.maxhenkel.voicechat.api.events.LocationalSoundPacketEvent;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.SoundPacketEvent;
import de.maxhenkel.voicechat.api.events.StaticSoundPacketEvent;
import de.maxhenkel.voicechat.api.packets.EntitySoundPacket;
import de.maxhenkel.voicechat.api.packets.LocationalSoundPacket;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import de.maxhenkel.voicechat.api.packets.StaticSoundPacket;
import ghostcam.core.audio.Listening;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** Voice chat's side is played by proxies that answer only what a test set up. */
class VoiceMirrorTest {
	private static final UUID VIEWER = new UUID(0, 1);
	private static final UUID RUNNER = new UUID(0, 2);
	private static final UUID TALKER = new UUID(0, 3);

	private final Map<UUID, VoicechatConnection> connections = new HashMap<>();
	private final List<String> sent = new ArrayList<>();
	private boolean cancelled;
	private List<Listening> listening = List.of(new Listening(VIEWER, RUNNER, true, Optional.of("Decked Out")));
	private final VoiceMirror mirror = new VoiceMirror(() -> listening);
	private final VoicechatServerApi api = fake(VoicechatServerApi.class, Map.of(
			"getConnectionOf", a -> connections.get(a[0]),
			"sendEntitySoundPacketTo", a -> send("entity", a),
			"sendLocationalSoundPacketTo", a -> send("place", a),
			"sendStaticSoundPacketTo", a -> send("static", a)));

	VoiceMirrorTest() {
		for (UUID id : List.of(VIEWER, RUNNER, TALKER)) {
			connect(id, null);
		}
	}

	private Object send(String how, Object[] args) {
		sent.add(how + " to " + ((VoicechatConnection) args[0]).getPlayer().getUuid().getLeastSignificantBits());
		return null;
	}

	@SuppressWarnings("unchecked")
	private static <T> T fake(Class<T> type, Map<String, Function<Object[], Object>> answers) {
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
			var answer = answers.get(method.getName());
			if (answer == null) {
				throw new AssertionError("not expected: " + method);
			}
			return answer.apply(args);
		});
	}

	private static Group group(String name) {
		return name == null ? null : fake(Group.class, Map.of("getName", a -> name, "getId", a -> UUID.nameUUIDFromBytes(name.getBytes())));
	}

	private void connect(UUID id, String group) {
		var player = fake(ServerPlayer.class, Map.of("getUuid", a -> id));
		var of = group(group);
		connections.put(id, fake(VoicechatConnection.class, Map.of("getPlayer", a -> player, "getGroup", a -> of, "isConnected", a -> true, "isDisabled", a -> false)));
	}

	private Map<String, Function<Object[], Object>> event(Object packet, String source, UUID receiver, UUID sender) {
		return Map.of("getPacket", a -> packet, "getSource", a -> source, "getReceiverConnection", a -> connections.get(receiver),
				"getSenderConnection", a -> connections.get(sender), "getVoicechat", a -> api, "isCancelled", a -> cancelled, "cancel", a -> cancelled = true);
	}

	private void talk(String source, boolean whisper, UUID receiver) {
		var packet = fake(EntitySoundPacket.class, Map.of("isWhispering", a -> whisper));
		mirror.entity(fake(EntitySoundPacketEvent.class, event(packet, source, receiver, TALKER)));
	}

	private void groupTalk(UUID receiver) {
		mirror.fixed(fake(StaticSoundPacketEvent.class, event(fake(StaticSoundPacket.class, Map.of()), SoundPacketEvent.SOURCE_GROUP, receiver, TALKER)));
	}

	private void speak(boolean whisper) {
		var out = fake(EntitySoundPacket.class, Map.of());
		var from = new UUID[1];
		var self = new EntitySoundPacket.Builder<?>[1];
		self[0] = fake(EntitySoundPacket.Builder.class, Map.of("entityUuid", a -> {
			from[0] = (UUID) a[0];
			return self[0];
		}, "build", a -> {
			assertEquals(RUNNER, from[0]);
			return out;
		}));
		var builder = self[0];
		var packet = fake(MicrophonePacket.class, Map.of("isWhispering", a -> whisper, "entitySoundPacketBuilder", a -> builder));
		mirror.spoken(fake(MicrophonePacketEvent.class, event(packet, "", RUNNER, RUNNER)));
	}

	@Test
	void proximityVoiceIsCopied() {
		talk(SoundPacketEvent.SOURCE_PROXIMITY, false, RUNNER);
		assertEquals(List.of("entity to 1"), sent);
		assertEquals(false, cancelled, "the runner still hears it");
	}

	@Test
	void whispersAndUnknownVoiceAreNever() {
		talk(SoundPacketEvent.SOURCE_PROXIMITY, true, RUNNER);
		talk(SoundPacketEvent.SOURCE_SPECTATOR, false, RUNNER);
		talk("something new", false, RUNNER);
		mirror.fixed(fake(StaticSoundPacketEvent.class, event(fake(StaticSoundPacket.class, Map.of()), SoundPacketEvent.SOURCE_PLUGIN, RUNNER, TALKER)));
		assertEquals(List.of(), sent);
	}

	@Test
	void worldAudioIsCopied() {
		mirror.locational(fake(LocationalSoundPacketEvent.class,
				event(fake(LocationalSoundPacket.class, Map.of()), SoundPacketEvent.SOURCE_PLUGIN, RUNNER, UUID.randomUUID())));
		talk(SoundPacketEvent.SOURCE_PLUGIN, false, RUNNER);
		assertEquals(List.of("place to 1", "entity to 1"), sent);
	}

	@Test
	void onlyTheBroadcastGroupIsCopied() {
		connect(TALKER, "Secret plans");
		groupTalk(RUNNER);
		assertEquals(List.of(), sent);
		connect(TALKER, "decked out");
		groupTalk(RUNNER);
		assertEquals(List.of("static to 1"), sent);
	}

	@Test
	void noGroupIsCopiedWithoutABroadcastGroup() {
		listening = List.of(new Listening(VIEWER, RUNNER, true, Optional.empty()));
		connect(TALKER, "Decked Out");
		groupTalk(RUNNER);
		assertEquals(List.of(), sent);
	}

	@Test
	void aViewerInTheGroupDoesNotHearItTwice() {
		connect(TALKER, "Decked Out");
		connect(VIEWER, "Decked Out");
		groupTalk(RUNNER);
		assertEquals(List.of(), sent);
		groupTalk(VIEWER);
		assertEquals(false, cancelled, "their own group stays");
	}

	@Test
	void theRunnersOwnVoiceIsCopied() {
		speak(false);
		assertEquals(List.of("entity to 1"), sent);
	}

	@Test
	void theRunnersWhispersAndPrivateGroupAreNot() {
		speak(true);
		connect(RUNNER, "Secret plans");
		speak(false);
		assertEquals(List.of(), sent);
		connect(RUNNER, "Decked Out");
		speak(false);
		assertEquals(List.of("entity to 1"), sent);
	}

	@Test
	void whatIsSaidAtTheViewersBodyIsOffInRunnerMode() {
		talk(SoundPacketEvent.SOURCE_PROXIMITY, false, VIEWER);
		assertEquals(true, cancelled);
		cancelled = false;
		listening = List.of(new Listening(VIEWER, RUNNER, false, Optional.empty()));
		talk(SoundPacketEvent.SOURCE_PROXIMITY, false, VIEWER);
		assertEquals(false, cancelled, "not in camera mode");
	}

	@Test
	void whatAnotherPluginCancelledIsNotCopied() {
		cancelled = true;
		talk(SoundPacketEvent.SOURCE_PROXIMITY, false, RUNNER);
		assertEquals(List.of(), sent);
	}

	@Test
	void aViewerWithoutVoiceChatIsLeftOut() {
		connections.remove(VIEWER);
		talk(SoundPacketEvent.SOURCE_PROXIMITY, false, RUNNER);
		assertEquals(List.of(), sent);
	}
}
