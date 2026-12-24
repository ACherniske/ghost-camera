package ghostcam.server;

import ghostcam.core.geom.ChunkXZ;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.GhostSessionPolicy;
import ghostcam.core.rules.GhostSessionPolicy.Decision;
import ghostcam.core.rules.GhostSessionPolicy.GhostRequest;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.view.ChunkPlan;
import ghostcam.core.view.ChunkPlanner;
import ghostcam.core.view.ViewMode;
import ghostcam.core.zone.Zone;
import ghostcam.mixin.ChunkMapAccess;
import ghostcam.net.BodyDamagedPayload;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.net.ViewGrantedPayload;
import ghostcam.net.ViewRevokedPayload;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Every viewer's ghost session. Camera updates are only stored when they arrive; once per server tick
 * each player's latest update is evaluated by {@link GhostSessionPolicy} and the session is granted,
 * updated or ended. All methods run on the server thread.
 */
public final class GhostSessions {
	/** How often a viewer's entities are checked again without a camera update. */
	private static final int ENTITY_CHECK_TICKS = 20;

	private static volatile GhostSessions current;
	private static volatile MinecraftServer currentServer;

	private final Path configFile;
	private volatile Supplier<ServerConfig> config;
	private volatile PayloadSink sink;
	private final Map<UUID, Pending> pending = new LinkedHashMap<>();
	private final Map<UUID, GhostSession> sessions = new HashMap<>();
	/** The last reason sent to each player, so a repeated deny is not sent again. */
	private final Map<UUID, LastReason> lastReason = new HashMap<>();

	/** Health plus absorption of a viewer's body just before the hit being dealt to it. */
	private final Map<UUID, Float> healthBeforeHit = new HashMap<>();

	private record Pending(ServerPlayer player, CameraUpdatePayload update, Consumer<Decision> whenDecided) {
	}

	private record LastReason(ServerPlayer player, String reason) {
	}

	/** Reads the config from configFile now and at every {@link #reloadConfig()}. */
	public GhostSessions(Path configFile, PayloadSink sink) {
		this.configFile = configFile;
		this.sink = sink;
		loadConfig();
	}

	/** Makes sessions the service for a server that has started. */
	public static void start(MinecraftServer server, GhostSessions sessions) {
		current = sessions;
		currentServer = server;
	}

	public static void stop(MinecraftServer server) {
		if (currentServer == server) {
			current = null;
			currentServer = null;
		}
	}

	public static GhostSessions get(MinecraftServer server) {
		return running(server).orElseThrow(() -> new IllegalStateException("ghost sessions not started for this server"));
	}

	/** The server's service, or empty before it has started and after it has stopped. */
	public static Optional<GhostSessions> running(MinecraftServer server) {
		return currentServer == server ? Optional.ofNullable(current) : Optional.empty();
	}

	/** The player's ghost view, or empty when there is none or the service is not running (for the ChunkMap mixin). */
	public static Optional<GhostChunkView> viewFor(ServerPlayer player) {
		return sessionFor(player).map(GhostSession::view);
	}

	/** The player's session, or empty when there is none or the service is not running (for the mixins). */
	public static Optional<GhostSession> sessionFor(ServerPlayer player) {
		GhostSessions sessions = current;
		if (sessions == null || currentServer != player.level().getServer()) {
			return Optional.empty();
		}
		return sessions.sessionOf(player);
	}

	/** Whether the server's service has any session (for the PlayerList mixin). */
	public static boolean anyActive(MinecraftServer server) {
		GhostSessions sessions = current;
		return sessions != null && currentServer == server && !sessions.sessions.isEmpty();
	}

	/** The chunk-cache radius this player's client must keep at the given server view distance. */
	public static int radiusFor(ServerPlayer player, int serverViewDistance) {
		GhostSessions sessions = current;
		if (sessions == null || currentServer != player.level().getServer()) {
			return serverViewDistance;
		}
		return sessions.sessionOf(player).map(s -> radius(s.plan(), serverViewDistance)).orElse(serverViewDistance);
	}

