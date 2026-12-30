package ghostcam.test;

import static ghostcam.test.GhostTestKit.centerX;
import static ghostcam.test.GhostTestKit.centerY;
import static ghostcam.test.GhostTestKit.centerZ;
import static ghostcam.test.GhostTestKit.submit;

import ghostcam.core.geom.Box3i;
import ghostcam.core.view.ViewMode;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.Zone;
import ghostcam.net.ViewGrantedPayload;
import ghostcam.net.ViewRevokedPayload;
import ghostcam.server.GhostChunkView;
import ghostcam.server.GhostSessions;
import ghostcam.mixin.ChunkMapAccess;
import ghostcam.test.GhostTestKit.RecordingSink;
import ghostcam.test.mixin.ChunkSenderAccess;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * Ghost sessions swap which chunks the server streams to a viewer. Each test: a zone over its own
 * structure, the body 300 blocks away along x, a camera update submitted, then checks after the
 * server's own GhostSessions tick (END_SERVER_TICK) has run.
 */
public class ChunkViewGameTests {
	private static final double BODY_OFFSET = 300;

	private static ServerPlayer viewerFor(GameTestHelper helper, Zone zone) {
		return TestPlayers.survivalAt(helper, new Vec3(centerX(zone) + BODY_OFFSET, centerY(zone), centerZ(zone)));
	}

	private static void enter(GhostSessions sessions, ServerPlayer player, Zone zone) {
		submit(sessions, player, centerX(zone), centerY(zone), centerZ(zone), true);
	}

	private static int serverViewDistance(GameTestHelper helper) {
		return helper.getLevel().getServer().getPlayerList().getViewDistance();
	}

	private static ChunkPos chunkAt(double x, double z) {
		return new ChunkPos(Math.floorDiv((int) Math.floor(x), 16), Math.floorDiv((int) Math.floor(z), 16));
	}

	private static int indexOf(List<Packet<?>> packets, Class<?> type) {
		for (int i = 0; i < packets.size(); i++) {
			if (type.isInstance(packets.get(i))) {
				return i;
			}
		}
		return -1;
	}

	@GameTest
	public void zoneChunksTrackedWhenGranted(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		capture.drain();
		enter(sessions, player, zone);
		helper.runAfterDelay(1, () -> {
			ChunkTrackingView view = player.getChunkTrackingView();
			helper.assertTrue(view instanceof GhostChunkView, "view is the ghost view, was " + view);
			ChunkPos camera = chunkAt(centerX(zone), centerZ(zone));
			Box3i box = zone.boxes().getFirst();
			ChunkPos ring = new ChunkPos(Math.floorDiv(box.maxX(), 16) + 1, camera.z());
			ChunkPos pastRing = new ChunkPos(Math.floorDiv(box.maxX(), 16) + 2, camera.z());
			ChunkPos body = player.chunkPosition();
			helper.assertTrue(view.contains(camera), "view has the camera's chunk");
			helper.assertTrue(view.contains(ring), "view has the ring chunk just past the zone edge");
			helper.assertFalse(view.contains(pastRing), "view lacks the chunk two past the zone edge");
			helper.assertFalse(view.contains(body), "view lacks the body's chunk");
			var granted = RecordingSink.INSTANCE.sentWith(player, ViewGrantedPayload.class);
			helper.assertValueEqual(granted.size(), 1, "ViewGranted payloads");
			helper.assertValueEqual(((ViewGrantedPayload) granted.getFirst().payload()).zoneId(), zone.id(), "granted zone id");
			helper.assertTrue(granted.getFirst().viewWhenSent() instanceof GhostChunkView, "ViewGranted sent after the view was applied");
			var packets = capture.drain();
			int radiusAt = indexOf(packets, ClientboundSetChunkCacheRadiusPacket.class);
			int centreAt = indexOf(packets, ClientboundSetChunkCacheCenterPacket.class);
			helper.assertTrue(centreAt >= 0 && radiusAt > centreAt, "centre then radius, got centre@" + centreAt + " radius@" + radiusAt);
			helper.succeed();
		});
	}

