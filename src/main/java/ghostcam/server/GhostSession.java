package ghostcam.server;

import ghostcam.core.view.ChunkPlan;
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
 * @param sentRadius the radius last sent in the chunk-cache radius packet
 */
public record GhostSession(ServerPlayer player, String zoneId, ResourceKey<Level> dimension, Vec3 camera, ChunkPlan plan,
		GhostChunkView view, int sentRadius) {
	/** Whether the viewer's client keeps the block's chunk, wherever in the view the camera is. */
	public boolean holds(BlockPos pos) {
		return view.contains(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()), true);
	}

	/**
	 * Whether a broadcast changes something that lasts (a chest lid, a jukebox's song) in a chunk the
	 * client keeps. Such a packet is sent at any distance: the camera can cut away between the start and
	 * the stop, and the chunk is not sent again when it cuts back.
	 */
	public boolean mustHear(Packet<?> packet) {
		return switch (packet) {
			case ClientboundBlockEventPacket event -> holds(event.getPos());
			case ClientboundLevelEventPacket event -> (event.getType() == LevelEvent.SOUND_PLAY_JUKEBOX_SONG
					|| event.getType() == LevelEvent.SOUND_STOP_JUKEBOX_SONG) && holds(event.getPos());
			default -> false;
		};
	}
}
