package ghostcam.server;

import ghostcam.core.audio.Listening;
import ghostcam.core.camera.ViewState;
import ghostcam.core.geom.ChunkXZ;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.GhostSessionPolicy.Decision;
import ghostcam.core.rules.GhostSessionPolicy.GhostRequest;
import ghostcam.core.rules.GhostSessionPolicy;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.view.ChunkPlan;
import ghostcam.core.view.ChunkPlanner;
import ghostcam.core.view.ViewMode;
import ghostcam.core.zone.AudioMode;
import ghostcam.core.zone.Zone;
import ghostcam.mixin.ChunkMapAccess;
import ghostcam.net.BodyDamagedPayload;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.net.TargetAdvancementPayload;
import ghostcam.net.TargetDeathPayload;
import ghostcam.net.TargetViewPayload;
import ghostcam.net.TargetWinPayload;
import ghostcam.net.ViewGrantedPayload;
import ghostcam.net.ViewRevokedPayload;
import ghostcam.net.ZoneEditPayload;
import ghostcam.server.GhostSession.Followed;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Every viewer's ghost session. Camera updates, except exits, are only stored when they arrive; once per server tick
 * each player's latest update is evaluated by {@link GhostSessionPolicy} and the session is granted,
 * updated or ended. All methods run on the server thread.
 */
public final class GhostSessions {
	/** How often a viewer's entities are checked again without a camera update. */
	private static final int ENTITY_CHECK_TICKS = 20;
	/** Two rows of what a dead player had are told. */
	private static final int CARRIED = 18;

	/** Voice chat's normal range. */
	private static final double VOICE_RANGE = 48;

	private static volatile GhostSessions current;
	private static volatile MinecraftServer currentServer;

	private final Path configFile;
	private volatile Supplier<ServerConfig> config;
	private volatile PayloadSink sink;
	private final Map<UUID, Pending> pending = new LinkedHashMap<>();
	private final Map<UUID, GhostSession> sessions = new HashMap<>();
	/** Whose connection has closed since the last tick; filled by network threads. */
	private final Queue<ServerPlayer> left = new ConcurrentLinkedQueue<>();
	/** The last reason sent to each player, so a repeated deny is not sent again. */
	private final Map<UUID, LastReason> lastReason = new HashMap<>();

	private final SharedEffects effects = new SharedEffects();
	private final TargetInfo info = new TargetInfo();
	private final TargetMaps maps = new TargetMaps();
	private final RunTimers runs = new RunTimers();
	private final ZoneEditing editing = new ZoneEditing();
	private volatile List<Listening> listening = List.of();

	/** The hit being dealt to each viewer's body. */
	private final Map<UUID, Hit> hits = new HashMap<>();

	/** Health plus absorption just before the hit, and whether it took all of it (a totem may heal the body at once). */
	private record Hit(float healthBefore, boolean lethal) {
	}

	/**
	 * Players whose client may not know that it is viewing: a command opened the view, or the client went to
	 * another zone and back between two ticks. Their next update is answered with the grant again.
	 */
	private final Set<UUID> untold = new HashSet<>();

