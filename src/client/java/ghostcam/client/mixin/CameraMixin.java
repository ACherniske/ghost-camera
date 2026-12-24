package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Takes the picture from the rig while it is on. */
@Mixin(Camera.class)
abstract class CameraMixin {
	private static final double TICKS_PER_SECOND = 20;

	@Shadow
	private boolean detached;

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Inject(method = "update", at = @At("HEAD"))
	private void ghostcam$frame(DeltaTracker deltaTracker, CallbackInfo ci) {
		CameraRig.get().frame(deltaTracker.getRealtimeDeltaTicks() / TICKS_PER_SECOND);
	}

	/** Minecraft eases towards the camera entity's eye height. Kept at the body's, so the view does not rise from the feet afterwards. */
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getEyeHeight()F"))
	private float ghostcam$keepBodyEyeHeight(float eyeHeight) {
		var body = Minecraft.getInstance().player;
		return CameraRig.get().active() && body != null ? body.getEyeHeight() : eyeHeight;
	}

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void ghostcam$placeAtRig(float partialTicks, CallbackInfo ci) {
		CameraRig rig = CameraRig.get();
		if (rig.active()) {
			var pose = rig.pose();
			setRotation(pose.yaw(), pose.pitch());
			setPosition(pose.pos().x(), pose.pos().y(), pose.pos().z());
			detached = false;
		}
	}

	/** Inside a solid block Minecraft hides all terrain, except for a spectator. */
	@ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"))
	private boolean ghostcam$seeFromInsideBlocks(boolean spectator) {
		return spectator || CameraRig.get().active();
	}
}
