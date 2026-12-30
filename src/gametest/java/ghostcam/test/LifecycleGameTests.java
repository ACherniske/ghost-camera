package ghostcam.test;

import static ghostcam.test.GhostTestKit.centerX;
import static ghostcam.test.GhostTestKit.centerY;
import static ghostcam.test.GhostTestKit.centerZ;
import static ghostcam.test.GhostTestKit.submit;

import ghostcam.core.geom.Box3i;
import ghostcam.core.rules.GhostSessionPolicy.Decision;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.AudioMode;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.net.BodyDamagedPayload;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.net.ViewGrantedPayload;
import ghostcam.net.ViewRevokedPayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneStore;
import ghostcam.test.GhostTestKit.RecordingSink;
import ghostcam.test.mixin.CommonListenerAccess;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * What ends a ghost view besides the viewer: the body dying, respawning, changing dimension or
 * leaving, the zone being removed, and the kill switch. Damage to the body only alerts the viewer.
 * Results are checked at once where the server's next tick would hide a missing handler.
 */
public class LifecycleGameTests {
	private static final double BODY_OFFSET = 300;

	private static ServerPlayer viewerFor(GameTestHelper helper, Zone zone) {
		ServerPlayer player = TestPlayers.survivalAt(helper, new Vec3(centerX(zone) + BODY_OFFSET, centerY(zone), centerZ(zone)));
		// Until its client reports loaded, a player cannot be hurt.
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		return player;
	}

	private static void enter(GhostSessions sessions, ServerPlayer player, Zone zone) {
		submit(sessions, player, centerX(zone), centerY(zone), centerZ(zone), true);
	}

