package ghostcam.server;

import net.minecraft.server.level.ServerPlayer;

/** Added to ChunkMap by ChunkMapMixin: cast {@code level.getChunkSource().chunkMap} to it. */
public interface GhostChunkMap {
	/**
	 * Re-decides which entities the player is sent, as vanilla does when a body moves. Needed whenever
	 * a ghost session starts, its camera moves, or it ends, since none of those move the body.
	 */
	void ghostcam$refreshEntities(ServerPlayer player);
}
