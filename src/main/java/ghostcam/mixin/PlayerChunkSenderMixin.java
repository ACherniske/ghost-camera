package ghostcam.mixin;

import ghostcam.server.GhostSessions;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.function.LongPredicate;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A ghost view holds no chunk tickets, so a pending chunk can unload before it is sent. Vanilla keeps
 * it pending, and a batch made only of such chunks (the ones nearest the body) sends nothing, forever.
 * For ghost viewers, unloaded chunks leave the queue; ChunkMap queues them again when they load,
 * because the view still has them. A loaded chunk still waiting for its light stays: nothing would
 * queue it again.
 */
@Mixin(PlayerChunkSender.class)
abstract class PlayerChunkSenderMixin {
	@Shadow
	@Final
	private LongSet pendingChunks;

	@Inject(method = "sendNextChunks", at = @At("HEAD"))
	private void ghostcam$dropUnloaded(ServerPlayer player, CallbackInfo ci) {
		if (!pendingChunks.isEmpty() && GhostSessions.viewFor(player).isPresent()) {
			ChunkMapAccess chunkMap = (ChunkMapAccess) player.level().getChunkSource().chunkMap;
			pendingChunks.removeIf((LongPredicate) pos -> {
				ChunkHolder holder = chunkMap.ghostcam$getVisibleChunkIfPresent(pos);
				return holder == null || holder.getTickingChunk() == null;
			});
		}
	}
}