	/** @param fromClient false for a command, which the client knows nothing about */
	private record Pending(ServerPlayer player, CameraUpdatePayload update, Consumer<Decision> whenDecided, boolean fromClient) {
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
			sessions.sessions.put(s.player().getUUID(), new GhostSession(s.player(), s.zoneId(), s.dimension(), s.camera(), s.followed(), s.audio(), s.plan(),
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

	/** The client's update. Only the latest one per player is evaluated, at the next tick; an exit is not stored but done. */
	public void submit(ServerPlayer player, CameraUpdatePayload update) {
		submit(player, update, decision -> {}, true);
	}

	/**
	 * A command's update. Reports the decision, exactly once: a denial when the update is never evaluated
	 * because a newer one replaces it, the view is turned off or the player leaves.
	 */
	public void submit(ServerPlayer player, CameraUpdatePayload update, Consumer<Decision> whenDecided) {
		submit(player, update, whenDecided, false);
	}

	private void submit(ServerPlayer player, CameraUpdatePayload update, Consumer<Decision> whenDecided, boolean fromClient) {
		player.resetLastActionTime();
		if (!update.active()) {
			// Stored, it would be lost if the client asks again within the same tick.
			exit(player, ViewState.CLIENT_EXIT);
			// The next denial answers a new question.
			lastReason.remove(player.getUUID());
			whenDecided.accept(new Decision.Deny(ViewState.CLIENT_EXIT));
			return;
		}
		Pending replaced = pending.put(player.getUUID(), new Pending(player, update, whenDecided, fromClient));
		if (replaced != null) {
			untold.add(player.getUUID());
			replaced.whenDecided().accept(new Decision.Deny("replaced by a newer one"));
		}
	}

	/** Takes back the player's waiting update, if any, and answers it with the reason. */
	private boolean withdraw(ServerPlayer player, String reason) {
		Pending waiting = pending.get(player.getUUID());
		if (waiting == null || waiting.player() != player) {
			return false;
		}
		pending.remove(player.getUUID());
		waiting.whenDecided().accept(new Decision.Deny(reason));
		return true;
	}

	/** The viewer turns the view off, also one asked for in this tick. False when there was neither. */
	public boolean exit(ServerPlayer player, String reason) {
		boolean cancelled = withdraw(player, "cancelled");
		boolean viewing = sessionOf(player).isPresent();
		end(player, reason);
		return cancelled || viewing;
	}

	public void tick(MinecraftServer server) {
		for (ServerPlayer gone = left.poll(); gone != null; gone = left.poll()) {
			drop(gone);
		}
		for (GhostSession s : List.copyOf(sessions.values())) {
			ServerPlayer player = s.player();
			if (server.getPlayerList().getPlayer(player.getUUID()) != player) {
				drop(player);
			} else if (player.isRemoved()) {
				// The End credits: the body has left the world, and respawns when the player closes them.
				end(player, "respawn");
			} else {
				// A client without the body's ground holds the body still, and cannot say that it falls.
				player.connection.resetFlyingTicks();
				// A still camera sends nothing, and a long shot must not end in the idle kick.
				player.resetLastActionTime();
			}
		}
		lastReason.values().removeIf(r -> !isOnline(server, r.player()));
		if (server.getTickCount() % ENTITY_CHECK_TICKS == 0) {
			recheckEntities();
		}
		List<Pending> batch = new ArrayList<>(pending.values());
		pending.clear();
		for (Pending p : batch) {
			if (isOnline(server, p.player())) {
				p.whenDecided().accept(evaluate(server, p));
			} else {
				p.whenDecided().accept(new Decision.Deny("player left"));
			}
		}
		runs.tick(server);
		for (GhostSession s : sessions.values()) {
			if (sessionOf(s.player()).isPresent()) {
				sendTargetView(server, s);
				// Also how it ended.
				s.subject().ifPresentOrElse(runner -> runs.tell(s.player(), runner, server.getTickCount(), sink), () -> runs.tellTheEnd(s.player(), server.getTickCount(), sink));
				if (s.subject().filter(ServerPlayer::isAlive).orElse(null) instanceof ServerPlayer runner) {
					info.tick(s.player(), runner, server.getTickCount(), sink);
					maps.tick(s.player(), runner, server.getTickCount());
				} else {
					info.forget(s.player());
					maps.forget(s.player());
				}
				effects.tick(s.player(), s.target().orElse(null) instanceof ServerPlayer runner ? runner : null, server.getTickCount());
			}
		}
		listening = listeningNow(server);
	}

	/** Tells everybody who follows this player whom they have defeated. */
	public void won(ServerPlayer about, Component defeated) {
		tell(about, new TargetWinPayload(defeated, about.getMainHandItem().copy()));
	}

	/** Tells everybody who follows this player of an advancement. */
	public void advanced(ServerPlayer about, DisplayInfo display) {
		tell(about, new TargetAdvancementPayload(display));
	}

	/** Tells everybody who follows this player how it ended. Before their things are dropped. */
	public void died(ServerPlayer about) {
		var inventory = about.getInventory();
		List<ItemStack> all = IntStream.range(0, inventory.getContainerSize()).mapToObj(inventory::getItem).filter(s -> !s.isEmpty()).map(ItemStack::copy).toList();
		int shown = Math.min(all.size(), CARRIED);
		tell(about, new TargetDeathPayload(about.getCombatTracker().getDeathMessage(), about.getStats().getValue(Stats.CUSTOM.get(Stats.TIME_SINCE_DEATH)), all.subList(0, shown), all.size() - shown));
	}

	private void tell(ServerPlayer about, CustomPacketPayload payload) {
		for (GhostSession s : sessions.values()) {
			if (sessionOf(s.player()).isPresent() && s.subject().orElse(null) == about) {
				sink.send(s.player(), payload);
			}
		}
	}

	/** Only of what the viewer can see anyway. */
	private void sendTargetView(MinecraftServer server, GhostSession session) {
		Entity target = session.target().orElse(null);
		if (target == null) {
			return;
		}
		// A player's own look; Minecraft only copies it to the head later in the tick.
		float yaw = target instanceof Player ? target.getYRot() : target.getYHeadRot();
		sink.send(session.player(), new TargetViewPayload(target.getId(), server.getTickCount(), target.getX(), target.getY(), target.getZ(),
				target.getEyeHeight(), yaw, target.getXRot()));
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
		hits.remove(player.getUUID());
		untold.remove(player.getUUID());
		effects.forget(player);
		info.forget(player);
		maps.forget(player);
		runs.forget(player);
		boolean inWorld = !player.isRemoved();
		if (inWorld) {
			// Vanilla re-applies the body view; its centre differs from ours, so it also sends the centre.
			chunkMap(player).ghostcam$updateChunkTracking(player);
		}
		// After the centre: on a smaller radius the client drops what is far from the centre it has then.
		player.connection.send(new ClientboundSetChunkCacheRadiusPacket(serverViewDistance(player)));
		if (inWorld) {
			entities(player).ghostcam$refreshEntities(player);
		}
		sendReason(player, session.zoneId(), reason);
	}

	/** After the zone's shape changed: its viewers get the new view at once, with the camera where it is. */
	public void refreshZone(Zone zone) {
		for (GhostSession s : List.copyOf(sessions.values())) {
			if (s.zoneId().equals(zone.id()) && sessionOf(s.player()).isPresent()) {
				grant(s.player(), zone, s.camera(), s.followed(), s.audio(), config());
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

	/**
	 * Reads the config file again and applies it to every session at once, since a still camera sends no
	 * updates. A session ends when it is no longer allowed (also what a broken file does), and is granted
	 * again when its chunk plan changed. A lower viewer limit ends no one's session.
	 */
	public ServerConfig reloadConfig() {
		ServerConfig loaded = loadConfig();
		recheck();
		if (currentServer != null) {
			ZoneBroadcast.sendToAll(currentServer);
		}
		return loaded;
	}

	/** After a change to the config or a zone: ends the views that are no longer allowed, and sends the others what changed. */
	void recheck() {
		for (GhostSession s : List.copyOf(sessions.values())) {
			ServerPlayer player = s.player();
			switch (decide(player, s, player.level().dimension().identifier().toString(), s.camera())) {
				case Decision.Grant(String zoneId) -> {
					Zone zone = ZoneStore.get(player.level().getServer()).registry().get(zoneId).orElseThrow();
					if (!zoneId.equals(s.zoneId()) || !ChunkPlanner.plan(zone, config()).equals(s.plan())) {
						grant(player, zone, s.camera(), s.followed(), s.audio(), config());
					}
				}
				case Decision.Deny(String reason) -> end(player, reason);
			}
		}
	}

	/** Sends the payload if the player's client has the mod. */
	void send(ServerPlayer player, CustomPacketPayload payload) {
		sink.send(player, payload);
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

	/** One change to a zone, asked for by a client. */
	public void edit(ServerPlayer player, ZoneEditPayload payload) {
		editing.edit(player, payload);
	}

	/**
	 * A connection has closed, which is mostly told on a network thread. That may not give the server a task: one that
	 * stops would run it at once, beside its own thread, and lose count of what it still has to do.
	 */
	void disconnected(MinecraftServer server, ServerPlayer player) {
		if (server.isSameThread()) {
			drop(player);
		} else {
			left.add(player);
		}
	}

	/** Forgets a player who left; nothing is sent. */
	void drop(ServerPlayer player) {
		UUID id = player.getUUID();
		sessions.computeIfPresent(id, (k, s) -> s.player() == player ? null : s);
		withdraw(player, "player left");
		effects.left(id);
		info.forget(player);
		maps.forget(player);
		editing.forget(id);
		runs.forget(player);
		runs.left(id);
		lastReason.computeIfPresent(id, (k, r) -> r.player() == player ? null : r);
		hits.remove(id);
		untold.remove(id);
	}

	/**
	 * Ends the session of the player object newPlayer replaced. The level has already sent the new
	 * body's centre and chunks, so only the radius is left to put back (after the centre, as in end).
	 */
	void respawned(ServerPlayer newPlayer) {
		hits.remove(newPlayer.getUUID());
		untold.remove(newPlayer.getUUID());
		effects.forget(newPlayer);
		GhostSession session = sessions.remove(newPlayer.getUUID());
		if (session == null) {
			return;
		}
		newPlayer.connection.send(new ClientboundSetChunkCacheRadiusPacket(serverViewDistance(newPlayer)));
		sendReason(newPlayer, session.zoneId(), "respawn");
	}

	void beforeDamage(ServerPlayer player) {
		if (sessionOf(player).isPresent()) {
			hits.put(player.getUUID(), new Hit(player.getHealth() + player.getAbsorptionAmount(), false));
		}
	}

	/** The hit took everything. Called before a totem can save the body. */
	void lethalDamage(ServerPlayer player) {
		hits.computeIfPresent(player.getUUID(), (k, hit) -> new Hit(hit.healthBefore(), true));
	}

	/** Alerts the viewer to what the hit really took, after armour, effects and the hurt cooldown. */
	void afterDamage(ServerPlayer player) {
		Hit hit = hits.remove(player.getUUID());
		if (hit == null) {
			return;
		}
		float left = hit.lethal() ? 0 : player.getHealth() + player.getAbsorptionAmount();
		float lost = hit.healthBefore() - left;
		if (lost > 0) {
			sink.send(player, new BodyDamagedPayload(lost, player.getHealth()));
		}
	}

	/** The viewers who hear what this player hears. */
	List<ServerPlayer> viewersHearing(ServerPlayer player) {
		return sessions.values().stream().filter(s -> sessionOf(s.player()).isPresent() && s.runner().filter(r -> r == player).isPresent())
				.map(GhostSession::player).toList();
	}

	/** Whose ears each viewer used at the end of the last tick, for voice chat, which has its own threads. */
	public static List<Listening> listening() {
		GhostSessions sessions = current;
		return sessions == null ? List.of() : sessions.listening;
	}

	private List<Listening> listeningNow(MinecraftServer server) {
		var now = new ArrayList<Listening>();
		for (GhostSession s : sessions.values()) {
			if (sessionOf(s.player()).isEmpty()) {
				continue;
			}
			var zone = ZoneStore.get(server).registry().get(s.zoneId());
			var group = zone.flatMap(z -> z.settings().broadcastGroup());
			var runner = s.runner();
			var ears = runner.or(() -> nearestTo(s));
			ears.ifPresent(e -> now.add(new Listening(s.player().getUUID(), e.getUUID(), runner.isPresent(), group)));
		}
		return List.copyOf(now);
	}

	private static Optional<ServerPlayer> nearestTo(GhostSession session) {
		return session.player().level().players().stream()
				.filter(p -> p != session.player() && p.isAlive() && !p.isSpectator() && p.distanceToSqr(session.camera()) <= VOICE_RANGE * VOICE_RANGE)
				.min(Comparator.comparingDouble(p -> p.distanceToSqr(session.camera())));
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

	private Decision evaluate(MinecraftServer server, Pending asked) {
		ServerPlayer player = asked.player();
		CameraUpdatePayload update = asked.update();
		GhostSession session = sessions.get(player.getUUID());
		if (player.isDeadOrDying()) {
			// Updates sent before the client knew of the death; they must not bring the view back.
			deny(player, session, "death");
			return new Decision.Deny("death");
		}
		ServerConfig cfg = config.get();
		Vec3 camera = new Vec3(update.x(), update.y(), update.z());
		Decision decision = decide(player, session, update.dimension().toString(), camera);
		switch (decision) {
			case Decision.Grant(String zoneId) -> {
				Zone zone = ZoneStore.get(server).registry().get(zoneId).orElseThrow();
				if (session != null && session.zoneId().equals(zoneId)) {
					update(player, session, zone, camera, new Followed(update.followEntityId(), update.subjectId()), update.audioMode());
					if (asked.fromClient() && untold.contains(player.getUUID())) {
						sessionOf(player).ifPresent(this::tellGranted);
					}
				} else {
					grant(player, zone, camera, new Followed(update.followEntityId(), update.subjectId()), update.audioMode(), cfg);
				}
				if (asked.fromClient()) {
					untold.remove(player.getUUID());
				} else {
					untold.add(player.getUUID());
				}
			}
			case Decision.Deny(String reason) -> deny(player, session, reason);
		}
		return decision;
	}

	/** The policy's answer for the camera under the config in force; session is the player's, or null. */
	private Decision decide(ServerPlayer player, GhostSession session, String cameraDimension, Vec3 camera) {
		var request = new GhostRequest(player.getUUID(), cameraDimension, new Pos(camera.x, camera.y, camera.z),
				player.level().dimension().identifier().toString());
		int others = activeCount() - (session == null ? 0 : 1);
		return GhostSessionPolicy.evaluate(request, Optional.ofNullable(session).map(GhostSession::zoneId),
				ZoneStore.get(player.level().getServer()).registry(), config(), others);
	}

	private void deny(ServerPlayer player, GhostSession session, String reason) {
		if (session != null) {
			end(player, reason);
		} else if (!lastReason.containsKey(player.getUUID())
				|| !lastReason.get(player.getUUID()).reason().equals(reason)) {
			sendReason(player, "", reason);
		}
	}

	/** {@code zoneId} is the zone whose view ended, or empty if none was open. */
	private void sendReason(ServerPlayer player, String zoneId, String reason) {
		lastReason.put(player.getUUID(), new LastReason(player, reason));
		sink.send(player, new ViewRevokedPayload(zoneId, reason));
	}

	private void grant(ServerPlayer player, Zone zone, Vec3 camera, Followed followed, AudioMode audio, ServerConfig cfg) {
		if (player.isRemoved()) {
			// The body left the world in this tick, whose end will end the session; entities paired now would stay paired.
			return;
		}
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
		GhostSession session = new GhostSession(player, zone.id(), player.level().dimension(), camera, followed, audio, plan, view, radius);
		sessions.put(player.getUUID(), session);
		chunkMap(player).ghostcam$applyChunkTrackingView(player, view);
		entities(player).ghostcam$refreshEntities(player);
		// Again, for a recording that began after the player joined.
		ZoneBroadcast.sendTo(player);
		tellGranted(session);
	}

	private void tellGranted(GhostSession session) {
		ChunkXZ centre = session.plan().mode() == ViewMode.WHOLE_ZONE ? session.plan().center() : chunkOf(session.camera());
		sink.send(session.player(), new ViewGrantedPayload(session.zoneId(), session.plan().mode(), centre.x(), centre.z(), session.sentRadius()));
	}

	/** Same zone: whole-zone views only move the camera; streaming views follow its chunk. */
	private void update(ServerPlayer player, GhostSession session, Zone zone, Vec3 camera, Followed followed, AudioMode audio) {
		GhostChunkView view = session.view();
		ChunkXZ newChunk = chunkOf(camera);
		if (session.plan().mode() == ViewMode.STREAMING && !newChunk.equals(chunkOf(session.camera()))) {
			view = GhostChunkView.streaming(ChunkPlanner.chunksOf(zone.boxes()), newChunk, serverViewDistance(player));
			player.connection.send(new ClientboundSetChunkCacheCenterPacket(newChunk.x(), newChunk.z()));
			chunkMap(player).ghostcam$applyChunkTrackingView(player, view);
		}
		sessions.put(player.getUUID(), new GhostSession(player, session.zoneId(), session.dimension(), camera, followed, audio, session.plan(),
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
