package ghostcam.server;

import ghostcam.core.view.ChunkPlan;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.phys.Vec3;

/**
 * One viewer's active ghost view.
 *
 * @param followed the entity the client follows, if any
 * @param sentRadius the radius last sent in the chunk-cache radius packet
 */
public record GhostSession(ServerPlayer player, String zoneId, ResourceKey<Level> dimension, Vec3 camera, OptionalInt followed, ChunkPlan plan,
		GhostChunkView view, int sentRadius) {
	/** How far vanilla sends level events. */
	private static final double LEVEL_EVENT_RANGE = 64;

	/** Whether the viewer's client keeps the block's chunk, wherever in the view the camera is. */
	public boolean holds(BlockPos pos) {
		return view.contains(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()), true);
	}

	/**
	 * Whether a broadcast changes something that lasts (a chest lid, a jukebox's song) in a chunk the
	 * client keeps. Such a packet is sent at any distance: the camera can cut away between the start and
	 * the stop, and the chunk is not sent again when it cuts back. A jukebox's stop is also sent in range
	 * of the body: the song may have started before the ghost view, and would play on after it.
	 */
	public boolean mustHear(Packet<?> packet) {
		return switch (packet) {
			case ClientboundBlockEventPacket event -> holds(event.getPos());
			case ClientboundLevelEventPacket event -> switch (event.getType()) {
				case LevelEvent.SOUND_PLAY_JUKEBOX_SONG -> holds(event.getPos());
				case LevelEvent.SOUND_STOP_JUKEBOX_SONG -> holds(event.getPos()) || inBodyRange(event.getPos());
				default -> false;
			};
			default -> false;
		};
	}

	private boolean inBodyRange(BlockPos pos) {
		return player.distanceToSqr(pos.getX(), pos.getY(), pos.getZ()) < LEVEL_EVENT_RANGE * LEVEL_EVENT_RANGE;
	}
}