	/** After a view-distance change: streaming views are rebuilt at the new distance, and radii recorded. */
	public static void onViewDistanceChanged(MinecraftServer server, int serverViewDistance) {
		GhostSessions sessions = current;
		if (sessions == null || currentServer != server) {
			return;
		}
		for (GhostSession s : List.copyOf(sessions.sessions.values())) {
			if (sessions.sessionOf(s.player()).isEmpty()) {
				continue;
			}
			GhostChunkView view = s.view();
			if (s.plan().mode() == ViewMode.STREAMING) {
				var zone = ZoneStore.get(server).registry().get(s.zoneId());
				if (zone.isPresent()) {
					view = GhostChunkView.streaming(ChunkPlanner.chunksOf(zone.get().boxes()), chunkOf(s.camera()), serverViewDistance);
					chunkMap(s.player()).ghostcam$applyChunkTrackingView(s.player(), view);
				}
			}
			sessions.sessions.put(s.player().getUUID(), new GhostSession(s.player(), s.zoneId(), s.dimension(), s.camera(), s.plan(),
					view, radius(s.plan(), serverViewDistance)));
		}
	}

	/** Whole-zone: wide enough for the zone's square, never below the server's. Streaming: the server's. */
	private static int radius(ChunkPlan plan, int serverViewDistance) {
		return plan.mode() == ViewMode.WHOLE_ZONE ? Math.max(plan.radius(), serverViewDistance) : serverViewDistance;
	}

	public void setSinkForTest(PayloadSink sink) {
		this.sink = sink;
	}

	public void setConfigForTest(Supplier<ServerConfig> config) {
		this.config = config;
	}

	/** Stores the update; only the latest one per player is evaluated, at the next tick. */
	public void submit(ServerPlayer player, CameraUpdatePayload update) {
		submit(player, update, decision -> {});
	}

	/** Also reports the decision, unless a newer update replaces this one before the next tick. */
	public void submit(ServerPlayer player, CameraUpdatePayload update, Consumer<Decision> whenDecided) {
		pending.put(player.getUUID(), new Pending(player, update, whenDecided));
	}

	public void tick(MinecraftServer server) {
		sessions.values().removeIf(s -> !isOnline(server, s.player()));
		lastReason.values().removeIf(r -> !isOnline(server, r.player()));
		if (server.getTickCount() % ENTITY_CHECK_TICKS == 0) {
			recheckEntities();
		}
		List<Pending> batch = new ArrayList<>(pending.values());
		pending.clear();
		for (Pending p : batch) {
			if (isOnline(server, p.player())) {
				p.whenDecided().accept(evaluate(server, p.player(), p.update()));
			}
		}
	}

	/**
	 * An entity is only sent once its chunk has been, and vanilla does not look at a still one again:
	 * without this, a still camera never sees the still entities of chunks that arrived after its update.
	 */
	private void recheckEntities() {
		for (GhostSession s : List.copyOf(sessions.values())) {
			if (sessionOf(s.player()).isPresent()) {
				entities(s.player()).ghostcam$refreshEntities(s.player());
			}
		}
	}

	/** Ends the player's session, if any, and puts their body's view back. */
	public void end(ServerPlayer player, String reason) {
		GhostSession session = sessions.get(player.getUUID());
		if (session == null || session.player() != player) {
			return;
		}
		sessions.remove(player.getUUID());
		healthBeforeHit.remove(player.getUUID());
		// Vanilla re-applies the body view; its centre differs from ours, so it also sends the centre.
		chunkMap(player).ghostcam$updateChunkTracking(player);
		// After the centre: on a smaller radius the client drops what is far from the centre it has then.
		player.connection.send(new ClientboundSetChunkCacheRadiusPacket(serverViewDistance(player)));
		entities(player).ghostcam$refreshEntities(player);
		sendReason(player, reason);
	}

	/** After the zone's shape changed: its viewers get the new view at once, with the camera where it is. */
	public void refreshZone(Zone zone) {
		for (GhostSession s : List.copyOf(sessions.values())) {
			if (s.zoneId().equals(zone.id()) && sessionOf(s.player()).isPresent()) {
				grant(s.player(), zone, s.camera(), config());
			}
		}
	}

	/** Ends every session in the zone, once the zone is gone or changed. */
	public void endZone(String zoneId, String reason) {
		for (GhostSession session : List.copyOf(sessions.values())) {
			if (session.zoneId().equals(zoneId)) {
				end(session.player(), reason);
			}
		}
	}