	@GameTest
	public void radiusPacketNeverBelowServerViewDistance(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		var o = helper.absolutePos(BlockPos.ZERO);
		Zone zone = GhostTestKit.zone(helper, Box3i.of(o.getX(), o.getY(), o.getZ(), o.getX(), o.getY() + 1, o.getZ()),
				new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		capture.drain();
		enter(sessions, player, zone);
		helper.assertValueEqual(serverViewDistance(helper), TestServerSetup.VIEW_DISTANCE, "server view distance");
		helper.runAfterDelay(1, () -> {
			List<ClientboundSetChunkCacheRadiusPacket> radius = capture.ofType(ClientboundSetChunkCacheRadiusPacket.class);
			helper.assertValueEqual(radius.size(), 1, "radius packets");
			helper.assertValueEqual(radius.getFirst().getRadius(), serverViewDistance(helper), "radius sent for a 1-chunk zone");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void unloadedZoneChunkIsNeverLoaded(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		int y = helper.absolutePos(BlockPos.ZERO).getY();
		Zone zone = GhostTestKit.zone(helper, Box3i.of(20000, y, 20000, 20015, y + 15, 20015), new Access.Everyone());
		ServerPlayer player = TestPlayers.survivalAt(helper,
				Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))).add(BODY_OFFSET, 0, 0));
		ChunkPos zoneChunk = chunkAt(centerX(zone), centerZ(zone));
		enter(sessions, player, zone);
		// Checked the tick after the grant (a load without a ticket is gone again a few ticks later) and after 40.
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(player.getChunkTrackingView().contains(zoneChunk), "view has the far zone chunk");
			helper.assertFalse(helper.getLevel().hasChunk(zoneChunk.x(), zoneChunk.z()), "far zone chunk not loaded at grant");
		});
		helper.runAfterDelay(40, () -> {
			helper.assertTrue(player.getChunkTrackingView().contains(zoneChunk), "view still has the far zone chunk");
			helper.assertFalse(helper.getLevel().hasChunk(zoneChunk.x(), zoneChunk.z()), "far zone chunk not loaded after 40 ticks");
			helper.succeed();
		});
	}

	@GameTest
	public void bodyMovingKeepsGhostView(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		enter(sessions, player, zone);
		helper.runAfterDelay(1, () -> {
			ChunkTrackingView granted = player.getChunkTrackingView();
			helper.assertTrue(granted instanceof GhostChunkView, "granted first, was " + granted);
			player.teleportTo(helper.getLevel(), player.getX() + 64, player.getY(), player.getZ(), Set.of(), 0f, 0f, true);
			helper.runAfterDelay(1, () -> {
				helper.assertValueEqual(player.getChunkTrackingView(), granted, "view after the body moved");
				helper.succeed();
			});
		});
	}

	@GameTest
	public void exitRestoresBodyView(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		enter(sessions, player, zone);
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(player.getChunkTrackingView() instanceof GhostChunkView, "granted first");
			capture.drain();
			submit(sessions, player, centerX(zone), centerY(zone), centerZ(zone), false);
			// Evaluate now and check at once: by the next test tick vanilla's ChunkMap.tick would restore the view anyway.
			sessions.tick(helper.getLevel().getServer());
			ChunkPos body = player.chunkPosition();
			var packets = capture.drain();
			helper.assertTrue(player.getChunkTrackingView() instanceof ChunkTrackingView.Positioned p && p.center().equals(body),
					"view is the body view, was " + player.getChunkTrackingView());
			var radius = packets.stream().filter(ClientboundSetChunkCacheRadiusPacket.class::isInstance)
					.map(ClientboundSetChunkCacheRadiusPacket.class::cast).toList();
			helper.assertValueEqual(radius.size(), 1, "radius packets on exit");
			helper.assertValueEqual(radius.getFirst().getRadius(), serverViewDistance(helper), "radius on exit");
			var centre = packets.stream().filter(ClientboundSetChunkCacheCenterPacket.class::isInstance)
					.map(ClientboundSetChunkCacheCenterPacket.class::cast).toList();
			helper.assertValueEqual(centre.size(), 1, "centre packets on exit");
			helper.assertValueEqual(new ChunkPos(centre.getFirst().getX(), centre.getFirst().getZ()), body, "centre on exit");
			helper.assertTrue(indexOf(packets, ClientboundSetChunkCacheCenterPacket.class) < indexOf(packets, ClientboundSetChunkCacheRadiusPacket.class),
					"centre before radius on exit");
			var revoked = RecordingSink.INSTANCE.sentWith(player, ViewRevokedPayload.class);
			helper.assertValueEqual(revoked.stream().map(GhostTestKit.RecordingSink.Sent::payload).toList(),
					List.of(new ViewRevokedPayload(zone.id(), "client exit")), "revoked payloads");
			helper.assertTrue(revoked.getFirst().viewWhenSent() instanceof ChunkTrackingView.Positioned,
					"ViewRevoked sent after the body view was restored");
			helper.assertTrue(sessions.viewOf(player).isEmpty(), "session ended");
			helper.succeed();
		});
	}

	@GameTest
	public void cameraLeavingZoneEndsSession(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		enter(sessions, player, zone);
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(sessions.viewOf(player).isPresent(), "granted first");
			// Straight up, so the camera cannot land in a neighbouring test's zone.
			double above = zone.boxes().getFirst().maxY() + 1 + 3;
			submit(sessions, player, centerX(zone), above, centerZ(zone), true);
			helper.runAfterDelay(1, () -> {
				helper.assertTrue(sessions.viewOf(player).isEmpty(), "session ended");
				helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewRevokedPayload.class),
						List.of(new ViewRevokedPayload(zone.id(), "outside zone")), "revoked payloads");
				helper.succeed();
			});
		});
	}

	@GameTest
	public void nonViewerIsDenied(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Listed(Set.of()));
		ServerPlayer player = viewerFor(helper, zone);
		enter(sessions, player, zone);
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(sessions.viewOf(player).isEmpty(), "no session");
			helper.assertTrue(player.getChunkTrackingView() instanceof ChunkTrackingView.Positioned, "body view kept");
			helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewRevokedPayload.class),
					List.of(new ViewRevokedPayload("", "not permitted")), "deny reason sent");
			helper.succeed();
		});
	}

	/** Runs alone in its own batch: the viewer limit is server-wide. */
	@GameTest(environment = "ghostcam-test:viewer_limit")
	public void fourthViewerIsDenied(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper, 3);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		List<ServerPlayer> p = List.of(viewerFor(helper, zone), viewerFor(helper, zone), viewerFor(helper, zone),
				viewerFor(helper, zone));
		for (int i = 0; i < 3; i++) {
			enter(sessions, p.get(i), zone);
		}
		helper.runAfterDelay(1, () -> {
			helper.assertValueEqual(sessions.activeCount(), 3, "sessions after three viewers");
			enter(sessions, p.get(3), zone);
			helper.runAfterDelay(1, () -> {
				helper.assertTrue(sessions.viewOf(p.get(3)).isEmpty(), "fourth viewer denied");
				helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(p.get(3), ViewRevokedPayload.class),
						List.of(new ViewRevokedPayload("", "viewer limit")), "fourth viewer's deny reason");
				submit(sessions, p.get(1), centerX(zone), centerY(zone), centerZ(zone), false);
				helper.runAfterDelay(1, () -> {
					helper.assertValueEqual(sessions.activeCount(), 2, "sessions after the second left");
					enter(sessions, p.get(3), zone);
					helper.runAfterDelay(1, () -> {
						helper.assertTrue(sessions.viewOf(p.get(3)).isPresent(), "fourth viewer let in");
						helper.assertTrue(sessions.viewOf(p.get(0)).isPresent() && sessions.viewOf(p.get(2)).isPresent(),
								"first and third kept their sessions");
						helper.succeed();
					});
				});
			});
		});
	}

	@GameTest
	public void nanCameraIsDeniedWithoutError(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		submit(sessions, player, Double.NaN, centerY(zone), centerZ(zone), true);
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(sessions.viewOf(player).isEmpty(), "no session");
			helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewRevokedPayload.class),
					List.of(new ViewRevokedPayload("", "invalid position")), "deny reason sent");
			helper.succeed();
		});
	}

	@GameTest
	public void manyUpdatesInOneTickApplyOnlyTheLast(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		double above = zone.boxes().getFirst().maxY() + 1 + 10;
		for (int i = 0; i < 99; i++) {
			submit(sessions, player, centerX(zone), above + i, centerZ(zone), true);
		}
		enter(sessions, player, zone);
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(sessions.viewOf(player).isPresent(), "session granted");
			helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewGrantedPayload.class).size(), 1, "ViewGranted payloads");
			helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewRevokedPayload.class).size(), 0,
					"deny payloads (the 99 outside updates were never evaluated)");
			helper.succeed();
		});
	}

	/**
	 * A line zone 1101 blocks long and one block wide, dy blocks above the test: its covering square
	 * (70x70 chunks) is over wholeZoneMaxChunks, so it streams. No other test's zone is that high.
	 */
	private static Zone lineZone(GameTestHelper helper, int dy) {
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		return GhostTestKit.zone(helper, Box3i.of(o.getX(), o.getY() + dy, o.getZ(), o.getX() + 1100, o.getY() + dy + 1, o.getZ()),
				new Access.Everyone());
	}

	private static Set<ChunkPos> tracked(ChunkTrackingView view) {
		Set<ChunkPos> out = new HashSet<>();
		view.forEach(out::add);
		return out;
	}

	private static List<Integer> radii(PacketCapture capture) {
		return capture.ofType(ClientboundSetChunkCacheRadiusPacket.class).stream().map(ClientboundSetChunkCacheRadiusPacket::getRadius).toList();
	}

	@GameTest
	public void streamingRecentreForgetsOnlyLeavingChunks(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Box3i line = lineZone(helper, 150).boxes().getFirst();
		// 1000 blocks along the line: far from every body, so its chunks stay unloaded and every forget is a packet.
		double camX = line.minX() + 1000.5, camY = line.minY() + 0.5, camZ = line.minZ() + 0.5;
		ServerPlayer player = TestPlayers.survivalAt(helper, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
		PacketCapture capture = PacketCapture.of(player);
		submit(sessions, player, camX, camY, camZ, true);
		helper.runAfterDelay(1, () -> {
			ChunkTrackingView before = player.getChunkTrackingView();
			helper.assertTrue(before instanceof GhostChunkView, "streaming view granted, was " + before);
			helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewGrantedPayload.class).getFirst().mode(), ViewMode.STREAMING,
					"granted mode");
			capture.drain();
			submit(sessions, player, camX + 16, camY, camZ, true);
			helper.runAfterDelay(1, () -> {
				ChunkTrackingView after = player.getChunkTrackingView();
				var packets = capture.drain();
				helper.assertFalse(after.equals(before), "view followed the camera into the next chunk");
				Set<ChunkPos> forgotten = new HashSet<>();
				packets.stream().filter(ClientboundForgetLevelChunkPacket.class::isInstance)
						.forEach(pk -> forgotten.add(((ClientboundForgetLevelChunkPacket) pk).pos()));
				Set<ChunkPos> shared = tracked(before);
				shared.retainAll(tracked(after));
				Set<ChunkPos> wronglyForgotten = new HashSet<>(forgotten);
				wronglyForgotten.retainAll(shared);
				helper.assertTrue(wronglyForgotten.isEmpty(), "chunks in both views were forgotten: " + wronglyForgotten.size());
				helper.assertFalse(forgotten.isEmpty(), "the chunks the view left were forgotten");
				var centre = packets.stream().filter(ClientboundSetChunkCacheCenterPacket.class::isInstance)
						.map(ClientboundSetChunkCacheCenterPacket.class::cast).toList();
				helper.assertValueEqual(centre.size(), 1, "centre packets");
				helper.assertValueEqual(new ChunkPos(centre.getFirst().getX(), centre.getFirst().getZ()), chunkAt(camX + 16, camZ), "new centre");
				helper.succeed();
			});
		});
	}

	/**
	 * What the client keeps of the chunks it was sent (ClientChunkCache): a square around the centre, and
	 * a new radius throws away every chunk outside the square around the centre it has at that moment.
	 */
	private static final class ClientChunks {
		private final Set<ChunkPos> kept;
		private int range;
		private ChunkPos centre;

		ClientChunks(Set<ChunkPos> sent, int radius, ChunkPos centre) {
			this.kept = new HashSet<>(sent);
			this.range = range(radius);
			this.centre = centre;
		}

		private static int range(int radius) {
			return Math.max(2, radius) + 3;
		}

		void receive(Packet<?> packet) {
			switch (packet) {
				case ClientboundSetChunkCacheCenterPacket p -> centre = new ChunkPos(p.getX(), p.getZ());
				case ClientboundSetChunkCacheRadiusPacket p -> {
					if (range != range(p.getRadius())) {
						range = range(p.getRadius());
						kept.removeIf(c -> c.getChessboardDistance(centre) > range);
					}
				}
				case ClientboundForgetLevelChunkPacket p -> kept.remove(p.pos());
				default -> {
				}
			}
		}
	}

	/** A zone 40x40 chunks wide (radius 20, twice the view distance), dy blocks above the test: it covers other tests too. */
	private static Zone wideZone(GameTestHelper helper, int dy) {
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		return GhostTestKit.zone(helper, Box3i.of(o.getX(), o.getY() + dy, o.getZ(), o.getX() + 639, o.getY() + dy + 1, o.getZ() + 639),
				new Access.Everyone());
	}

	/** Enters the wide zone, then leaves its view by leave: the client must still have every chunk both views share. */
	private static void sharedChunksSurvive(GameTestHelper helper, ServerPlayer player, GhostSessions sessions, Zone wide, Runnable leave) {
		PacketCapture capture = PacketCapture.of(player);
		enter(sessions, player, wide);
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					var granted = (ViewGrantedPayload) RecordingSink.INSTANCE.sentWith(player, ViewGrantedPayload.class).getFirst().payload();
					helper.assertValueEqual(granted.mode(), ViewMode.WHOLE_ZONE, "wide zone's mode");
					Set<ChunkPos> before = tracked(player.getChunkTrackingView());
					// As if every chunk had been sent, so the server forgets with packets.
					((ChunkSenderAccess) player.connection.chunkSender).ghostcamtest$pendingChunks().clear();
					capture.drain();
					ClientChunks client = new ClientChunks(before, granted.radius(), new ChunkPos(granted.centerX(), granted.centerZ()));
					leave.run();
					sessions.tick(helper.getLevel().getServer());
					capture.drain().forEach(client::receive);
					Set<ChunkPos> shared = tracked(player.getChunkTrackingView());
					helper.assertFalse(shared.equals(before), "view changed");
					shared.retainAll(before);
					helper.assertFalse(shared.isEmpty(), "views share chunks");
					shared.removeAll(client.kept);
					helper.assertValueEqual(shared.size(), 0, "chunks the server counts as sent but the client threw away");
				})
				.thenSucceed();
	}

	@GameTest
	public void exitFromWideZoneKeepsChunksAroundBody(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone wide = wideZone(helper, 186);
		ServerPlayer player = TestPlayers.survivalAt(helper, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
		sharedChunksSurvive(helper, player, sessions, wide,
				() -> submit(sessions, player, centerX(wide), centerY(wide), centerZ(wide), false));
	}

	@GameTest
	public void switchFromWideZoneKeepsSharedChunks(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone wide = wideZone(helper, 190);
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		Zone corner = GhostTestKit.zone(helper, Box3i.of(o.getX(), o.getY() + 193, o.getZ(), o.getX() + 7, o.getY() + 194, o.getZ() + 7),
				new Access.Everyone());
		ServerPlayer player = viewerFor(helper, corner);
		sharedChunksSurvive(helper, player, sessions, wide, () -> enter(sessions, player, corner));
	}

	/** Runs alone in its own batch: it changes the server-wide view distance (put back when it ends). */
	@GameTest(environment = "ghostcam-test:view_distance")
	public void viewDistanceChangeKeepsGhostViews(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		int x0 = Math.floorDiv(o.getX(), 16) * 16;
		int z0 = Math.floorDiv(o.getZ(), 16) * 16;
		// 8x8 chunks: whole-zone, plan radius 4.
		Zone square = GhostTestKit.zone(helper, Box3i.of(x0, o.getY() + 150, z0, x0 + 127, o.getY() + 151, z0 + 127), new Access.Everyone());
		Box3i line = lineZone(helper, 160).boxes().getFirst();
		double lineX = line.minX() + 1000.5, lineY = line.minY() + 0.5, lineZ = line.minZ() + 0.5;
		Vec3 body = Vec3.atBottomCenterOf(o.offset(1, 1, 1));
		ServerPlayer whole = TestPlayers.survivalAt(helper, body);
		ServerPlayer streaming = TestPlayers.survivalAt(helper, body);
		ServerPlayer plain = TestPlayers.survivalAt(helper, body);
		enter(sessions, whole, square);
		submit(sessions, streaming, lineX, lineY, lineZ, true);
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(sessions.viewOf(whole).isPresent() && sessions.viewOf(streaming).isPresent(), "both granted");
			ChunkPos camera = chunkAt(lineX, lineZ);
			helper.assertTrue(streaming.getChunkTrackingView().contains(camera.x() + 5, camera.z()), "streaming view reaches 5 chunks at distance 10");
			PacketCapture wholeCapture = PacketCapture.of(whole);
			PacketCapture streamingCapture = PacketCapture.of(streaming);
			PacketCapture plainCapture = PacketCapture.of(plain);
			wholeCapture.drain();
			streamingCapture.drain();
			plainCapture.drain();
			var playerList = helper.getLevel().getServer().getPlayerList();
			TestPlayers.atEnd(helper, () -> playerList.setViewDistance(TestServerSetup.VIEW_DISTANCE));
			playerList.setViewDistance(2);
			helper.assertValueEqual(radii(plainCapture), List.of(2), "plain player's radius packets");
			helper.assertValueEqual(radii(wholeCapture), List.of(4), "whole-zone viewer keeps the zone's radius");
			helper.assertValueEqual(radii(streamingCapture), List.of(2), "streaming viewer's radius packets");
			helper.assertTrue(streaming.getChunkTrackingView().contains(camera.x() + 2, camera.z()), "streaming view keeps 2 chunks");
			helper.assertFalse(streaming.getChunkTrackingView().contains(camera.x() + 5, camera.z()), "streaming view shrank to distance 2");
			helper.succeed();
		});
	}

	@GameTest
	public void unloadedPendingChunkIsDroppedForGhostViewer(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer ghost = viewerFor(helper, zone);
		ServerPlayer plain = viewerFor(helper, zone);
		enter(sessions, ghost, zone);
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(sessions.viewOf(ghost).isPresent(), "granted first");
			long never = ChunkPos.pack(9000, 9000);
			for (ServerPlayer p : List.of(ghost, plain)) {
				((ChunkSenderAccess) p.connection.chunkSender).ghostcamtest$pendingChunks().add(never);
				p.connection.chunkSender.sendNextChunks(p);
			}
			helper.assertFalse(ghost.connection.chunkSender.isPending(never), "unloaded chunk dropped from a ghost viewer's queue");
			helper.assertTrue(plain.connection.chunkSender.isPending(never), "a plain player's queue is left to vanilla");
			helper.succeed();
		});
	}

	/** Loaded but waiting for light: nothing would queue the chunk again, so it must stay queued. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void chunkWaitingForLightStaysPendingForGhostViewer(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer ghost = viewerFor(helper, zone);
		// Far from every other test: until the light is done, nobody is sent this chunk.
		BlockPos lonely = helper.absolutePos(new BlockPos(1, 1, 3000));
		ChunkPos chunk = ChunkPos.containing(lonely);
		GhostTestKit.forceChunk(helper, chunk);
		CompletableFuture<Void> light = new CompletableFuture<>();
		TestPlayers.atEnd(helper, () -> light.complete(null));
		enter(sessions, ghost, zone);
		var chunkMap = helper.getLevel().getChunkSource().chunkMap;
		var sender = ghost.connection.chunkSender;
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(chunkMap.getChunkToSend(chunk.pack()) != null, "far chunk ready"))
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(ghost).isPresent(), "granted first");
					((ChunkMapAccess) chunkMap).ghostcam$getVisibleChunkIfPresent(chunk.pack()).addSendDependency(light);
					((ChunkSenderAccess) sender).ghostcamtest$pendingChunks().add(chunk.pack());
					sender.onChunkBatchReceivedByClient(64f);
					sender.sendNextChunks(ghost);
					helper.assertTrue(sender.isPending(chunk.pack()), "chunk waiting for light stays in the queue");
					light.complete(null);
					sender.onChunkBatchReceivedByClient(64f);
					sender.sendNextChunks(ghost);
					helper.assertFalse(sender.isPending(chunk.pack()), "chunk sent once its light is done");
				})
				.thenSucceed();
	}

	@GameTest
	public void repeatedDenialIsSentOnce(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Listed(Set.of()));
		ServerPlayer player = viewerFor(helper, zone);
		enter(sessions, player, zone);
		helper.runAfterDelay(1, () -> {
			enter(sessions, player, zone);
			helper.runAfterDelay(1, () -> {
				helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewRevokedPayload.class),
						List.of(new ViewRevokedPayload("", "not permitted")), "same reason twice is sent once");
				submit(sessions, player, Double.NaN, centerY(zone), centerZ(zone), true);
				helper.runAfterDelay(1, () -> {
					helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewRevokedPayload.class),
							List.of(new ViewRevokedPayload("", "not permitted"), new ViewRevokedPayload("", "invalid position")),
							"a new reason is sent");
					helper.succeed();
				});
			});
		});
	}

	/** An exit in between makes it a new question, also when both arrive in the same tick. */
	@GameTest
	public void denialAfterAnExitIsSentAgain(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Listed(Set.of()));
		ServerPlayer player = viewerFor(helper, zone);
		enter(sessions, player, zone);
		helper.runAfterDelay(1, () -> {
			submit(sessions, player, 0, 0, 0, false);
			enter(sessions, player, zone);
			helper.runAfterDelay(1, () -> {
				helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewRevokedPayload.class),
						List.of(new ViewRevokedPayload("", "not permitted"), new ViewRevokedPayload("", "not permitted")), "denials sent");
				helper.succeed();
			});
		});
	}

	/** The client did not ask for a view opened by command, so it learns of it when its camera comes in. */
	@GameTest
	public void cameraEnteringACommandsViewIsTold(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		helper.startSequence()
				.thenExecute(() -> player.level().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(),
						"ghostcam view %.3f %.3f %.3f".formatted(centerX(zone), centerY(zone), centerZ(zone))))
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertValueEqual(grants(player), 1, "grants after the command");
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertValueEqual(grants(player), 2, "grants after the camera's first update");
					var sent = RecordingSink.INSTANCE.sentTo(player, ViewGrantedPayload.class);
					helper.assertValueEqual(sent.getLast(), sent.getFirst(), "the same view");
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> helper.assertValueEqual(grants(player), 2, "grants after its next update"))
				.thenSucceed();
	}

	/** The client asked twice, but the server only saw the camera back where it was. */
	@GameTest
	public void jumpAwayAndBackInOneTickIsTold(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		enter(sessions, player, zone);
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertValueEqual(grants(player), 1, "grants at first");
					submit(sessions, player, centerX(zone), zone.boxes().getFirst().maxY() + 11, centerZ(zone), true);
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertValueEqual(grants(player), 2, "grants after the jump");
					enter(sessions, player, zone);
				})
				.thenIdle(1)
				.thenExecute(() -> helper.assertValueEqual(grants(player), 2, "grants after its next update"))
				.thenSucceed();
	}

	private static int grants(ServerPlayer player) {
		return RecordingSink.INSTANCE.sentTo(player, ViewGrantedPayload.class).size();
	}

	@GameTest
	public void exitAndAskInOneTickIsGrantedAgain(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		enter(sessions, player, zone);
		helper.runAfterDelay(1, () -> {
			submit(sessions, player, 0, 0, 0, false);
			enter(sessions, player, zone);
			helper.runAfterDelay(1, () -> {
				helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewGrantedPayload.class).size(), 2, "grants sent");
				helper.assertTrue(sessions.viewOf(player).isPresent(), "viewing");
				helper.succeed();
			});
		});
	}

	/** Else a long shot ends in "You have been idle for too long". */
	@GameTest
	public void cameraUpdateCountsAsActivity(GameTestHelper helper) throws InterruptedException {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		long before = player.getLastActionTime();
		Thread.sleep(5);
		enter(sessions, player, zone);
		helper.assertTrue(player.getLastActionTime() > before, "last action is now");
		helper.succeed();
	}
}
