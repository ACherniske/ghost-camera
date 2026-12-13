package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.server.GhostChunkMap;
import ghostcam.server.GhostChunkView;
import ghostcam.server.GhostSessions;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While a player has a ghost session, their chunk view is the zone's, not the square around their
 * body: vanilla's update (run every tick and whenever the body changes chunk) is replaced. Moving
 * to or from a ghost view forgets and sends only the chunks that changed.
 */
@Mixin(ChunkMap.class)
abstract class ChunkMapMixin implements GhostChunkMap {
	/** Values are ChunkMap.TrackedEntity, a private class: reached through {@link TrackedEntityAccess}. */
	@Shadow
	@Final
	private Int2ObjectMap<?> entityMap;

	@Shadow
	private void applyChunkTrackingView(ServerPlayer player, ChunkTrackingView next) {
		throw new AssertionError();
	}

	/** Vanilla's loop in move(player) for every entity but the player's own (updatePlayer skips that one). */
	@Override
	public void ghostcam$refreshEntities(ServerPlayer player) {
		for (Object tracked : entityMap.values()) {
			((TrackedEntityAccess) tracked).ghostcam$updatePlayer(player);
		}
	}

	@Inject(method = "updateChunkTracking", at = @At("HEAD"), cancellable = true)
	private void ghostcam$useGhostView(ServerPlayer player, CallbackInfo ci) {
		Optional<GhostChunkView> ghost = GhostSessions.viewFor(player);
		if (ghost.isPresent()) {
			if (!player.getChunkTrackingView().equals(ghost.get())) {
				applyChunkTrackingView(player, ghost.get());
			}
			ci.cancel();
		}
	}

	@WrapOperation(method = "applyChunkTrackingView", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ChunkTrackingView;difference(Lnet/minecraft/server/level/ChunkTrackingView;Lnet/minecraft/server/level/ChunkTrackingView;Ljava/util/function/Consumer;Ljava/util/function/Consumer;)V"))
	private void ghostcam$changedChunksOnly(ChunkTrackingView from, ChunkTrackingView to, Consumer<ChunkPos> onEnter,
			Consumer<ChunkPos> onLeave, Operation<Void> original) {
		if (from instanceof GhostChunkView || to instanceof GhostChunkView) {
			GhostChunkView.difference(from, to, onEnter, onLeave);
		} else {
			original.call(from, to, onEnter, onLeave);
		}
	}
}
