package ghostcam.test;

import ghostcam.net.TargetAdvancementPayload;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import static ghostcam.test.GhostTestKit.centerX;
import static ghostcam.test.GhostTestKit.centerY;
import static ghostcam.test.GhostTestKit.centerZ;
import static ghostcam.test.GhostTestKit.submit;

import ghostcam.core.geom.Box3i;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.run.RunClock;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.AudioMode;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.net.TargetInfoPayload;
import ghostcam.net.TargetRunPayload;
import ghostcam.net.TargetViewPayload;
import ghostcam.net.TargetWinPayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneStore;
import ghostcam.test.mixin.ChunkSenderAccess;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * Entities are sent to a ghost viewer by where the camera is, not the body. Each test: a zone, the
 * body 300 blocks away along x (past the 160-block entity range at view distance 10), armor stands
 * near the camera in force-loaded chunks. Mock players are never ticked, so each test sends their
 * pending chunks itself (an entity is only sent once its chunk has been) and then re-submits the
 * camera, as a client does every tick.
 *
 * <p>Steps run as a sequence, one server tick apart where the GhostSessions tick (END_SERVER_TICK)
 * must run in between. Not runAfterDelay: with several of those a later failure overwrites the first.
 */
public class EntityGameTests {
	private static final double BODY_OFFSET = 300;

	private static void enter(GhostSessions sessions, ServerPlayer player, Zone zone) {
		submit(sessions, player, centerX(zone), centerY(zone), centerZ(zone), true);
	}

	private static Vec3 cameraOf(Zone zone) {
		return new Vec3(centerX(zone), centerY(zone), centerZ(zone));
	}

	private static ChunkPos chunkAt(Vec3 pos) {
		return new ChunkPos(Math.floorDiv((int) Math.floor(pos.x), 16), Math.floorDiv((int) Math.floor(pos.z), 16));
	}

	/** A still armor stand in a chunk kept loaded for the test; both undone when it ends. */
	private static ArmorStand standAt(GameTestHelper helper, Vec3 pos) {
		ServerLevel level = helper.getLevel();
		GhostTestKit.forceChunk(helper, chunkAt(pos));
		ArmorStand stand = new ArmorStand(level, pos.x, pos.y, pos.z);
		stand.setNoGravity(true);
		level.addFreshEntity(stand);
		TestPlayers.atEnd(helper, stand::discard);
		return stand;
	}

	/** Four blocks above the camera: same chunk, so it is in the zone's chunks whatever the zone's size. */
	private static ArmorStand standNearCamera(GameTestHelper helper, Zone zone) {
		return standAt(helper, cameraOf(zone).add(0, 4, 0));
	}

	/** Waits until every stand's chunk ticks entities, so the stands are tracked. */
	private static GameTestSequence loaded(GameTestHelper helper, Entity... stands) {
		return helper.startSequence().thenWaitUntil(() -> {
			for (Entity stand : stands) {
				helper.assertTrue(helper.getLevel().isPositionEntityTicking(stand.blockPosition()), "stand's chunk loaded");
			}
		});
	}

	/**
	 * Sends every pending chunk that is ready, acknowledging each batch as a client would. A chunk still
	 * loading stays pending (vanilla sends it once ready), so only ready ones are required to have gone.
	 */
	private static void sendAllChunks(GameTestHelper helper, ServerPlayer player) {
		var sender = player.connection.chunkSender;
		var pending = ((ChunkSenderAccess) sender).ghostcamtest$pendingChunks();
		ChunkMap chunkMap = player.level().getChunkSource().chunkMap;
		for (int i = 0; i < 100 && pending.longStream().anyMatch(p -> chunkMap.getChunkToSend(p) != null); i++) {
			sender.onChunkBatchReceivedByClient(64f);
			sender.sendNextChunks(player);
		}
		long ready = pending.longStream().filter(p -> chunkMap.getChunkToSend(p) != null).count();
		helper.assertValueEqual(ready, 0L, "ready chunks still pending");
	}

	private static boolean added(List<Packet<?>> packets, Entity entity) {
		return packets.stream().anyMatch(p -> p instanceof ClientboundAddEntityPacket add && add.getId() == entity.getId());
	}

