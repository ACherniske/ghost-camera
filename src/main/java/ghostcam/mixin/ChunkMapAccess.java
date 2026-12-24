package ghostcam.mixin;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Calls ChunkMap's private chunk-view methods. */
@Mixin(ChunkMap.class)
public interface ChunkMapAccess {
	/** Sends the chunks next has and previous lacked, forgets the rest, and stores next on the player. */
	@Invoker("applyChunkTrackingView")
	void ghostcam$applyChunkTrackingView(ServerPlayer player, ChunkTrackingView next);

	/** The chunk's holder, whether or not the chunk is ready to be sent; null when it is not loaded. */
	@Invoker("getVisibleChunkIfPresent")
	ChunkHolder ghostcam$getVisibleChunkIfPresent(long chunk);

	/** Vanilla's per-player view update (goes through {@link ChunkMapMixin}). */
	@Invoker("updateChunkTracking")
	void ghostcam$updateChunkTracking(ServerPlayer player);
}
