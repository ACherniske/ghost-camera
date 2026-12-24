package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.server.GhostSession;
import ghostcam.server.GhostSessions;
import java.util.Optional;
import net.minecraft.server.commands.PlaySoundCommand;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * /playsound measures each player's distance itself, and plays a too-distant sound with a minimum
 * volume 2 blocks from them: for a ghost viewer both are from the camera.
 */
@Mixin(PlaySoundCommand.class)
abstract class PlaySoundCommandMixin {
	@WrapOperation(method = "playSound", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getX()D"))
	private static double ghostcam$hearFromCameraX(ServerPlayer player, Operation<Double> original) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		return session.isPresent() ? session.get().camera().x : original.call(player);
	}

	@WrapOperation(method = "playSound", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getY()D"))
	private static double ghostcam$hearFromCameraY(ServerPlayer player, Operation<Double> original) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		return session.isPresent() ? session.get().camera().y : original.call(player);
	}

	@WrapOperation(method = "playSound", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getZ()D"))
	private static double ghostcam$hearFromCameraZ(ServerPlayer player, Operation<Double> original) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		return session.isPresent() ? session.get().camera().z : original.call(player);
	}
}
