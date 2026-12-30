package ghostcam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.SavedCameras;
import ghostcam.core.geom.Box3i;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.run.RunClock;
import ghostcam.core.view.ViewMode;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.AudioMode;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneJson;
import ghostcam.net.BodyDamagedPayload;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.net.OwnScreenPayload;
import ghostcam.net.StayingMobsPayload;
import ghostcam.net.TargetDeathPayload;
import ghostcam.net.TargetInfoPayload;
import ghostcam.net.TargetRunPayload;
import ghostcam.net.TargetViewPayload;
import ghostcam.net.TargetWinPayload;
import ghostcam.net.ViewGrantedPayload;
import ghostcam.net.ViewRevokedPayload;
import ghostcam.net.ZoneEditPayload;
import ghostcam.net.ZoneEditResultPayload;
import ghostcam.net.ZoneListPayload;
import ghostcam.server.ServerConfigFile;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What 0.1.0 sends and has saved still means the same. The files in {@code v0.1.0} never change. */
class FirstReleaseTest {
	@TempDir
	Path folder;

	/** For the values of a message: every one is another, so that none can take another's place. */
	private int next;

	@BeforeAll
	static void minecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static String old(String name) throws IOException {
		try (var in = FirstReleaseTest.class.getResourceAsStream("/v0.1.0/" + name)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private Object value(Type type) throws ReflectiveOperationException {
		if (type instanceof ParameterizedType p) {
			Type of = p.getActualTypeArguments()[0];
			if (p.getRawType() == Optional.class) {
				return Optional.of(value(of));
			}
			// What effects look like is up to Minecraft.
			boolean effects = of.getTypeName().contains("MobEffectInstance");
			return p.getRawType() == Set.class ? Set.of(value(of)) : effects ? List.of() : List.of(value(of), value(of));
		}
		int n = ++next;
		if (type == boolean.class) {
			return n % 2 == 0;
		} else if (type == int.class || type == Integer.class) {
			return n;
		} else if (type == long.class) {
			return 5_000_000_000L + n;
		} else if (type == float.class) {
			return n + 0.25f;
		} else if (type == double.class || type == Double.class) {
			return n + 0.125;
		} else if (type == String.class) {
			return "text" + n;
		} else if (type == UUID.class) {
			return new UUID(n, n + 1);
		} else if (type == OptionalInt.class) {
			return OptionalInt.of(n);
		} else if (type == Identifier.class) {
			return Identifier.withDefaultNamespace("id" + n);
		} else if (type == Component.class) {
			return Component.literal("line" + n);
		} else if (type == ItemStack.class) {
			return ItemStack.EMPTY;
		} else if (type == Box3i.class) {
			return new Box3i(-n, -n - 1, -n - 2, n, n + 1, n + 2);
		}
		var record = (Class<?>) type;
		if (record.isEnum()) {
			return record.getEnumConstants()[n % record.getEnumConstants().length];
		}
		RecordComponent[] parts = record.getRecordComponents();
		var values = new Object[parts.length];
		for (int i = 0; i < parts.length; i++) {
			values[i] = value(parts[i].getGenericType());
		}
		return record.getDeclaredConstructor(Arrays.stream(parts).map(RecordComponent::getType).toArray(Class[]::new)).newInstance(values);
	}

	private <T extends CustomPacketPayload> String sent(StreamCodec<RegistryFriendlyByteBuf, T> codec, T message, String name) {
		var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
		codec.encode(buf, message);
		String hex = ByteBufUtil.hexDump(buf);
		var again = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
		codec.encode(again, codec.decode(buf));
		assertEquals(hex, ByteBufUtil.hexDump(again), "read and sent again");
		return message.type().id() + name + " " + hex;
	}

	private <T extends CustomPacketPayload> String sent(Class<T> type, StreamCodec<RegistryFriendlyByteBuf, T> codec) throws ReflectiveOperationException {
		next = 0;
		return sent(codec, type.cast(value(type)), "");
	}

	/**
	 * Camera and server need not have the same version of the mod. A message that has changed throws the player out,
	 * and so does an edit of a zone that the server does not know: what is new needs a message of its own, which is
	 * only sent to who has it.
	 */
	@Test
	void messagesAreTheSame() throws Exception {
		var lines = new ArrayList<String>();
		lines.add(sent(BodyDamagedPayload.class, BodyDamagedPayload.STREAM_CODEC));
		lines.add(sent(CameraUpdatePayload.class, CameraUpdatePayload.STREAM_CODEC));
		lines.add(sent(OwnScreenPayload.class, OwnScreenPayload.STREAM_CODEC));
		lines.add(sent(StayingMobsPayload.class, StayingMobsPayload.STREAM_CODEC));
		lines.add(sent(TargetDeathPayload.class, TargetDeathPayload.STREAM_CODEC));
		lines.add(sent(TargetInfoPayload.class, TargetInfoPayload.STREAM_CODEC));
		lines.add(sent(TargetRunPayload.class, TargetRunPayload.STREAM_CODEC));
		lines.add(sent(TargetViewPayload.class, TargetViewPayload.STREAM_CODEC));
		lines.add(sent(TargetWinPayload.class, TargetWinPayload.STREAM_CODEC));
		lines.add(sent(ViewGrantedPayload.class, ViewGrantedPayload.STREAM_CODEC));
		lines.add(sent(ViewRevokedPayload.class, ViewRevokedPayload.STREAM_CODEC));
		lines.add(sent(ZoneEditResultPayload.class, ZoneEditResultPayload.STREAM_CODEC));
		lines.add(sent(ZoneListPayload.class, ZoneListPayload.STREAM_CODEC));
		for (Class<?> edit : ZoneEdit.class.getPermittedSubclasses()) {
			next = 0;
			lines.add(sent(ZoneEditPayload.STREAM_CODEC, new ZoneEditPayload((ZoneEdit) value(edit)), " " + edit.getSimpleName()));
		}
		// Sent as numbers.
		for (Class<?> choice : List.of(AudioMode.class, CameraKind.class, ViewMode.class, RunClock.State.class)) {
			lines.add(choice.getSimpleName() + " " + Arrays.toString(choice.getEnumConstants()));
		}
		assertEquals(old("messages.txt"), String.join("\n", lines) + "\n");
	}

	/** Every value of the old file is in the new one, which may have more. */
	private static void holds(JsonElement old, JsonElement now, String where) {
		if (old instanceof JsonObject o) {
			for (String key : o.keySet()) {
				assertTrue(now.getAsJsonObject().has(key), where + "." + key + " is gone");
				holds(o.get(key), now.getAsJsonObject().get(key), where + "." + key);
			}
		} else if (old instanceof JsonArray list) {
			assertEquals(list.size(), now.getAsJsonArray().size(), where);
			for (int i = 0; i < list.size(); i++) {
				holds(list.get(i), now.getAsJsonArray().get(i), where + "[" + i + "]");
			}
		} else {
			assertEquals(old, now, where);
		}
	}

	private Path file(String name) throws IOException {
		return Files.writeString(folder.resolve(name), old(name));
	}

	/** None of them is at what it is by default. */
	@Test
	void settingsAreKept() throws IOException {
		Path file = file("client-settings.json");
		var loaded = ClientSettings.load(file);
		assertEquals(Optional.empty(), loaded.problem());
		loaded.settings().save(file);
		holds(JsonParser.parseString(old("client-settings.json")), JsonParser.parseString(Files.readString(file)), "settings");
	}

	@Test
	void camerasAreKept() throws IOException {
		Path file = file("cameras.json");
		var loaded = SavedCameras.load(file);
		assertEquals(Optional.empty(), loaded.problem());
		loaded.cameras().save(file);
		holds(JsonParser.parseString(old("cameras.json")), JsonParser.parseString(Files.readString(file)), "file");
	}

	@Test
	void zonesAreKept() throws IOException {
		var parsed = ZoneJson.fromJsonSkippingBad(old("zones.json"));
		assertEquals(List.of(), parsed.problems());
		holds(JsonParser.parseString(old("zones.json")), JsonParser.parseString(ZoneJson.toJson(parsed.zones())), "file");
	}

	@Test
	void serverSettingsAreKept() throws IOException {
		var players = new Access.Listed(Set.of(new UUID(0, 10)));
		assertEquals(new ServerConfig(true, players, new Access.Everyone(), 1234, 99, 5), ServerConfigFile.load(file("ghostcam-server.json")));
	}
}
