package ghostcam.server;

import ghostcam.core.geom.Pos;
import ghostcam.core.run.RunClock;
import ghostcam.net.TargetRunPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Times the runs of all players through the zones that want it, watched or not, and tells the viewers. */
final class RunTimers {
	/** The clients count by themselves, but a slow server does not. */
	private static final int AGAIN = 20;

	private final Map<UUID, RunClock> clocks = new HashMap<>();
	private final Map<UUID, Told> last = new HashMap<>();

	private record Told(UUID about, TargetRunPayload run) {
	}

	/** Once per tick. */
	void tick(MinecraftServer server) {
		var zones = ZoneStore.get(server).registry();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) {
				clocks.remove(player.getUUID());
				continue;
			}
			// The box they stand in, also right on the ground.
			Pos feet = new Pos(player.getX(), player.getY() + 0.1, player.getZ());
			String place = zones.zoneAt(player.level().dimension().identifier().toString(), feet).filter(z -> z.timed(feet)).map(z -> z.id()).orElse(null);
			clocks.computeIfAbsent(player.getUUID(), id -> new RunClock()).tick(place, player.isAlive(), server.getTickCount());
		}
	}

	void tell(ServerPlayer viewer, ServerPlayer target, int tick, PayloadSink sink) {
		tell(viewer, target.getUUID(), target.getId(), tick, sink);
	}

	/** Whoever leaves the zone is out of sight, but the viewer was told that they run. */
	void tellTheEnd(ServerPlayer viewer, int tick, PayloadSink sink) {
		Told told = last.get(viewer.getUUID());
		RunClock clock = told == null ? null : clocks.get(told.about());
		if (clock != null && clock.state() != RunClock.State.RUNNING) {
			tell(viewer, told.about(), told.run().entityId(), tick, sink);
		}
	}

	private void tell(ServerPlayer viewer, UUID about, int entity, int tick, PayloadSink sink) {
		RunClock clock = clocks.get(about);
		var now = clock == null ? new TargetRunPayload(entity, RunClock.State.NONE, 0) : new TargetRunPayload(entity, clock.state(), clock.ticks(tick));
		Told told = last.get(viewer.getUUID());
		var before = told == null ? null : told.run();
		if (before == null ? now.state() == RunClock.State.NONE
				: before.entityId() == now.entityId() && before.state() == now.state() && (now.state() != RunClock.State.RUNNING || tick % AGAIN != 0)) {
			return;
		}
		last.put(viewer.getUUID(), new Told(about, now));
		sink.send(viewer, now);
	}

	/** The viewer's client has forgotten it too. */
	void forget(ServerPlayer viewer) {
		last.remove(viewer.getUUID());
	}

	/** A player who left: their run is over. */
	void left(UUID player) {
		clocks.remove(player);
	}
}
