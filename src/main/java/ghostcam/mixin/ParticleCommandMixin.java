package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.server.GhostSessions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.commands.ParticleCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * /particle counts the players it reached, and command blocks can read that count: for a ghost viewer
 * it stays what their body would give, although the particles go by the camera. Not done in
 * ServerLevel.sendParticles itself: sculk sensors resend their particle until that reports it sent.
 */
@Mixin(ParticleCommand.class)
abstract class ParticleCommandMixin {
	@WrapOperation(method = "sendParticles", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerLevel;sendParticles(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/particles/ParticleOptions;ZZDDDIDDDD)Z"))
	private static boolean ghostcam$countBody(ServerLevel level, ServerPlayer player, ParticleOptions particle, boolean force,
			boolean alwaysShow, double x, double y, double z, int count, double xDist, double yDist, double zDist, double speed,
			Operation<Boolean> original) {
		boolean sent = original.call(level, player, particle, force, alwaysShow, x, y, z, count, xDist, yDist, zDist, speed);
		if (GhostSessions.sessionFor(player).isEmpty()) {
			return sent;
		}
		// Vanilla's own check in ServerLevel.sendParticles, from the body.
		return player.level() == level && player.blockPosition().closerToCenterThan(new Vec3(x, y, z), force ? 512.0 : 32.0);
	}
}