	public void endAll(String reason) {
		for (GhostSession session : List.copyOf(sessions.values())) {
			end(session.player(), reason);
		}
	}

	/**
	 * Reads the config file again. Turning ghost viewing off (also what a broken file does) ends every
	 * session now; other changes reach a session at its next camera update.
	 */
	public ServerConfig reloadConfig() {
		ServerConfig loaded = loadConfig();
		if (!loaded.enabled()) {
			endAll("disabled");
		}
		return loaded;
	}

	/** The config in force. */
	public ServerConfig config() {
		return config.get();
	}

	private ServerConfig loadConfig() {
		ServerConfig loaded = ServerConfigFile.load(configFile);
		config = () -> loaded;
		return loaded;
	}

	/** Forgets a player who left; nothing is sent. */
	void drop(ServerPlayer player) {
		UUID id = player.getUUID();
		sessions.computeIfPresent(id, (k, s) -> s.player() == player ? null : s);
		pending.computeIfPresent(id, (k, p) -> p.player() == player ? null : p);
		lastReason.computeIfPresent(id, (k, r) -> r.player() == player ? null : r);
		healthBeforeHit.remove(id);
	}

	/**
	 * Ends the session of the player object newPlayer replaced. The level has already sent the new
	 * body's centre and chunks, so only the radius is left to put back (after the centre, as in end).
	 */
	void respawned(ServerPlayer newPlayer) {
		if (sessions.remove(newPlayer.getUUID()) == null) {
			return;
		}
		newPlayer.connection.send(new ClientboundSetChunkCacheRadiusPacket(serverViewDistance(newPlayer)));
		sendReason(newPlayer, "respawn");
	}

	void beforeDamage(ServerPlayer player) {
		if (sessionOf(player).isPresent()) {
			healthBeforeHit.put(player.getUUID(), player.getHealth() + player.getAbsorptionAmount());
		}
	}

	/** Alerts the viewer to what the hit really took, after armour, effects and the hurt cooldown. */
	void afterDamage(ServerPlayer player) {
		Float before = healthBeforeHit.remove(player.getUUID());
		if (before == null) {
			return;
		}
		float lost = before - (player.getHealth() + player.getAbsorptionAmount());
		if (lost > 0) {
			sink.send(player, new BodyDamagedPayload(lost, player.getHealth()));
		}
	}

	public Optional<Vec3> cameraOf(ServerPlayer player) {
		return sessionOf(player).map(GhostSession::camera);
	}

	public Optional<GhostChunkView> viewOf(ServerPlayer player) {
		return sessionOf(player).map(GhostSession::view);
	}

	public int activeCount() {
		return sessions.size();
	}

	/** Only the same player object (not a respawned one) in the dimension the session was granted in. */
	private Optional<GhostSession> sessionOf(ServerPlayer player) {
		GhostSession session = sessions.get(player.getUUID());
		if (session == null || session.player() != player || !session.dimension().equals(player.level().dimension())) {
			return Optional.empty();
		}
		return Optional.of(session);
	}

	private Decision evaluate(MinecraftServer server, ServerPlayer player, CameraUpdatePayload update) {
		GhostSession session = sessions.get(player.getUUID());
		if (!update.active()) {
			end(player, "client exit");
			return new Decision.Deny("client exit");
		}
		if (player.isDeadOrDying()) {
			// Updates sent before the client knew of the death; they must not bring the view back.
			deny(player, session, "death");
			return new Decision.Deny("death");
		}
		ServerConfig cfg = config.get();
		var zones = ZoneStore.get(server).registry();
		var request = new GhostRequest(player.getUUID(), update.dimension().toString(),
				new Pos(update.x(), update.y(), update.z()), player.level().dimension().identifier().toString());
		int others = activeCount() - (session == null ? 0 : 1);
		Decision decision = GhostSessionPolicy.evaluate(request, Optional.ofNullable(session).map(GhostSession::zoneId), zones,
				cfg, others);
		Vec3 camera = new Vec3(update.x(), update.y(), update.z());
		switch (decision) {
			case Decision.Grant(String zoneId) -> {
				Zone zone = zones.get(zoneId).orElseThrow();
				if (session != null && session.zoneId().equals(zoneId)) {
					update(player, session, zone, camera);
				} else {
					grant(player, zone, camera, cfg);
				}
			}
			case Decision.Deny(String reason) -> deny(player, session, reason);
		}
		return decision;
	}

