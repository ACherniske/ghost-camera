package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.Finish;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	@Shadow
	@Final
	private List<Identifier> requestedPostEffects;

	/** The look of the director's picture, below all texts. */
	@Inject(method = "update", at = @At("TAIL"))
	private void ghostcam$look(DeltaTracker deltaTracker, CallbackInfo ci) {
		Finish.get().effect().ifPresent(requestedPostEffects::add);
	}

	/** The body's third-person setting says nothing about the hands of a target. Without a target there are none to draw. */
	@ModifyExpressionValue(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
	private boolean ghostcam$drawTargetHands(boolean firstPerson) {
		return firstPerson || CameraRig.get().active();
	}

	/** Nor does the body's game mode: Minecraft draws no hands for a spectator. */
	@ModifyExpressionValue(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;getPlayerMode()Lnet/minecraft/world/level/GameType;"))
	private GameType ghostcam$drawForSpectators(GameType mode) {
		return CameraRig.get().active() ? GameType.SURVIVAL : mode;
	}
}