	private static boolean removed(List<Packet<?>> packets, Entity entity) {
		return packets.stream()
				.anyMatch(p -> p instanceof ClientboundRemoveEntitiesPacket rm && rm.entityIds().contains(entity.getId()));
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void mobNearCameraIsSentToGhost(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ArmorStand stand = standNearCamera(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, stand)
				.thenExecute(() -> enter(sessions, player, zone))
				.thenIdle(1)
				.thenExecute(() -> {
					sendAllChunks(helper, player);
					capture.drain();
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> helper.assertTrue(added(capture.drain(), stand), "stand near the camera sent to the ghost viewer"))
				.thenSucceed();
	}

	/** The camera is submitted once and nothing moves: only the server's own re-check can find the stand. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void stillCameraGetsEntitiesOfLateChunks(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ArmorStand stand = standNearCamera(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, stand)
				.thenExecute(() -> enter(sessions, player, zone))
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertFalse(added(capture.drain(), stand), "stand not sent before its chunk");
					sendAllChunks(helper, player);
				})
				.thenIdle(21)
				.thenExecute(() -> helper.assertTrue(added(capture.drain(), stand), "stand sent within a second of its chunk"))
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void mobNearCameraNotSentWithoutGhost(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ArmorStand stand = standNearCamera(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, stand)
				.thenExecute(() -> {
					sendAllChunks(helper, player);
					// What a client's position reminder triggers: vanilla's entity check from the body.
					player.level().getChunkSource().move(player);
					helper.assertFalse(added(capture.drain(), stand), "stand 300 blocks from the body not sent without a session");
				})
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void exitRemovesCameraEntities(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ArmorStand stand = standNearCamera(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, stand)
				.thenExecute(() -> enter(sessions, player, zone))
				.thenIdle(1)
				.thenExecute(() -> {
					sendAllChunks(helper, player);
					capture.drain();
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(added(capture.drain(), stand), "stand sent while ghosting");
					submit(sessions, player, centerX(zone), centerY(zone), centerZ(zone), false);
				})
				.thenIdle(1)
				.thenExecute(() -> helper.assertTrue(removed(capture.drain(), stand), "stand removed after exit"))
				.thenSucceed();
	}

	/** Entering the zone takes away what the body could see: the body's chunks are forgotten too. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void grantRemovesBodyEntities(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		Vec3 body = cameraOf(zone).add(BODY_OFFSET, 0, 0);
		ServerPlayer player = TestPlayers.survivalAt(helper, body);
		ArmorStand stand = standAt(helper, body.add(0, 4, 0));
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, stand)
				.thenExecute(() -> {
					sendAllChunks(helper, player);
					player.level().getChunkSource().move(player);
					helper.assertTrue(added(capture.drain(), stand), "stand by the body sent before the grant");
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(player).isPresent(), "granted");
					helper.assertTrue(removed(capture.drain(), stand), "stand by the body removed at the grant");
				})
				.thenSucceed();
	}

	/**
	 * The entity range is the radius the ghost's client was sent (at least the server's 10), not the
	 * client's own setting (a mock player asks for 2: 32 blocks). A 64-block line zone 120 blocks above
	 * the test (no other test's zone is at that height), the stand 48 blocks along it from the camera.
	 */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void entityRangeIsSentRadius(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		int y = o.getY() + 120;
		GhostTestKit.zone(helper, Box3i.of(o.getX(), y, o.getZ(), o.getX() + 63, y + 1, o.getZ()), new Access.Everyone());
		Vec3 camera = new Vec3(o.getX() + 0.5, y + 0.5, o.getZ() + 0.5);
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET, 0, 0));
		helper.assertValueEqual(player.requestedViewDistance(), 2, "mock player's requested view distance");
		ArmorStand stand = standAt(helper, camera.add(48, 0, 0));
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, stand)
				.thenExecute(() -> submit(sessions, player, camera.x, camera.y, camera.z, true))
				.thenIdle(1)
				.thenExecute(() -> {
					sendAllChunks(helper, player);
					capture.drain();
					submit(sessions, player, camera.x, camera.y, camera.z, true);
				})
				.thenIdle(1)
				.thenExecute(() -> helper.assertTrue(added(capture.drain(), stand), "stand 48 blocks from the camera sent"))
				.thenSucceed();
	}

	/**
	 * Moving the camera alone (the body stays put) brings an entity into range. A 200-block line zone
	 * 130 blocks above the test, whole-zone (radius 10, so 160 blocks); the stand 190 blocks along it.
	 */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void cameraMoveBringsEntityIntoRange(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		int y = o.getY() + 130;
		GhostTestKit.zone(helper, Box3i.of(o.getX(), y, o.getZ(), o.getX() + 199, y + 1, o.getZ()), new Access.Everyone());
		Vec3 camera = new Vec3(o.getX() + 0.5, y + 0.5, o.getZ() + 0.5);
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(-BODY_OFFSET, 0, 0));
		ArmorStand stand = standAt(helper, camera.add(190, 0, 0));
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, stand)
				.thenExecute(() -> submit(sessions, player, camera.x, camera.y, camera.z, true))
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(player).isPresent(), "granted");
					sendAllChunks(helper, player);
					capture.drain();
					submit(sessions, player, camera.x, camera.y, camera.z, true);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertFalse(added(capture.drain(), stand), "stand 190 blocks from the camera not sent");
					submit(sessions, player, camera.x + 150, camera.y, camera.z, true);
				})
				.thenIdle(1)
				.thenExecute(() -> helper.assertTrue(added(capture.drain(), stand), "stand 40 blocks from the moved camera sent"))
				.thenSucceed();
	}

	/**
	 * Owner's ruling: a viewer is sent every player in the zone, however far from the camera, to be able to follow
	 * them, and what they ride. As in {@link #cameraMoveBringsEntityIntoRange}, 190 blocks away with a range of 160.
	 */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void everyPlayerInTheZoneIsSent(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		int y = o.getY() + 250;
		GhostTestKit.zone(helper, Box3i.of(o.getX(), y, o.getZ(), o.getX() + 199, y + 1, o.getZ()), new Access.Everyone());
		Vec3 camera = new Vec3(o.getX() + 0.5, y + 0.5, o.getZ() + 0.5);
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(-BODY_OFFSET, 0, 0));
		ServerPlayer walker = TestPlayers.survivalAt(helper, camera.add(170, 0, 0));
		ServerPlayer rider = TestPlayers.survivalAt(helper, camera.add(190, 0, 0));
		ServerPlayer outside = TestPlayers.survivalAt(helper, camera.add(190, 0, 40));
		ArmorStand mount = standAt(helper, camera.add(190, 0, 0));
		ArmorStand mob = standAt(helper, camera.add(180, 0, 0));
		GhostTestKit.forceChunk(helper, chunkAt(walker.position()));
		GhostTestKit.forceChunk(helper, chunkAt(outside.position()));
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, mount, mob, walker, outside)
				.thenExecute(() -> {
					helper.assertTrue(rider.startRiding(mount, true, true), "riding");
					submit(sessions, player, camera.x, camera.y, camera.z, true);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					sendAllChunks(helper, player);
					capture.drain();
					submit(sessions, player, camera.x, camera.y, camera.z, true);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					var packets = capture.drain();
					helper.assertTrue(added(packets, walker), "player 170 blocks from the camera sent");
					helper.assertTrue(added(packets, rider), "riding player sent");
					helper.assertTrue(added(packets, mount), "what they ride sent");
					helper.assertFalse(added(packets, mob), "a mob that far not sent");
					helper.assertFalse(added(packets, outside), "a player outside the zone not sent");
				})
				.thenSucceed();
	}

	/** Owner's ruling: the body's own vehicle stays on the client, or the client would dismount the body. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void ownVehicleKeptWhileGhosting(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		Vec3 body = cameraOf(zone).add(BODY_OFFSET, 0, 0);
		ServerPlayer player = TestPlayers.survivalAt(helper, body);
		ArmorStand vehicle = standAt(helper, body);
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, vehicle)
				.thenExecute(() -> {
					helper.assertTrue(player.startRiding(vehicle, true, false), "body rides the stand");
					sendAllChunks(helper, player);
					player.level().getChunkSource().move(player);
					capture.drain();
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(player).isPresent(), "granted");
					sendAllChunks(helper, player);
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> helper.assertFalse(removed(capture.drain(), vehicle), "vehicle not removed while ghosting"))
				.thenSucceed();
	}

	/** An entity that walks from the zone into the ring is taken away (vanilla's per-tick section check). */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void entityWalkingIntoRingIsRemoved(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		Box3i box = zone.boxes().getFirst();
		ChunkPos ring = new ChunkPos(Math.floorDiv(box.maxX(), 16) + 1, chunkAt(cameraOf(zone)).z());
		GhostTestKit.forceChunk(helper, ring);
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ArmorStand stand = standNearCamera(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, stand)
				.thenWaitUntil(() -> helper.assertTrue(helper.getLevel().isPositionEntityTicking(ring.getMiddleBlockPosition(
						(int) centerY(zone))), "ring chunk loaded"))
				.thenExecute(() -> enter(sessions, player, zone))
				.thenIdle(1)
				.thenExecute(() -> {
					sendAllChunks(helper, player);
					capture.drain();
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(added(capture.drain(), stand), "stand sent while in the zone");
					stand.teleportTo(ring.getMiddleBlockX() + 0.5, stand.getY(), ring.getMiddleBlockZ() + 0.5);
				})
				.thenIdle(1)
				.thenExecute(() -> helper.assertTrue(removed(capture.drain(), stand), "stand removed once in the ring"))
				.thenSucceed();
	}

	/**
	 * A streaming view re-centres with the camera; an entity left behind is taken away. A 1101-block
	 * line zone 140 blocks above the test (too big for whole-zone, so it streams), the camera 600
	 * blocks along it, then 300 blocks further.
	 */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void streamingRecentreRemovesLeftBehindEntities(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		int y = o.getY() + 140;
		GhostTestKit.zone(helper, Box3i.of(o.getX(), y, o.getZ(), o.getX() + 1100, y + 1, o.getZ()), new Access.Everyone());
		Vec3 camera = new Vec3(o.getX() + 600.5, y + 0.5, o.getZ() + 0.5);
		ServerPlayer player = TestPlayers.survivalAt(helper, new Vec3(o.getX() + 0.5, o.getY() + 1, o.getZ() + 0.5));
		ArmorStand stand = standAt(helper, camera.add(8, 0, 0));
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, stand)
				.thenExecute(() -> submit(sessions, player, camera.x, camera.y, camera.z, true))
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(player).isPresent(), "granted");
					sendAllChunks(helper, player);
					capture.drain();
					submit(sessions, player, camera.x, camera.y, camera.z, true);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(added(capture.drain(), stand), "stand sent before the re-centre");
					submit(sessions, player, camera.x + 300, camera.y, camera.z, true);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertFalse(player.getChunkTrackingView().contains(stand.chunkPosition()), "re-centred past the stand");
					helper.assertTrue(removed(capture.drain(), stand), "stand left behind removed");
				})
				.thenSucceed();
	}

	/** Owner's ruling: the ring past the zone edge carries terrain only, never entities. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void ringEntitiesNotSentToGhost(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		Box3i box = zone.boxes().getFirst();
		ChunkPos ring = new ChunkPos(Math.floorDiv(box.maxX(), 16) + 1, chunkAt(cameraOf(zone)).z());
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ArmorStand inZone = standNearCamera(helper, zone);
		ArmorStand inRing = standAt(helper, new Vec3(ring.getMiddleBlockX() + 0.5, centerY(zone), ring.getMiddleBlockZ() + 0.5));
		PacketCapture capture = PacketCapture.of(player);
		loaded(helper, inZone, inRing)
				.thenExecute(() -> enter(sessions, player, zone))
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(player.getChunkTrackingView().contains(ring), "view has the ring chunk");
					sendAllChunks(helper, player);
					capture.drain();
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					List<Packet<?>> packets = capture.drain();
					helper.assertTrue(added(packets, inZone), "stand in the zone sent");
					helper.assertFalse(added(packets, inRing), "stand in the ring chunk not sent");
				})
				.thenSucceed();
	}

	static void follow(GhostSessions sessions, ServerPlayer player, Zone zone, OptionalInt target) {
		Vec3 camera = cameraOf(zone);
		sessions.submit(player, new CameraUpdatePayload(true, camera.x, camera.y, camera.z, 0, 0, player.level().dimension().identifier(), target, AudioMode.CAMERA));
	}

	private static List<TargetViewPayload> views(ServerPlayer player) {
		return GhostTestKit.RecordingSink.INSTANCE.sentTo(player, TargetViewPayload.class);
	}

	/** Each tick, though the camera update came only once, and unrounded. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void exactViewOfTheFollowedIsSentEveryTick(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ServerPlayer runner = TestPlayers.survivalAt(helper, cameraOf(zone));
		int[] seen = new int[1];
		helper.startSequence()
				.thenExecute(() -> {
					follow(sessions, player, zone, OptionalInt.of(runner.getId()));
					runner.setYRot(33.37f);
					runner.setXRot(-12.34f);
				})
				.thenIdle(2)
				.thenExecute(() -> {
					seen[0] = views(player).size();
					helper.assertTrue(seen[0] > 0, "sent at once");
				})
				.thenIdle(5)
				.thenExecute(() -> {
					var all = views(player);
					helper.assertTrue(all.size() - seen[0] >= 5, "goes on, were " + (all.size() - seen[0]));
					var ticks = all.stream().map(TargetViewPayload::tick).distinct().toList();
					helper.assertValueEqual(ticks.getLast() - ticks.getFirst(), ticks.size() - 1L, "server ticks, none left out");
					// Other tests on this server run the mod's tick by hand now and then.
					helper.assertTrue(all.size() < 2 * ticks.size(), "one per tick, were " + all.size() + " in " + ticks.size());
					var last = all.getLast();
					helper.assertValueEqual(last.entityId(), runner.getId(), "whose view");
					helper.assertValueEqual(last.yaw(), 33.37f, "yaw");
					helper.assertValueEqual(last.pitch(), -12.34f, "pitch");
					helper.assertValueEqual(last.eyeHeight(), runner.getEyeHeight(), "eye height");
					helper.assertTrue(new Vec3(last.x(), last.y(), last.z()).equals(runner.position()), "feet");
					follow(sessions, player, zone, OptionalInt.empty());
				})
				.thenIdle(2)
				.thenExecute(() -> seen[0] = views(player).size())
				.thenIdle(3)
				.thenExecute(() -> helper.assertValueEqual(views(player).size(), seen[0], "nothing more once nobody is followed"))
				.thenSucceed();
	}

	static List<TargetInfoPayload> infos(ServerPlayer player) {
		return GhostTestKit.RecordingSink.INSTANCE.sentTo(player, TargetInfoPayload.class);
	}

	/** Minecraft sends the picture of a map only to who holds it. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void mapOfTheFollowedPlayerIsSent(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ServerPlayer runner = TestPlayers.survivalAt(helper, cameraOf(zone));
		PacketCapture capture = PacketCapture.of(player);
		ServerLevel level = helper.getLevel();
		MapId id = level.getFreeMapId();
		// A locked one, which does not change by itself.
		MapItemSavedData map = MapItemSavedData.createFresh(0, 0, (byte) 0, false, false, level.dimension()).locked();
		level.setMapData(id, map);
		ItemStack stack = new ItemStack(Items.FILLED_MAP);
		stack.set(DataComponents.MAP_ID, id);
		runner.setItemInHand(InteractionHand.OFF_HAND, stack);
		helper.startSequence()
				.thenExecute(() -> follow(sessions, player, zone, OptionalInt.of(runner.getId())))
				.thenIdle(12)
				.thenExecute(() -> helper.assertValueEqual(pictures(capture, id), 1L, "sent once"))
				.thenIdle(20)
				.thenExecute(() -> {
					helper.assertValueEqual(pictures(capture, id), 0L, "not again while it is the same");
					map.setColor(5, 6, (byte) 34);
				})
				.thenIdle(12)
				.thenExecute(() -> {
					helper.assertValueEqual(pictures(capture, id), 1L, "sent when it has changed");
					follow(sessions, player, zone, OptionalInt.empty());
					map.setColor(7, 6, (byte) 34);
				})
				.thenIdle(12)
				.thenExecute(() -> helper.assertValueEqual(pictures(capture, id), 0L, "nothing once nobody is followed"))
				.thenSucceed();
	}

	private static long pictures(PacketCapture capture, MapId id) {
		return capture.ofType(ClientboundMapItemDataPacket.class).stream().filter(p -> p.mapId().equals(id) && p.colorPatch().isPresent()).count();
	}

	/** A caption for a big kill and an advancement of the followed player, and of nobody else. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void newsOfTheFollowedPlayerIsSent(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ServerPlayer runner = TestPlayers.survivalAt(helper, cameraOf(zone));
		ServerPlayer other = TestPlayers.survivalAt(helper, cameraOf(zone));
		helper.startSequence()
				.thenExecute(() -> follow(sessions, player, zone, OptionalInt.of(runner.getId())))
				.thenIdle(2)
				.thenExecute(() -> {
					kill(helper, EntityTypes.SPIDER, runner);
					kill(helper, EntityTypes.RAVAGER, other);
					helper.assertValueEqual(wins(player), 0L, "news of a small one, and somebody else's");
					kill(helper, EntityTypes.RAVAGER, runner);
					helper.assertValueEqual(wins(player), 1L, "news of a big one");
					// The spider was the first monster, which is an advancement as well.
					long before = advancements(player);
					var advancement = helper.getLevel().getServer().getAdvancements().get(Identifier.withDefaultNamespace("story/mine_stone"));
					advancement.value().criteria().keySet().forEach(c -> runner.getAdvancements().award(advancement, c));
					helper.assertValueEqual(advancements(player), before + 1, "news of the advancement");
				})
				.thenSucceed();
	}

	private static void kill(GameTestHelper helper, EntityType<? extends LivingEntity> type, ServerPlayer killer) {
		var mob = helper.spawn(type, 1, 1, 1);
		mob.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(killer), 1000);
		mob.discard();
	}

	private static long advancements(ServerPlayer player) {
		return GhostTestKit.RecordingSink.INSTANCE.sentTo(player, TargetAdvancementPayload.class).size();
	}

	private static long wins(ServerPlayer player) {
		return GhostTestKit.RecordingSink.INSTANCE.sentTo(player, TargetWinPayload.class).size();
	}

	private static List<TargetRunPayload> runs(ServerPlayer player) {
		return GhostTestKit.RecordingSink.INSTANCE.sentTo(player, TargetRunPayload.class);
	}

	/** Also when they are out of the zone and so out of sight. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void runThroughAZoneIsTimed(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		var server = helper.getLevel().getServer();
		Vec3 inside = cameraOf(zone);
		Vec3 outside = inside.add(0, 100, 0);
		ServerPlayer player = TestPlayers.survivalAt(helper, inside.add(BODY_OFFSET, 0, 0));
		ServerPlayer runner = TestPlayers.survivalAt(helper, inside);
		runner.setNoGravity(true);
		helper.startSequence()
				.thenExecute(() -> {
					var made = ZoneEdits.apply(ZoneStore.get(server).registry(), ServerConfig.defaults(), new UUID(0, 0), true, new ZoneEdit.TimeRuns(zone.id(), Optional.empty(), true));
					helper.assertTrue(made instanceof ZoneEdits.Result.Ok, "timed, was " + made);
					runner.teleportTo(helper.getLevel(), outside.x, outside.y, outside.z, Set.of(), 0, 0, true);
				})
				.thenIdle(3)
				.thenExecute(() -> {
					runner.teleportTo(helper.getLevel(), inside.x, inside.y, inside.z, Set.of(), 0, 0, true);
					follow(sessions, player, zone, OptionalInt.of(runner.getId()));
				})
				.thenIdle(45)
				.thenExecute(() -> {
					var last = runs(player).getLast();
					helper.assertTrue(last.state() == RunClock.State.RUNNING && last.ticks() >= 20 && last.entityId() == runner.getId(), "it runs, was " + last);
					helper.assertTrue(runs(player).size() <= 4, "about once a second, were " + runs(player));
					runner.teleportTo(helper.getLevel(), outside.x, outside.y, outside.z, Set.of(), 0, 0, true);
				})
				.thenIdle(RunClock.GAP + 5)
				.thenExecute(() -> {
					var last = runs(player).getLast();
					helper.assertTrue(last.state() == RunClock.State.FINISHED && last.ticks() > 40 && last.ticks() < 52, "the result, was " + last);
				})
				.thenIdle(RunClock.SHOWN)
				.thenExecute(() -> helper.assertTrue(runs(player).getLast().state() == RunClock.State.NONE, "over, was " + runs(player).getLast()))
				.thenSucceed();
	}

	/** Only when something changes. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void whatTheFollowedPlayerHasIsSent(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ServerPlayer runner = TestPlayers.survivalAt(helper, cameraOf(zone));
		int[] seen = new int[1];
		helper.startSequence()
				.thenExecute(() -> {
					follow(sessions, player, zone, OptionalInt.of(runner.getId()));
					runner.getInventory().setItem(3, new ItemStack(Items.TORCH, 5));
					runner.getInventory().setSelectedSlot(3);
				})
				.thenIdle(2)
				.thenExecute(() -> {
					var last = infos(player).getLast();
					helper.assertValueEqual(last.entityId(), runner.getId(), "whose things");
					helper.assertValueEqual(last.selected(), 3, "the slot in use");
					helper.assertTrue(ItemStack.matches(last.hotbar().get(3), new ItemStack(Items.TORCH, 5)), "torches, was " + last.hotbar());
					helper.assertTrue(last.container().isEmpty() && last.effects().isEmpty(), "nothing else, was " + last);
					seen[0] = infos(player).size();
				})
				.thenIdle(10)
				.thenExecute(() -> {
					helper.assertValueEqual(infos(player).size(), seen[0], "nothing new, nothing sent");
					runner.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 1));
					var chest = new SimpleContainer(27);
					chest.setItem(4, new ItemStack(Items.DIAMOND, 2));
					runner.openMenu(new SimpleMenuProvider((id, inventory, p) -> ChestMenu.threeRows(id, inventory, chest), Component.literal("Loot")));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					var last = infos(player).getLast();
					helper.assertValueEqual(last.effects().size(), 1, "effects");
					helper.assertTrue(last.effects().getFirst().is(MobEffects.POISON) && last.effects().getFirst().getAmplifier() == 1, "poison II, was " + last.effects());
					var open = last.container().orElseThrow();
					helper.assertValueEqual(open.title().getString(), "Loot", "title");
					helper.assertValueEqual(open.items().size(), 27, "only the chest's slots");
					helper.assertTrue(ItemStack.matches(open.items().get(4), new ItemStack(Items.DIAMOND, 2)), "diamonds, was " + open.items());
					runner.closeContainer();
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(infos(player).getLast().container().isEmpty(), "closed again");
					follow(sessions, player, zone, OptionalInt.empty());
				})
				.thenIdle(2)
				.thenExecute(() -> {
					seen[0] = infos(player).size();
					runner.getInventory().setSelectedSlot(5);
				})
				.thenIdle(3)
				.thenExecute(() -> helper.assertValueEqual(infos(player).size(), seen[0], "nothing more once nobody is followed"))
				.thenSucceed();
	}

	/** Following must not tell more than the picture does. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void noExactViewOfWhatIsNotShown(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = TestPlayers.survivalAt(helper, cameraOf(zone).add(BODY_OFFSET, 0, 0));
		ServerPlayer runner = TestPlayers.survivalAt(helper, cameraOf(zone).add(0, 0, 100));
		int[] seen = new int[1];
		helper.startSequence()
				.thenExecute(() -> follow(sessions, player, zone, OptionalInt.of(runner.getId())))
				.thenIdle(3)
				.thenExecute(() -> {
					helper.assertTrue(sessions.cameraOf(player).isPresent(), "viewing");
					helper.assertValueEqual(views(player).size(), 0, "none from outside the zone");
					Vec3 in = cameraOf(zone);
					runner.setPos(in.x, in.y, in.z);
				})
				.thenIdle(3)
				.thenExecute(() -> {
					helper.assertTrue(!views(player).isEmpty(), "sent once inside");
					runner.setGameMode(GameType.SPECTATOR);
				})
				.thenIdle(1)
				.thenExecute(() -> seen[0] = views(player).size())
				.thenIdle(3)
				.thenExecute(() -> {
					helper.assertValueEqual(views(player).size(), seen[0], "none of a spectator");
					runner.setGameMode(GameType.SURVIVAL);
				})
				.thenIdle(3)
				.thenExecute(() -> {
					helper.assertTrue(views(player).size() > seen[0], "sent again");
					sessions.exit(player, "test");
					seen[0] = views(player).size();
				})
				.thenIdle(3)
				.thenExecute(() -> helper.assertValueEqual(views(player).size(), seen[0], "none after the view"))
				.thenSucceed();
	}
}
