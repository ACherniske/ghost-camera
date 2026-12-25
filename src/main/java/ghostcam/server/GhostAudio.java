package ghostcam.server;

import java.util.List;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerPlayer;

/** Lets a viewer hear what the followed player hears. Only packets to viewers change, never what happens in the world. */
public final class GhostAudio {
	/** Whether the sounds sent now go to everyone near them, by where they listen from. Only used on the server thread. */
	private static boolean broadcasting;
	private static boolean sharing;

	private GhostAudio() {
	}

	public static boolean isSound(Packet<?> packet) {
		return packet instanceof ClientboundSoundPacket || packet instanceof ClientboundSoundEntityPacket || packet instanceof ClientboundStopSoundPacket;
	}

	public static void broadcasting(boolean now) {
		broadcasting = now;
	}

	/** A sound is about to be sent to a player alone: their listeners get it too. False if the player must not get it. */
	public static boolean sentTo(ServerPlayer player, Packet<?> packet) {
		var server = player.level().getServer();
		if (sharing || broadcasting || !server.isSameThread() || !GhostSessions.anyActive(server)) {
			return true;
		}
		List<ServerPlayer> viewers = GhostSessions.get(server).viewersHearing(player);
		if (!viewers.isEmpty()) {
			sharing = true;
			try {
				viewers.forEach(viewer -> viewer.connection.send(packet));
			} finally {
				sharing = false;
			}
		}
		// Someone who hears through another's ears does not hear the own ones. What was started before must still stop.
		return packet instanceof ClientboundStopSoundPacket || GhostSessions.sessionFor(player).flatMap(GhostSession::runner).isEmpty();
	}
}
