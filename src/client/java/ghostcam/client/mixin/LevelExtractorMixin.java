package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** With the camera on, the own body is drawn like any other, and nothing the body sees or holds is. */
@Mixin(LevelExtractor.class)
abstract class LevelExtractorMixin {
	/** Minecraft skips the own body here unless it is the camera. */
	@ModifyExpressionValue(method = "extractVisibleEntities", at = @At(value = "CONSTANT", args = "classValue=net/minecraft/client/player/LocalPlayer"))
	private boolean ghostcam$drawOwnBody(boolean isOwnBody) {
		return isOwnBody && !CameraRig.get().active();
	}

	/** Leaves out hands, water, fire and block overlays, and the nausea and portal swirl. */
	@Inject(method = "extractPlayerState", at = @At("HEAD"), cancellable = true)
	private void ghostcam$noBodyView(Camera camera, DeltaTracker deltaTracker, float worldPartialTicks, PlayerRenderState state, CallbackInfo ci) {
		if (CameraRig.get().active()) {
			state.reset();
			// Glowing outlines are only drawn when there is a player.
			state.hasPlayer = true;
			// reset() keeps these from the last frame.
			state.nauseaEffectIntensity = 0;
			state.portalEffectIntensity = 0;
			ci.cancel();
		}
	}
}
