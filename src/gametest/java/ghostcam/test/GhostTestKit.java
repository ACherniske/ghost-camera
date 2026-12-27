package ghostcam.test;

import ghostcam.core.geom.Box3i;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.AudioMode;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.PayloadSink;
import ghostcam.server.ZoneStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

/** Shared set-up for ghost session game tests. Tests run concurrently, so nothing here is per-test global. */
final class GhostTestKit {
	/** Limit high enough that concurrent tests never deny each other. */
	static final int MANY_VIEWERS = 1000;

	private GhostTestKit() {
	}

	static ServerConfig config(int maxGhostViewers) {
		var d = ServerConfig.defaults();
		return new ServerConfig(true, new Access.Everyone(), new Access.Everyone(), d.maxZoneChunks(), d.wholeZoneMaxChunks(),
				maxGhostViewers);
	}

	/** Installs the recording sink and the given limit. Concurrent tests in one batch must pass the same limit. */
	static GhostSessions sessions(GameTestHelper helper, int maxGhostViewers) {
		GhostSessions sessions = GhostSessions.get(helper.getLevel().getServer());
		sessions.setSinkForTest(RecordingSink.INSTANCE);
		ServerConfig cfg = config(maxGhostViewers);
		sessions.setConfigForTest(() -> cfg);
		return sessions;
	}

	static GhostSessions sessions(GameTestHelper helper) {
		return sessions(helper, MANY_VIEWERS);
	}

	static String dimension(GameTestHelper helper) {
		return helper.getLevel().dimension().identifier().toString();
	}

	/** A zone exactly covering this test's structure (structures never overlap); removed when the test ends. */
	static Zone zoneOverTest(GameTestHelper helper, Access viewers) {
		AABB b = helper.getBounds();
		Box3i box = Box3i.of((int) Math.floor(b.minX), (int) Math.floor(b.minY), (int) Math.floor(b.minZ),
				(int) Math.ceil(b.maxX) - 1, (int) Math.ceil(b.maxY) - 1, (int) Math.ceil(b.maxZ) - 1);
		return zone(helper, box, viewers);
	}

	/** A zone with a fresh id over box in the test's dimension; removed when the test ends. */
	static Zone zone(GameTestHelper helper, Box3i box, Access viewers) {
		MinecraftServer server = helper.getLevel().getServer();
		ZoneStore store = ZoneStore.get(server);
		UUID owner = UUID.randomUUID();
		String id = "t" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
		var result = ZoneEdits.create(store.registry(), config(MANY_VIEWERS), owner, id, dimension(helper), box);
		if (!(result instanceof ZoneEdits.Result.Ok(Zone created))) {
			throw new IllegalStateException("test zone not created: " + result);
		}
		Zone zone = created;
		if (!viewers.equals(created.viewers())) {
			zone = new Zone(created.id(), created.name(), created.dimension(), created.boxes(), created.owners(), viewers,
					created.areas(), created.cameras(), created.settings());
			try {
				store.registry().put(zone);
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		}
		store.setDirty();
		TestPlayers.atEnd(helper, () -> {
			store.registry().remove(id);
			store.setDirty();
		});
		return zone;
	}

	/**
	 * For tests that wait for a chunk of their own. It takes a moment to load, and in that time an idle
	 * test server runs many thousands of ticks.
	 */
	static final int LOAD_TICKS = 1_000_000;

	/** Per chunk: how many running tests asked for it, and whether we forced it (not the framework). */
	private static final Map<Long, ForcedChunk> FORCED = new HashMap<>();

	private static final class ForcedChunk {
		int users;
		boolean ours;
	}

	/**
	 * Keeps a chunk loaded until this test ends. Counted, since forcing is one flag per chunk and
	 * concurrent tests may ask for the same one; a chunk the framework forced is never unforced.
	 */
	static void forceChunk(GameTestHelper helper, ChunkPos chunk) {
		ServerLevel level = helper.getLevel();
		long key = chunk.pack();
		ForcedChunk forced = FORCED.computeIfAbsent(key, k -> new ForcedChunk());
		if (forced.users++ == 0) {
			forced.ours = level.setChunkForced(chunk.x(), chunk.z(), true);
		}
		TestPlayers.atEnd(helper, () -> {
			if (--forced.users == 0) {
				FORCED.remove(key);
				if (forced.ours) {
					level.setChunkForced(chunk.x(), chunk.z(), false);
				}
			}
		});
	}

	static void submit(GhostSessions sessions, ServerPlayer player, double x, double y, double z, boolean active) {
		sessions.submit(player, new CameraUpdatePayload(active, x, y, z, 0f, 0f, player.level().dimension().identifier(),
				OptionalInt.empty(), AudioMode.RUNNER));
	}

	static double centerX(Zone zone) {
		Box3i b = zone.boxes().getFirst();
		return (b.minX() + b.maxX() + 1) / 2.0;
	}

	static double centerY(Zone zone) {
		Box3i b = zone.boxes().getFirst();
		return (b.minY() + b.maxY() + 1) / 2.0;
	}

	static double centerZ(Zone zone) {
		Box3i b = zone.boxes().getFirst();
		return (b.minZ() + b.maxZ() + 1) / 2.0;
	}

	/** Records every payload per player, with the player's chunk view at that moment; one instance shared by all tests. */
	static final class RecordingSink implements PayloadSink {
		static final RecordingSink INSTANCE = new RecordingSink();
		private final Map<UUID, List<Sent>> sent = new ConcurrentHashMap<>();

		record Sent(CustomPacketPayload payload, ChunkTrackingView viewWhenSent) {
		}

		@Override
		public void send(ServerPlayer player, CustomPacketPayload payload) {
			sent.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(new Sent(payload, player.getChunkTrackingView()));
		}

		<T> List<T> sentTo(ServerPlayer player, Class<T> type) {
			return sentWith(player, type).stream().map(Sent::payload).map(type::cast).toList();
		}

		List<Sent> sentWith(ServerPlayer player, Class<?> type) {
			return sent.getOrDefault(player.getUUID(), List.of()).stream().filter(s -> type.isInstance(s.payload())).toList();
		}
	}
}
