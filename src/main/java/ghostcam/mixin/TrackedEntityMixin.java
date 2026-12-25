package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.server.GhostSession;
import ghostcam.server.GhostSessions;
import java.util.Optional;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla sends an entity to a player whose body is in range of it and whose view tracks its chunk.
 * For a ghost viewer the camera stands in for the body, the range is the radius their client was sent,
 * and only the zone's own chunks count: entities in the ring around the zone are not sent (owner's
 * ruling), though its terrain is. Players in the zone, and what they ride, are sent at any distance, so that
 * the viewer can follow them (owner's ruling). The viewer's own vehicle and passengers are always kept (owner's
 * ruling): removing the vehicle would dismount the body on the client while the server keeps it riding.
 */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
abstract class TrackedEntityMixin {
	@Shadow
	@Final
	private Entity entity;

	/** The session whose rules apply to this entity for this viewer: none for non-viewers and their own mount. */
	private Optional<GhostSession> ghostcam$rules(ServerPlayer player) {
		if (ghostcam$ridesWith(player)) {
			return Optional.empty();
		}
		return GhostSessions.sessionFor(player);
	}

	private boolean ghostcam$ridesWith(ServerPlayer player) {
		return entity.hasIndirectPassenger(player) || player.hasIndirectPassenger(entity);
	}

	@WrapOperation(method = "updatePlayer", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;position()Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 ghostcam$cameraPosition(ServerPlayer player, Operation<Vec3> original) {
		Optional<GhostSession> session = ghostcam$rules(player);
		if (session.isEmpty()) {
			return original.call(player);
		}
		// At no distance, so in range. Whether it is in the zone is asked below.
		return entity.getSelfAndPassengers().anyMatch(Player.class::isInstance) ? entity.position() : session.get().camera();
	}

	@WrapOperation(method = "updatePlayer", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ChunkMap;getPlayerViewDistance(Lnet/minecraft/server/level/ServerPlayer;)I"))
	private int ghostcam$sentRadius(ChunkMap chunkMap, ServerPlayer player, Operation<Integer> original) {
		Optional<GhostSession> session = ghostcam$rules(player);
		return session.isPresent() ? session.get().sentRadius() : original.call(chunkMap, player);
	}

	/** Zone chunks only; the viewer's own mount is kept although its chunk (the body's) is not in the view. */
	@WrapOperation(method = "updatePlayer", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ChunkMap;isChunkTracked(Lnet/minecraft/server/level/ServerPlayer;II)Z"))
	private boolean ghostcam$zoneChunksOnly(ChunkMap chunkMap, ServerPlayer player, int chunkX, int chunkZ,
			Operation<Boolean> original) {
		if (GhostSessions.sessionFor(player).isPresent() && ghostcam$ridesWith(player)) {
			return true;
		}
		Optional<GhostSession> session = ghostcam$rules(player);
		if (session.isPresent() && !session.get().view().isInViewDistance(chunkX, chunkZ)) {
			return false;
		}
		return original.call(chunkMap, player, chunkX, chunkZ);
	}
}
