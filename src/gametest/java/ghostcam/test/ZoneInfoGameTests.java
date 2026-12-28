package ghostcam.test;

import ghostcam.core.geom.Box3i;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.net.ViewGrantedPayload;
import ghostcam.net.ZoneListPayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneStore;
import ghostcam.test.GhostTestKit.RecordingSink;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Which zones each player is told about. Concurrent tests add and remove zones too, so tests look for their
 * own zone in the newest list and never at the whole list.
 */
public class ZoneInfoGameTests {
	private static final double BODY_OFFSET = 300;
	private static final int ZONE_Y = 230;

	private static ServerPlayer player(GameTestHelper helper) {
		return TestPlayers.survivalAt(helper, Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)).add(BODY_OFFSET, 0, 0));
	}

	private static int listsSent(ServerPlayer player) {
		return RecordingSink.INSTANCE.sentTo(player, ZoneListPayload.class).size();
	}

	private static Optional<ZoneInfo> told(ServerPlayer player, String zoneId) {
		var lists = RecordingSink.INSTANCE.sentTo(player, ZoneListPayload.class);
		return lists.isEmpty() ? Optional.empty()
				: lists.getLast().zones().stream().filter(z -> z.id().equals(zoneId)).findFirst();
	}

	private static Box3i box(GameTestHelper helper, int dy) {
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		return Box3i.of(o.getX(), o.getY() + ZONE_Y + dy, o.getZ(), o.getX() + 7, o.getY() + ZONE_Y + dy + 3, o.getZ() + 7);
	}

	private static String freshId(GameTestHelper helper) {
		String id = "z" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
		TestPlayers.atEnd(helper, () -> {
			ZoneStore store = ZoneStore.get(helper.getLevel().getServer());
			store.registry().remove(id);
			store.setDirty();
		});
		return id;
	}

	private static void run(ServerPlayer player, String command) {
		player.level().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), "ghostcam " + command);
	}

	private static String corners(Box3i b) {
		return b.minX() + " " + b.minY() + " " + b.minZ() + " " + b.maxX() + " " + b.maxY() + " " + b.maxZ();
	}

	@GameTest
	public void joiningPlayerIsToldTheZones(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zone(helper, box(helper, 0), new Access.Everyone());
		ServerPlayer player = player(helper);
		helper.assertValueEqual(told(player, zone.id()),
				Optional.of(new ZoneInfo(zone.id(), zone.name(), zone.dimension(), zone.boxes())), "zone told on join");
		helper.succeed();
	}

	/** For a recording that began after the player joined. */
	@GameTest
	public void viewBringsTheZonesAgain(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zone(helper, box(helper, 0), new Access.Everyone());
		ServerPlayer player = player(helper);
		Vec3 camera = Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO).above(ZONE_Y + 1));
		GhostTestKit.submit(sessions, player, camera.x, camera.y, camera.z, true);
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					// Other tests change their zones too, and everyone is told.
					var sent = RecordingSink.INSTANCE.sentTo(player, CustomPacketPayload.class);
					int granted = IntStream.range(0, sent.size()).filter(i -> sent.get(i) instanceof ViewGrantedPayload).findFirst().orElse(0);
					helper.assertTrue(granted > 0, "granted");
					helper.assertTrue(sent.get(granted - 1) instanceof ZoneListPayload list && list.zones().stream().anyMatch(z -> z.id().equals(zone.id())), "the zones right before");
				})
				.thenSucceed();
	}

	@GameTest
	public void createdZoneIsSentToPlayers(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		ServerPlayer other = player(helper);
		String id = freshId(helper);
		run(owner, "zone create " + id + " " + corners(box(helper, 0)));
		helper.assertValueEqual(told(owner, id).map(ZoneInfo::boxes), Optional.of(List.of(box(helper, 0))), "the owner's copy");
		helper.assertValueEqual(told(other, id).map(ZoneInfo::boxes), Optional.of(List.of(box(helper, 0))), "another player's copy");
		helper.succeed();
	}

	@GameTest
	public void zoneNotVisibleToPlayerIsNotSent(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer allowed = player(helper);
		ServerPlayer barred = player(helper);
		Zone zone = GhostTestKit.zone(helper, box(helper, 0), new Access.Listed(Set.of(allowed.getUUID())));
		int before = listsSent(barred);
		String id = freshId(helper);
		run(allowed, "zone create " + id + " " + corners(box(helper, 10)));
		helper.assertTrue(told(allowed, zone.id()).isPresent(), "the listed viewer is told");
		helper.assertTrue(listsSent(barred) > before && told(barred, id).isPresent(), "the other player gets the list too");
		helper.assertTrue(told(barred, zone.id()).isEmpty(), "but without the zone they may not view");
		helper.succeed();
	}

	@GameTest
	public void removedZoneLeavesTheList(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		String id = freshId(helper);
		run(owner, "zone create " + id + " " + corners(box(helper, 0)));
		helper.assertTrue(told(owner, id).isPresent(), "told first");
		run(owner, "zone remove " + id);
		helper.assertTrue(told(owner, id).isEmpty(), "gone from the newest list");
		helper.succeed();
	}

	@GameTest
	public void addBoxResendsTheZone(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		String id = freshId(helper);
		run(owner, "zone create " + id + " " + corners(box(helper, 0)));
		run(owner, "zone addbox " + id + " " + corners(box(helper, 10)));
		helper.assertValueEqual(told(owner, id).map(ZoneInfo::boxes),
				Optional.of(List.of(box(helper, 0), box(helper, 10))), "both boxes");
		helper.succeed();
	}

	/** Runs alone in its own batch: it changes the server's config. */
	@GameTest(environment = "ghostcam-test:zone_list")
	public void disabledConfigSendsEmptyList(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Path file = FabricLoader.getInstance().getConfigDir().resolve("ghostcam-server.json");
		String original = read(file);
		TestPlayers.atEnd(helper, () -> {
			write(file, original);
			sessions.reloadConfig();
		});
		Zone zone = GhostTestKit.zone(helper, box(helper, 0), new Access.Everyone());
		ServerPlayer player = player(helper);
		helper.assertTrue(told(player, zone.id()).isPresent(), "told first");
		write(file, "{\"enabled\": false}");
		sessions.reloadConfig();
		helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ZoneListPayload.class).getLast(),
				new ZoneListPayload(List.of()), "list while off");
		write(file, "{\"enabled\": true}");
		sessions.reloadConfig();
		helper.assertTrue(told(player, zone.id()).isPresent(), "told again when back on");
		helper.succeed();
	}

	private static String read(Path file) {
		try {
			return Files.readString(file);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void write(Path file, String text) {
		try {
			Files.writeString(file, text);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