	/** Submits the camera and waits for the grant. */
	private static GameTestSequence ghosting(GameTestHelper helper, GhostSessions sessions, ServerPlayer player, Zone zone) {
		enter(sessions, player, zone);
		return helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> helper.assertTrue(sessions.viewOf(player).isPresent(), "granted first"));
	}

	private static List<ViewRevokedPayload> revoked(ServerPlayer player) {
		return RecordingSink.INSTANCE.sentTo(player, ViewRevokedPayload.class);
	}

	private static List<BodyDamagedPayload> alerts(ServerPlayer player) {
		return RecordingSink.INSTANCE.sentTo(player, BodyDamagedPayload.class);
	}

	/** No session, the view around the body, and exactly this one reason sent. */
	private static void assertEnded(GameTestHelper helper, GhostSessions sessions, ServerPlayer player, Zone zone, String reason) {
		helper.assertTrue(sessions.viewOf(player).isEmpty(), "session ended");
		helper.assertTrue(player.getChunkTrackingView() instanceof ChunkTrackingView.Positioned p
				&& p.center().equals(player.chunkPosition()), "view is the body view, was " + player.getChunkTrackingView());
		helper.assertValueEqual(revoked(player), List.of(new ViewRevokedPayload(zone.id(), reason)), "revoked payloads");
	}

	/** The last radius sent is the server's, and comes after the last centre (the client drops chunks by the centre it has). */
	private static void assertRadiusRestoredAfterCentre(GameTestHelper helper, List<Packet<?>> packets) {
		int centreAt = -1;
		int radiusAt = -1;
		for (int i = 0; i < packets.size(); i++) {
			if (packets.get(i) instanceof ClientboundSetChunkCacheCenterPacket) {
				centreAt = i;
			} else if (packets.get(i) instanceof ClientboundSetChunkCacheRadiusPacket) {
				radiusAt = i;
			}
		}
		helper.assertTrue(centreAt >= 0 && radiusAt > centreAt, "centre then radius, got centre@" + centreAt + " radius@" + radiusAt);
		helper.assertValueEqual(((ClientboundSetChunkCacheRadiusPacket) packets.get(radiusAt)).getRadius(),
				TestServerSetup.VIEW_DISTANCE, "radius restored");
	}

	@GameTest
	public void deathEndsGhostView(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					ServerLevel level = helper.getLevel();
					player.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
					helper.assertTrue(player.isDeadOrDying(), "body died");
					assertEnded(helper, sessions, player, zone, "death");
				})
				.thenSucceed();
	}

	/** The client streams camera updates, so some arrive after the death: they must not bring the view back. */
	@GameTest
	public void cameraUpdateFromDeadBodyIsDenied(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					ServerLevel level = helper.getLevel();
					player.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
					enter(sessions, player, zone);
					sessions.tick(level.getServer());
					assertEnded(helper, sessions, player, zone, "death");
				})
				.thenSucceed();
	}

	/** Respawning without dying first, as when leaving the End by its portal: the player object is replaced. */
	@GameTest
	public void respawnEndsGhostView(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					capture.drain();
					int before = sessions.activeCount();
					ServerPlayer respawned = helper.getLevel().getServer().getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
					TestPlayers.replaced(helper, player, respawned);
					helper.assertValueEqual(sessions.activeCount(), before - 1, "sessions after the respawn");
					assertEnded(helper, sessions, respawned, zone, "respawn");
					assertRadiusRestoredAfterCentre(helper, capture.drain());
				})
				.thenSucceed();
	}

	/**
	 * The first exit from the End: the body leaves the world at once, but the respawn only comes when the
	 * player closes the credits. The view must end by then, and not in silence.
	 */
	@GameTest
	public void endCreditsEndGhostView(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					capture.drain();
					player.showEndCredits();
				})
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(player).isEmpty(), "session ended during the credits");
					helper.assertValueEqual(revoked(player), List.of(new ViewRevokedPayload(zone.id(), "respawn")), "revoked payloads");
					List<Packet<?>> packets = capture.drain();
					helper.assertValueEqual(packets.stream().filter(ClientboundSetChunkCacheRadiusPacket.class::isInstance)
							.map(p -> ((ClientboundSetChunkCacheRadiusPacket) p).getRadius()).toList(),
							List.of(TestServerSetup.VIEW_DISTANCE), "radius restored");
					helper.assertTrue(packets.stream().noneMatch(ClientboundSetChunkCacheCenterPacket.class::isInstance),
							"a body out of the world gets no chunk view");
					ServerPlayer respawned = helper.getLevel().getServer().getPlayerList()
							.respawn(player, true, Entity.RemovalReason.CHANGED_DIMENSION);
					TestPlayers.replaced(helper, player, respawned);
					assertEnded(helper, sessions, respawned, zone, "respawn");
				})
				.thenSucceed();
	}

	/** The zone changes between the body leaving the world and the end of that tick. */
	@GameTest
	public void bodyOutOfTheWorldIsNotGrantedAgain(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					player.showEndCredits();
					sessions.refreshZone(zone);
					helper.assertValueEqual(RecordingSink.INSTANCE.sentTo(player, ViewGrantedPayload.class).size(), 1, "grants");
				})
				.thenSucceed();
	}

	@GameTest(maxTicks = 200)
	public void dimensionChangeEndsGhostView(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
					Vec3 home = player.position();
					capture.drain();
					player.teleportTo(nether, 0.5, 100, 0.5, Set.of(), 0f, 0f, true);
					helper.assertTrue(player.level() == nether, "body is in the nether");
					assertEnded(helper, sessions, player, zone, "dimension change");
					assertRadiusRestoredAfterCentre(helper, capture.drain());
					player.teleportTo(helper.getLevel(), home.x, home.y, home.z, Set.of(), 0f, 0f, true);
					assertEnded(helper, sessions, player, zone, "dimension change");
				})
				.thenSucceed();
	}

	@GameTest
	public void removingZoneEndsItsSessions(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		Zone removed = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		Zone kept = GhostTestKit.zone(helper, Box3i.of(o.getX(), o.getY() + 100, o.getZ(), o.getX() + 7, o.getY() + 101, o.getZ() + 7),
				new Access.Everyone());
		ServerPlayer first = viewerFor(helper, removed);
		ServerPlayer second = viewerFor(helper, removed);
		ServerPlayer other = viewerFor(helper, kept);
		enter(sessions, second, removed);
		enter(sessions, other, kept);
		ghosting(helper, sessions, first, removed)
				.thenExecute(() -> {
					helper.assertTrue(sessions.viewOf(second).isPresent() && sessions.viewOf(other).isPresent(), "all granted first");
					var registry = ZoneStore.get(helper.getLevel().getServer()).registry();
					var result = ZoneEdits.remove(registry, removed.owners().iterator().next(), removed.id());
					helper.assertTrue(result instanceof ZoneEdits.Result.Ok, "zone removed, was " + result);
					sessions.endZone(removed.id(), "zone removed");
					assertEnded(helper, sessions, first, removed, "zone removed");
					assertEnded(helper, sessions, second, removed, "zone removed");
					helper.assertTrue(sessions.viewOf(other).isPresent(), "another zone's viewer keeps their session");
				})
				.thenSucceed();
	}

	/** Runs alone in its own batch: it ends every session on the server. Uses the server's own config file. */
	@GameTest(environment = "ghostcam-test:kill_switch")
	public void killSwitchEndsAllSessions(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Path file = FabricLoader.getInstance().getConfigDir().resolve("ghostcam-server.json");
		String original = read(file);
		TestPlayers.atEnd(helper, () -> {
			write(file, original);
			sessions.reloadConfig();
		});
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		Zone zone2 = GhostTestKit.zone(helper, Box3i.of(o.getX(), o.getY() + 100, o.getZ(), o.getX() + 7, o.getY() + 101, o.getZ() + 7),
				new Access.Everyone());
		ServerPlayer first = viewerFor(helper, zone);
		ServerPlayer second = viewerFor(helper, zone2);
		enter(sessions, second, zone2);
		ghosting(helper, sessions, first, zone)
				.thenExecute(() -> {
					write(file, "{\"enabled\": true}");
					sessions.reloadConfig();
					helper.assertTrue(sessions.viewOf(first).isPresent() && sessions.viewOf(second).isPresent(),
							"a reload with ghost viewing on keeps the sessions");
					write(file, "{\"enabled\": false}");
					sessions.reloadConfig();
					assertEnded(helper, sessions, first, zone, "disabled");
					assertEnded(helper, sessions, second, zone2, "disabled");
					helper.assertValueEqual(sessions.activeCount(), 0, "sessions left");
					enter(sessions, first, zone);
					sessions.tick(helper.getLevel().getServer());
					assertEnded(helper, sessions, first, zone, "disabled");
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

	@GameTest
	public void bodyDamageSendsAlertAndKeepsSession(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		ServerPlayer plain = viewerFor(helper, zone);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					ServerLevel level = helper.getLevel();
					for (ServerPlayer p : List.of(player, plain)) {
						helper.assertTrue(p.hurtServer(level, level.damageSources().generic(), 2f), "body was hurt");
					}
					helper.assertValueEqual(alerts(player), List.of(new BodyDamagedPayload(2f, 18f)), "alerts to the viewer");
					helper.assertTrue(sessions.viewOf(player).isPresent(), "session kept");
					helper.assertValueEqual(revoked(player), List.of(), "revoked payloads");
					helper.assertValueEqual(alerts(plain), List.of(), "alerts to a player who is not ghosting");
				})
				.thenSucceed();
	}

	/** 20 armour takes 60% off a 10-damage cactus hit: 4 is lost, 1 of it from absorption. */
	@GameTest
	public void bodyDamageAlertCarriesHealthActuallyLost(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		player.getAttribute(Attributes.ARMOR).setBaseValue(20);
		player.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(1);
		player.setAbsorptionAmount(1f);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					ServerLevel level = helper.getLevel();
					player.hurtServer(level, level.damageSources().cactus(), 10f);
					helper.assertValueEqual(alerts(player).size(), 1, "alerts");
					BodyDamagedPayload alert = alerts(player).getFirst();
					helper.assertTrue(Math.abs(alert.amount() - 4f) < 0.01f, "health and absorption lost, was " + alert.amount());
					helper.assertTrue(Math.abs(alert.healthAfter() - 17f) < 0.01f, "health after, was " + alert.healthAfter());
				})
				.thenSucceed();
	}

	/** The totem heals the body before the hit is over; the alert must still tell that it took everything. */
	@GameTest
	public void totemPopSendsAlert(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
		player.setHealth(5f);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					ServerLevel level = helper.getLevel();
					player.hurtServer(level, level.damageSources().generic(), 10f);
					helper.assertTrue(player.getOffhandItem().isEmpty() && !player.isDeadOrDying(), "the totem saved the body");
					helper.assertValueEqual(alerts(player), List.of(new BodyDamagedPayload(5f, 1f)), "alerts");
					helper.assertTrue(sessions.viewOf(player).isPresent(), "session kept");
				})
				.thenSucceed();
	}

	/** A hit inside the hurt cooldown is dropped halfway; what was noted for it must not outlive the view. */
	@GameTest
	public void noAlertAfterTheViewEnded(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					ServerLevel level = helper.getLevel();
					helper.assertTrue(player.hurtServer(level, level.damageSources().generic(), 2f), "first hit lands");
					helper.assertFalse(player.hurtServer(level, level.damageSources().generic(), 1f), "second is in the cooldown");
					ServerPlayer respawned = level.getServer().getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
					TestPlayers.replaced(helper, player, respawned);
					respawned.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
					helper.assertTrue(respawned.hurtServer(respawned.level(), level.damageSources().generic(), 8f), "new body was hurt");
					helper.assertValueEqual(alerts(respawned).size(), 1, "alerts: only the one while viewing");
				})
				.thenSucceed();
	}

	/** Resistance V takes off all of it: the body was hit but not damaged. */
	@GameTest
	public void harmlessHitSendsNoAlert(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 1000, 4));
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					ServerLevel level = helper.getLevel();
					helper.assertTrue(player.hurtServer(level, level.damageSources().cactus(), 2f), "body was hit");
					helper.assertValueEqual(player.getHealth(), 20f, "health");
					helper.assertValueEqual(alerts(player), List.of(), "alerts");
				})
				.thenSucceed();
	}

	/** Whoever asked gets an answer, whichever way the player goes before the tick. */
	@GameTest
	public void leavingAnswersTheWaitingUpdate(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer closing = viewerFor(helper, zone);
		ServerPlayer removed = viewerFor(helper, zone);
		List<Decision> toClosing = new ArrayList<>();
		List<Decision> toRemoved = new ArrayList<>();
		var update = new CameraUpdatePayload(true, centerX(zone), centerY(zone), centerZ(zone), 0f, 0f,
				helper.getLevel().dimension().identifier(), OptionalInt.empty(), AudioMode.CAMERA);
		sessions.submit(closing, update, toClosing::add);
		sessions.submit(removed, update, toRemoved::add);
		Connection connection = ((CommonListenerAccess) closing.connection).ghostcamtest$connection();
		connection.disconnect(Component.literal("test"));
		connection.handleDisconnection();
		helper.assertValueEqual(toClosing, List.of(new Decision.Deny("player left")), "answer at the disconnect");
		// Still connected, so there is no disconnect event: only the tick can notice.
		removed.showEndCredits();
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertValueEqual(toRemoved, List.of(new Decision.Deny("player left")), "answer at the tick");
					helper.assertValueEqual(toClosing.size(), 1, "answers to the first");
				})
				.thenSucceed();
	}

	@GameTest
	public void disconnectDropsSession(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					int before = sessions.activeCount();
					// As when the client goes away: the channel closes, then the server handles it.
					Connection connection = ((CommonListenerAccess) player.connection).ghostcamtest$connection();
					connection.disconnect(Component.literal("test"));
					connection.handleDisconnection();
					// At once: the next server tick would drop an offline player's session anyway.
					helper.assertValueEqual(sessions.activeCount(), before - 1, "sessions after the disconnect");
					helper.assertValueEqual(revoked(player), List.of(), "nothing is sent to a player who left");
				})
				.thenSucceed();
	}

	/**
	 * The disconnect mostly comes on a network thread. A server that stops runs whatever it is given there at once,
	 * beside its own thread, and may then wait for the end of it forever.
	 */
	@GameTest
	public void disconnectGivesTheServerNoTask(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		ServerPlayer player = viewerFor(helper, zone);
		MinecraftServer server = helper.getLevel().getServer();
		ghosting(helper, sessions, player, zone)
				.thenExecute(() -> {
					int least = Integer.MAX_VALUE;
					for (int i = 0; i < 5; i++) {
						// Others may give it something at the same time, but not every time.
						int before = server.getPendingTasksCount();
						CompletableFuture.runAsync(() -> ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(player.connection, server)).join();
						least = Math.min(least, server.getPendingTasksCount() - before);
					}
					helper.assertValueEqual(least, 0, "tasks for the server");
				})
				.thenIdle(1)
				.thenExecute(() -> helper.assertTrue(GhostSessions.sessionFor(player).isEmpty(), "the session has ended"))
				.thenSucceed();
	}
}
