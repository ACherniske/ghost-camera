package ghostcam.test;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.ChunkXZ;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.view.ChunkPlanner;
import ghostcam.core.view.ViewMode;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.Zone;
import ghostcam.net.ViewGrantedPayload;
import ghostcam.net.ViewRevokedPayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.PayloadSink;
import ghostcam.server.ZoneStore;
import ghostcam.test.GhostTestKit.RecordingSink;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The /ghostcam commands, run as mock players, who are not op. Replies are read from the player's chat packets. */
public class CommandGameTests {
	private static final double BODY_OFFSET = 300;
	/** High enough that a second box beside the test's own column meets no neighbouring test's zone. */
	private static final int ADD_BOX_Y = 110;

	private static MinecraftServer server(GameTestHelper helper) {
		return helper.getLevel().getServer();
	}

	private static ZoneStore store(GameTestHelper helper) {
		return ZoneStore.get(server(helper));
	}

	private static ServerPlayer farPlayer(GameTestHelper helper) {
		return TestPlayers.survivalAt(helper, Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)).add(BODY_OFFSET, 0, 0));
	}

	private static void run(CommandSourceStack source, String command) {
		source.getServer().getCommands().performPrefixedCommand(source, "ghostcam " + command);
	}

	private static void run(ServerPlayer player, String command) {
		run(player.createCommandSourceStack(), command);
	}

	/** The player with the console's permissions. */
	private static CommandSourceStack asAdmin(ServerPlayer player) {
		return player.createCommandSourceStack()
				.withPermission(player.level().getServer().createCommandSourceStack().permissions());
	}

	/**
	 * The mod's chat lines sent to the player since the last look. What concurrent tests broadcast is left
	 * out: joins and leaves (translated messages, ours are plain) and the framework's failure reports.
	 */
	private static List<String> replies(ServerPlayer player) {
		return PacketCapture.of(player).ofType(ClientboundSystemChatPacket.class).stream()
				.map(ClientboundSystemChatPacket::content)
				.filter(c -> !(c.getContents() instanceof TranslatableContents))
				.map(Component::getString)
				.filter(line -> !line.contains("ghostcam-test:"))
				.toList();
	}

	/** A fresh zone id; a zone made with it is removed when the test ends. */
	private static String freshId(GameTestHelper helper) {
		String id = "c" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
		TestPlayers.atEnd(helper, () -> {
			store(helper).registry().remove(id);
			store(helper).setDirty();
		});
		return id;
	}

	/** An 8x8x8 box at the test's corner, moved by the offset. */
	private static Box3i box(GameTestHelper helper, int dx, int dy) {
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		return Box3i.of(o.getX() + dx, o.getY() + dy, o.getZ(), o.getX() + dx + 7, o.getY() + dy + 7, o.getZ() + 7);
	}

	/** Both corners as command arguments, the higher one first: the order must not matter. */
	private static String corners(Box3i b) {
		return b.maxX() + " " + b.maxY() + " " + b.maxZ() + " " + b.minX() + " " + b.minY() + " " + b.minZ();
	}

	private static int chunks(Box3i... boxes) {
		return ChunkPlanner.chunksOf(List.of(boxes)).size();
	}

	/** Plain decimals: far coordinates print as 1.0E7 otherwise, which commands reject. */
	private static String centre(Box3i b) {
		return String.format(Locale.ROOT, "%.3f %.3f %.3f", b.minX() + 4.0, b.minY() + 4.0, b.minZ() + 4.0);
	}

	/** Runs the edit and checks that it marks the zones for saving. */
	private static void runAndExpectSave(GameTestHelper helper, CommandSourceStack source, String command) {
		store(helper).setDirty(false);
		run(source, command);
		helper.assertTrue(store(helper).isDirty(), "zones will be saved after: " + command);
	}

	@GameTest
	public void nonOpCanCreateZone(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer player = farPlayer(helper);
		String id = freshId(helper);
		Box3i box = box(helper, 0, 0);
		replies(player);
		runAndExpectSave(helper, player.createCommandSourceStack(), "zone create " + id + " " + corners(box));
		Zone zone = store(helper).registry().get(id).orElseThrow();
		helper.assertValueEqual(zone.boxes(), List.of(box), "boxes");
		helper.assertValueEqual(zone.owners(), Set.of(player.getUUID()), "owners");
		helper.assertValueEqual(zone.dimension(), GhostTestKit.dimension(helper), "dimension");
		helper.assertValueEqual(replies(player), List.of("Created zone " + id + " (" + chunks(box) + " chunks)"), "reply");
		run(player, "zone create " + id + " " + corners(box));
		helper.assertValueEqual(replies(player), List.of("Can't create zone: id taken"), "second reply");
		run(player, "zone list");
		helper.assertTrue(replies(player).contains(id + " " + zone.dimension() + " 1 boxes, " + chunks(box) + " chunks"), "zone listed");
		helper.succeed();
	}

	@GameTest
	public void nonOwnerCannotRemoveZone(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer owner = farPlayer(helper);
		ServerPlayer other = farPlayer(helper);
		String id = freshId(helper);
		run(owner, "zone create " + id + " " + corners(box(helper, 0, 0)));
		replies(other);
		run(other, "zone remove " + id);
		helper.assertTrue(store(helper).registry().get(id).isPresent(), "zone still there");
		helper.assertValueEqual(replies(other), List.of("Can't remove zone: not permitted"), "reply");
		replies(owner);
		runAndExpectSave(helper, owner.createCommandSourceStack(), "zone remove " + id);
		helper.assertTrue(store(helper).registry().get(id).isEmpty(), "removed by its owner");
		helper.assertValueEqual(replies(owner), List.of("Removed zone " + id), "owner's reply");
		helper.succeed();
	}

	@GameTest
	public void adminRemovesAnyZoneAndEndsItsViews(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer viewer = farPlayer(helper);
		ServerPlayer admin = farPlayer(helper);
		GhostTestKit.submit(sessions, viewer, GhostTestKit.centerX(zone), GhostTestKit.centerY(zone), GhostTestKit.centerZ(zone), true);
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(viewer).isPresent(), "granted first");
					runAndExpectSave(helper, asAdmin(admin), "zone remove " + zone.id());
					helper.assertTrue(store(helper).registry().get(zone.id()).isEmpty(), "zone removed");
					helper.assertTrue(sessions.viewOf(viewer).isEmpty(), "view ended");
					helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(viewer, ViewRevokedPayload.class),
							List.of(new ViewRevokedPayload(zone.id(), "zone removed")), "reason");
				})
				.thenSucceed();
	}

	@GameTest
	public void addBoxReachesActiveViewers(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		ServerPlayer owner = farPlayer(helper);
		String id = freshId(helper);
		Box3i first = box(helper, 0, ADD_BOX_Y);
		// More than a view distance away, so its chunks are not in the first view's ring.
		Box3i second = box(helper, 320, ADD_BOX_Y);
		ChunkXZ added = new ChunkXZ(Math.floorDiv(second.minX(), 16), Math.floorDiv(second.minZ(), 16));
		run(owner, "zone create " + id + " " + corners(first));
		run(owner, "view " + centre(first));
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(owner).isPresent(), "granted first");
					helper.assertFalse(sessions.viewOf(owner).orElseThrow().contains(added.x(), added.z(), true), "not in view before");
					Vec3 camera = sessions.cameraOf(owner).orElseThrow();
					replies(owner);
					runAndExpectSave(helper, owner.createCommandSourceStack(), "zone addbox " + id + " " + corners(second));
					helper.assertValueEqual(replies(owner),
							List.of("Added a box to zone " + id + " (" + chunks(first, second) + " chunks)"), "reply");
					helper.assertTrue(sessions.viewOf(owner).orElseThrow().contains(added.x(), added.z(), true), "new box in view");
					helper.assertTrue(owner.getChunkTrackingView().contains(added.x(), added.z(), true), "new box's chunks tracked");
					helper.assertValueEqual(sessions.cameraOf(owner).orElseThrow(), camera, "camera kept");
					helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(owner, ViewGrantedPayload.class).size(), 2, "grants sent");
					helper.assertTrue(RecordingSink.INSTANCE.sentTo(owner, ViewRevokedPayload.class).isEmpty(), "never revoked");
				})
				.thenSucceed();
	}

	@GameTest
	public void viewCommandGrantsInsideZone(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = farPlayer(helper);
		replies(player);
		run(player, "view " + centre(zone.boxes().getFirst()));
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(player).isPresent(), "granted");
					helper.assertValueEqual(replies(player), List.of("Ghost view on in zone " + zone.id()), "reply");
					run(player, "view off");
					helper.assertTrue(sessions.viewOf(player).isEmpty(), "ended");
					helper.assertValueEqual(replies(player), List.of("Ghost view off"), "reply to off");
					helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewRevokedPayload.class),
							List.of(new ViewRevokedPayload(zone.id(), "turned off by command")), "reason");
					run(player, "view off");
					helper.assertValueEqual(replies(player), List.of("You are not in ghost view"), "reply to a second off");
				})
				.thenSucceed();
	}

	/** Asked twice: the payload is only sent once, but the command must answer every time. */
	@GameTest
	public void viewCommandOutsideZoneIsDenied(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		ServerPlayer player = farPlayer(helper);
		String outside = centre(box(helper, 0, ADD_BOX_Y + 100_000));
		replies(player);
		run(player, "view " + outside);
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(player).isEmpty(), "not granted");
					helper.assertValueEqual(replies(player), List.of("No ghost view: outside zone"), "reply");
					run(player, "view " + outside);
				})
				.thenIdle(1)
				.thenExecute(() -> helper.assertValueEqual(replies(player), List.of("No ghost view: outside zone"), "second reply"))
				.thenSucceed();
	}

	/** Both in one tick: the view must not come on after the player turned it off. */
	@GameTest
	public void viewOffCancelsAViewFromTheSameTick(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = farPlayer(helper);
		replies(player);
		run(player, "view " + centre(zone.boxes().getFirst()));
		run(player, "view off");
		helper.assertValueEqual(replies(player), List.of("No ghost view: cancelled", "Ghost view off"), "replies");
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(player).isEmpty(), "still off");
					helper.assertValueEqual(replies(player), List.of(), "later replies");
				})
				.thenSucceed();
	}

	@GameTest
	public void everyViewCommandIsAnswered(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = farPlayer(helper);
		replies(player);
		run(player, "view " + centre(box(helper, 0, ADD_BOX_Y + 100_000)));
		run(player, "view " + centre(zone.boxes().getFirst()));
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> helper.assertValueEqual(replies(player),
						List.of("No ghost view: replaced by a newer one", "Ghost view on in zone " + zone.id()), "replies"))
				.thenSucceed();
	}

	/** "execute in" moves the coordinates to another dimension, but not the player whose dimension the zone gets. */
	@GameTest
	public void commandsRefuseAnotherDimensionsCoordinates(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		ServerPlayer player = farPlayer(helper);
		CommandSourceStack elsewhere = player.createCommandSourceStack().withLevel(server(helper).getLevel(Level.NETHER));
		List<String> refused = List.of("Run this in the dimension you are in");
		String id = freshId(helper);
		Box3i box = box(helper, 0, 0);
		replies(player);
		run(elsewhere, "zone create " + id + " " + corners(box));
		helper.assertTrue(store(helper).registry().get(id).isEmpty(), "no zone made");
		helper.assertValueEqual(replies(player), refused, "reply to create");
		run(player, "zone create " + id + " " + corners(box));
		replies(player);
		run(elsewhere, "zone addbox " + id + " " + corners(box));
		helper.assertValueEqual(store(helper).registry().get(id).orElseThrow().boxes(), List.of(box), "boxes");
		helper.assertValueEqual(replies(player), refused, "reply to addbox");
		run(elsewhere, "view " + centre(box));
		helper.assertValueEqual(replies(player), refused, "reply to view");
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> helper.assertTrue(sessions.viewOf(player).isEmpty(), "no view"))
				.thenSucceed();
	}

	@GameTest
	public void consoleRemovesZonesButCannotOwnOne(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		CommandSourceStack console = server(helper).createCommandSourceStack();
		String id = freshId(helper);
		run(console, "zone create " + id + " " + corners(box(helper, 0, ADD_BOX_Y)));
		helper.assertTrue(store(helper).registry().get(id).isEmpty(), "no zone without a player to own it");
		runAndExpectSave(helper, console, "zone remove " + zone.id());
		helper.assertTrue(store(helper).registry().get(zone.id()).isEmpty(), "zone removed");
		helper.succeed();
	}

	/** The zone grows past wholeZoneMaxChunks while someone views it. */
	@GameTest
	public void addBoxCanTurnAViewIntoStreaming(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		ServerPlayer owner = farPlayer(helper);
		String id = freshId(helper);
		Box3i first = box(helper, 0, ADD_BOX_Y + 20_000);
		Box3i far = box(helper, 1200, ADD_BOX_Y + 20_000);
		run(owner, "zone create " + id + " " + corners(first));
		run(owner, "view " + centre(first));
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(owner).isPresent(), "granted first");
					run(owner, "zone addbox " + id + " " + corners(far));
					var grants = RecordingSink.INSTANCE.sentTo(owner, ViewGrantedPayload.class);
					helper.assertValueEqual(grants.stream().map(ViewGrantedPayload::mode).toList(),
							List.of(ViewMode.WHOLE_ZONE, ViewMode.STREAMING), "modes");
					helper.assertValueEqual(grants.getLast().radius(), TestServerSetup.VIEW_DISTANCE, "radius");
					var view = owner.getChunkTrackingView();
					helper.assertTrue(view.contains(Math.floorDiv(first.minX() + 4, 16), Math.floorDiv(first.minZ() + 4, 16), true), "camera's chunk kept");
					helper.assertFalse(view.contains(Math.floorDiv(far.minX() + 4, 16), Math.floorDiv(far.minZ() + 4, 16), true), "far box not in view");
				})
				.thenSucceed();
	}

	/** A viewer by command sends one update only, so the reload itself must reach them. Alone in its batch: it changes the config. */
	@GameTest(environment = "ghostcam-test:reload_viewers")
	public void reloadReachesViewersWhoStandStill(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Path file = FabricLoader.getInstance().getConfigDir().resolve("ghostcam-server.json");
		String original = read(file);
		TestPlayers.atEnd(helper, () -> {
			write(file, original);
			sessions.reloadConfig();
		});
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		Zone zone = GhostTestKit.zone(helper, Box3i.of(o.getX(), o.getY() + ADD_BOX_Y, o.getZ(), o.getX() + 63, o.getY() + ADD_BOX_Y + 7, o.getZ() + 63),
				new Access.Everyone());
		ServerPlayer kept = farPlayer(helper);
		ServerPlayer excluded = farPlayer(helper);
		run(kept, "view " + centre(zone.boxes().getFirst()));
		run(excluded, "view " + centre(zone.boxes().getFirst()));
		String onlyKept = "\"useGhost\": [\"" + kept.getUUID() + "\"]";
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(kept).isPresent() && sessions.viewOf(excluded).isPresent(), "both granted first");
					Vec3 camera = sessions.cameraOf(kept).orElseThrow();
					write(file, "{" + onlyKept + "}");
					run(asAdmin(kept), "reload");
					helper.assertTrue(sessions.viewOf(excluded).isEmpty(), "excluded viewer's view ended");
					helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(excluded, ViewRevokedPayload.class),
							List.of(new ViewRevokedPayload(zone.id(), "not permitted")), "reason");
					helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(kept, ViewGrantedPayload.class).size(), 1, "grants while nothing changed");
					write(file, "{" + onlyKept + ", \"wholeZoneMaxChunks\": 1}");
					run(asAdmin(kept), "reload");
					helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(kept, ViewGrantedPayload.class).stream()
							.map(ViewGrantedPayload::mode).toList(), List.of(ViewMode.WHOLE_ZONE, ViewMode.STREAMING), "modes");
					helper.assertValueEqual(sessions.cameraOf(kept).orElseThrow(), camera, "camera kept");
					helper.assertTrue(RecordingSink.INSTANCE.sentTo(kept, ViewRevokedPayload.class).isEmpty(), "never revoked");
				})
				.thenSucceed();
	}

	/** Runs alone in its own batch: it changes the server's config. */
	@GameTest(environment = "ghostcam-test:reload")
	public void reloadNeedsAdmin(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Path file = FabricLoader.getInstance().getConfigDir().resolve("ghostcam-server.json");
		String original = read(file);
		TestPlayers.atEnd(helper, () -> {
			write(file, original);
			sessions.reloadConfig();
		});
		ServerPlayer player = farPlayer(helper);
		ServerConfig before = sessions.config();
		run(player, "reload");
		helper.assertTrue(sessions.config() == before, "config untouched by a non-op");
		write(file, "{\"enabled\": true, \"maxGhostViewers\": 7}");
		replies(player);
		run(asAdmin(player), "reload");
		helper.assertValueEqual(sessions.config().maxGhostViewers(), 7, "limit after an admin's reload");
		helper.assertValueEqual(replies(player), List.of("Ghost Camera config reloaded"), "reply");
		write(file, "{\"enabled\": tru");
		run(asAdmin(player), "reload");
		helper.assertFalse(sessions.config().enabled(), "a broken file turns ghost viewing off");
		helper.assertValueEqual(replies(player),
				List.of("Ghost viewing is now OFF: the config turns it off, or has a mistake (see the server log)"), "reply when off");
		run(player, "zone create " + freshId(helper) + " " + corners(box(helper, 0, 0)));
		helper.assertValueEqual(replies(player), List.of("Can't create zone: disabled"), "no zones while off");
		helper.succeed();
	}

	/** Runs alone in its own batch: it uses the real sink, which every other test replaces. */
	@GameTest(environment = "ghostcam-test:real_sink")
	public void vanillaClientGetsNoCustomPayload(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		sessions.setSinkForTest(PayloadSink.fabric());
		TestPlayers.atEnd(helper, () -> sessions.setSinkForTest(RecordingSink.INSTANCE));
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = farPlayer(helper);
		PacketCapture capture = PacketCapture.of(player);
		capture.drain();
		run(player, "view " + centre(zone.boxes().getFirst()));
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(player).isPresent(), "granted");
					run(player, "view off");
					helper.assertValueEqual(capture.ofType(ClientboundCustomPayloadPacket.class), List.of(), "custom payloads sent");
				})
				.thenSucceed();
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
