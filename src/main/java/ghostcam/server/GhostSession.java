package ghostcam.server;

import ghostcam.core.view.ChunkPlan;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * One viewer's active ghost view.
 *
 * @param sentRadius the radius last sent in the chunk-cache radius packet
 */
public record GhostSession(ServerPlayer player, String zoneId, ResourceKey<Level> dimension, Vec3 camera, ChunkPlan plan,
		GhostChunkView view, int sentRadius) {
}