	private void deny(ServerPlayer player, GhostSession session, String reason) {
		if (session != null) {
			end(player, reason);
		} else if (!lastReason.containsKey(player.getUUID())
				|| !lastReason.get(player.getUUID()).reason().equals(reason)) {
			sendReason(player, reason);
		}
	}

	private void sendReason(ServerPlayer player, String reason) {
		lastReason.put(player.getUUID(), new LastReason(player, reason));
		sink.send(player, new ViewRevokedPayload(reason));
	}

	private void grant(ServerPlayer player, Zone zone, Vec3 camera, ServerConfig cfg) {
		ChunkPlan plan = ChunkPlanner.plan(zone, cfg);
		int serverViewDistance = serverViewDistance(player);
		GhostChunkView view;
		ChunkXZ centre;
		if (plan.mode() == ViewMode.WHOLE_ZONE) {
			view = GhostChunkView.wholeZone(plan);
			centre = plan.center();
		} else {
			// Streaming follows the camera like normal movement; no prefetch (planner's ruling).
			centre = chunkOf(camera);
			view = GhostChunkView.streaming(ChunkPlanner.chunksOf(zone.boxes()), centre, serverViewDistance);
		}
		int radius = radius(plan, serverViewDistance);
		lastReason.remove(player.getUUID());
		// Centre first: on a smaller radius the client drops what is far from the centre it has then, and
		// chunks shared with the previous view are not sent again.
		player.connection.send(new ClientboundSetChunkCacheCenterPacket(centre.x(), centre.z()));
		player.connection.send(new ClientboundSetChunkCacheRadiusPacket(radius));
		sessions.put(player.getUUID(),
				new GhostSession(player, zone.id(), player.level().dimension(), camera, plan, view, radius));
		chunkMap(player).ghostcam$applyChunkTrackingView(player, view);
		entities(player).ghostcam$refreshEntities(player);
		sink.send(player, new ViewGrantedPayload(zone.id(), plan.mode(), centre.x(), centre.z(), radius));
	}

	/** Same zone: whole-zone views only move the camera; streaming views follow its chunk. */
	private void update(ServerPlayer player, GhostSession session, Zone zone, Vec3 camera) {
		GhostChunkView view = session.view();
		ChunkXZ newChunk = chunkOf(camera);
		if (session.plan().mode() == ViewMode.STREAMING && !newChunk.equals(chunkOf(session.camera()))) {
			view = GhostChunkView.streaming(ChunkPlanner.chunksOf(zone.boxes()), newChunk, serverViewDistance(player));
			player.connection.send(new ClientboundSetChunkCacheCenterPacket(newChunk.x(), newChunk.z()));
			chunkMap(player).ghostcam$applyChunkTrackingView(player, view);
		}
		sessions.put(player.getUUID(), new GhostSession(player, session.zoneId(), session.dimension(), camera, session.plan(),
				view, session.sentRadius()));
		// After the new camera is stored: the entity check reads it from the session.
		entities(player).ghostcam$refreshEntities(player);
	}

	private static boolean isOnline(MinecraftServer server, ServerPlayer player) {
		return !player.isRemoved() && server.getPlayerList().getPlayer(player.getUUID()) == player;
	}

	private static int serverViewDistance(ServerPlayer player) {
		return player.level().getServer().getPlayerList().getViewDistance();
	}

	private static ChunkMapAccess chunkMap(ServerPlayer player) {
		return (ChunkMapAccess) player.level().getChunkSource().chunkMap;
	}

	private static GhostChunkMap entities(ServerPlayer player) {
		return (GhostChunkMap) player.level().getChunkSource().chunkMap;
	}

	private static ChunkXZ chunkOf(Vec3 pos) {
		return new ChunkXZ(Math.floorDiv((int) Math.floor(pos.x), 16), Math.floorDiv((int) Math.floor(pos.z), 16));
	}
}
