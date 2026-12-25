package ghostcam.server;

import ghostcam.core.rules.Permissions;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.net.ZoneListPayload;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;

/** Tells players' clients which zones they may view: on join, and after every change to the zones or the config. */
public final class ZoneBroadcast {
	private ZoneBroadcast() {
	}

	public static void sendTo(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		GhostSessions sessions = GhostSessions.get(server);
		ServerConfig config = sessions.config();
		boolean admin = Commands.LEVEL_GAMEMASTERS.check(player.permissions());
		List<ZoneInfo> zones = !config.enabled() ? List.of() : ZoneStore.get(server).registry().all().stream()
				.filter(zone -> admin || Permissions.canEdit(player.getUUID(), zone) || Permissions.canView(player.getUUID(), zone, config))
				.map(zone -> admin || Permissions.canEdit(player.getUUID(), zone) ? ZoneInfo.forEditor(zone, id -> name(server, id)) : ZoneInfo.of(zone))
				.toList();
		sessions.send(player, new ZoneListPayload(zones));
	}

	/** As the server last knew it; nothing is looked up on the internet. */
	private static String name(MinecraftServer server, UUID id) {
		ServerPlayer online = server.getPlayerList().getPlayer(id);
		return online != null ? online.getGameProfile().name()
				: server.services().nameToIdCache().get(id).map(NameAndId::name).orElseGet(() -> id.toString().substring(0, 8));
	}

	public static void sendToAll(MinecraftServer server) {
		server.getPlayerList().getPlayers().forEach(ZoneBroadcast::sendTo);
	}
}
