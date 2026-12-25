package ghostcam.server;

import ghostcam.GhostCam;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.net.ZoneEditPayload;
import ghostcam.net.ZoneEditResultPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Does what the clients' zone editors ask for. */
public final class ZoneEditing {
	/** Every edit tells all players about their zones again, so nobody may ask without end. */
	private static final int MOST_AT_ONCE = 10;
	private static final int TICKS_FOR_THEM = 20;

	private record Asked(int since, int edits) {
	}

	private final Map<UUID, Asked> asked = new HashMap<>();

	/** On the server thread. */
	void edit(ServerPlayer player, ZoneEditPayload payload) {
		MinecraftServer server = player.level().getServer();
		GhostSessions sessions = GhostSessions.get(server);
		sessions.send(player, new ZoneEditResultPayload(refusal(server, sessions, player, payload.edit())));
	}

	void forget(UUID player) {
		asked.remove(player);
	}

	private Optional<String> refusal(MinecraftServer server, GhostSessions sessions, ServerPlayer player, ZoneEdit edit) {
		if (tooMany(player.getUUID(), server.getTickCount())) {
			return Optional.of("too fast");
		}
		// The client says which dimension it means, but can only mark boxes in its own.
		if (edit instanceof ZoneEdit.Create create && !create.dimension().equals(player.level().dimension().identifier().toString())) {
			return Optional.of("other dimension");
		}
		if (edit instanceof ZoneEdit.AddPlayer add && server.getPlayerList().getPlayer(add.player()) == null) {
			return Optional.of("not online");
		}
		ZoneStore store = ZoneStore.get(server);
		boolean admin = Commands.LEVEL_GAMEMASTERS.check(player.permissions());
		return switch (ZoneEdits.apply(store.registry(), sessions.config(), player.getUUID(), admin, edit)) {
			case ZoneEdits.Result.Rejected(String reason) -> Optional.of(reason);
			case ZoneEdits.Result.Ok(Zone zone) -> {
				GhostCam.LOGGER.info("{} changed zone {}: {}", player.getPlainTextName(), zone.id(), edit.getClass().getSimpleName());
				store.setDirty();
				if (edit instanceof ZoneEdit.Delete) {
					sessions.endZone(zone.id(), "zone removed");
				} else {
					sessions.recheck();
				}
				ZoneBroadcast.sendToAll(server);
				yield Optional.empty();
			}
		};
	}

	private boolean tooMany(UUID player, int tick) {
		Asked before = asked.get(player);
		Asked now = before == null || tick - before.since() >= TICKS_FOR_THEM ? new Asked(tick, 1) : new Asked(before.since(), before.edits() + 1);
		asked.put(player, now);
		return now.edits() > MOST_AT_ONCE;
	}
}
