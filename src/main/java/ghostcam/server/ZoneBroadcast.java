package ghostcam.server;

import ghostcam.core.rules.Permissions;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.net.ZoneListPayload;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Tells players' clients which zones they may view: on join, and after every change to the zones or the config. */
public final class ZoneBroadcast {
	private ZoneBroadcast() {
	}

	public static void sendTo(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		GhostSessions sessions = GhostSessions.get(server);
		ServerConfig config = sessions.config();
		List<ZoneInfo> zones = !config.enabled() ? List.of() : ZoneStore.get(server).registry().all().stream()
				.filter(zone -> Permissions.canView(player.getUUID(), zone, config))
				.map(ZoneInfo::of)
				.toList();
		sessions.send(player, new ZoneListPayload(zones));
	}

	public static void sendToAll(MinecraftServer server) {
		server.getPlayerList().getPlayers().forEach(ZoneBroadcast::sendTo);
	}
}
