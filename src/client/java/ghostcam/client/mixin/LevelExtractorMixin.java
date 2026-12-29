package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.AutoDirector;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** With the camera on, the own body is drawn like any other unless it spectates or the camera is inside it, and nothing the body sees or holds is. In first person only the hands of the target are drawn, and nobody the director's camera goes through. */
@Mixin(LevelExtractor.class)
abstract class LevelExtractorMixin {
	/** Minecraft skips the own body here unless it is the camera. */
	@ModifyExpressionValue(method = "extractVisibleEntities", at = @At(value = "CONSTANT", args = "classValue=net/minecraft/client/player/LocalPlayer"))
	private boolean ghostcam$drawOwnBody(boolean isOwnBody) {
		CameraRig rig = CameraRig.get();
		// Of a spectator there would only be a head, which floats where the player is.
		return isOwnBody && (!rig.active() || rig.inOwnBody() || Minecraft.getInstance().player.isSpectator());
	}

	@ModifyExpressionValue(method = "extractVisibleEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;isEntityVisible(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDDFJ)Z"))
	private boolean ghostcam$hideFirstPersonTarget(boolean visible, @Local Entity entity) {
		return visible && !CameraRig.get().inHeadOf(entity) && !AutoDirector.get().byTheLens(entity);
	}

	/** Leaves out the hands of the body, water, fire and block overlays, and the nausea and portal swirl. */
	@Inject(method = "extractPlayerState", at = @At("HEAD"), cancellable = true)
	private void ghostcam$noBodyView(Camera camera, DeltaTracker deltaTracker, float worldPartialTicks, PlayerRenderState state, CallbackInfo ci) {
		if (CameraRig.get().active()) {
			state.reset();
			// Glowing outlines are only drawn when there is a player.
			state.hasPlayer = true;
			// reset() keeps these from the last frame.
			state.nauseaEffectIntensity = 0;
			state.portalEffectIntensity = 0;
			state.isOnFire = CameraRig.get().inBurningHead();
			state.isEyeInWater = false;
			state.isUnderWater = false;
			CameraRig.get().extractHands(deltaTracker, state);
			ci.cancel();
		}
	}
}
