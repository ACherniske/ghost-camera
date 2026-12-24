package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import ghostcam.server.GhostSession;
import ghostcam.server.GhostSessions;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Particles, explosions and block-breaking progress go to players near them; for a ghost viewer the
 * camera stands in for the body. Breaking progress is also sent for every chunk the client keeps, or a
 * camera cut could miss its end and leave the cracks behind. Only who is sent the packet changes, never what happens in the world.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
	@WrapOperation(method = "sendParticles(Lnet/minecraft/server/level/ServerPlayer;ZDDDLnet/minecraft/network/protocol/Packet;)Z",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;blockPosition()Lnet/minecraft/core/BlockPos;"))
	private BlockPos ghostcam$particlesFromCamera(ServerPlayer player, Operation<BlockPos> original) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		return session.isPresent() ? BlockPos.containing(session.get().camera()) : original.call(player);
	}

	/** Near the camera or the body: the packet also carries the body's knockback, which must still arrive. */
	@WrapOperation(method = "explode", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"))
	private double ghostcam$explosionNearCameraOrBody(ServerPlayer player, Vec3 center, Operation<Double> original) {
		double fromBody = original.call(player, center);
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		return session.isPresent() ? Math.min(fromBody, session.get().camera().distanceToSqr(center)) : fromBody;
	}

	@WrapOperation(method = "destroyBlockProgress", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getX()D"))
	private double ghostcam$breakingFromCameraX(ServerPlayer player, Operation<Double> original,
			@Local(argsOnly = true) BlockPos pos) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		if (session.isEmpty()) {
			return original.call(player);
		}
		return session.get().holds(pos) ? pos.getX() : session.get().camera().x;
	}

	@WrapOperation(method = "destroyBlockProgress", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getY()D"))
	private double ghostcam$breakingFromCameraY(ServerPlayer player, Operation<Double> original,
			@Local(argsOnly = true) BlockPos pos) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		if (session.isEmpty()) {
			return original.call(player);
		}
		return session.get().holds(pos) ? pos.getY() : session.get().camera().y;
	}

	@WrapOperation(method = "destroyBlockProgress", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getZ()D"))
	private double ghostcam$breakingFromCameraZ(ServerPlayer player, Operation<Double> original,
			@Local(argsOnly = true) BlockPos pos) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		if (session.isEmpty()) {
			return original.call(player);
		}
		return session.get().holds(pos) ? pos.getZ() : session.get().camera().z;
	}
}
