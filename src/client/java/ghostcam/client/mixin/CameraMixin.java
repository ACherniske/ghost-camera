package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.effect.MobEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Takes the picture from the rig while it is on. */
@Mixin(Camera.class)
abstract class CameraMixin {
	@Shadow
	private boolean detached;

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	//? if >=26 {
	@Inject(method = "update", at = @At("HEAD"))
	//?} else
	//@Inject(method = "setup", at = @At("HEAD"))
	private void ghostcam$frame(CallbackInfo ci) {
		CameraRig.get().frame(Minecraft.getInstance().getDeltaTracker());
	}

	/** Minecraft eases towards the camera entity's eye height. Kept at the body's, so the view does not rise from the feet afterwards. */
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getEyeHeight()F"))
	private float ghostcam$keepBodyEyeHeight(float eyeHeight) {
		//? if <26 {
		/*// Given to another, the camera still has the one before until the next frame.
		var next = Minecraft.getInstance().getCameraEntity();
		if (!CameraRig.get().active() && next != null) {
			return next.getEyeHeight();
		}
		*///?}
		var body = Minecraft.getInstance().player;
		return CameraRig.get().active() && body != null ? body.getEyeHeight() : eyeHeight;
	}

	//? if >=26 {
	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	//?} else
	//@Inject(method = "setup", at = @At("TAIL"))
	private void ghostcam$placeAtRig(CallbackInfo ci) {
		CameraRig rig = CameraRig.get();
		if (rig.active()) {
			var pose = rig.picture();
			setRotation(pose.yaw(), pose.pitch());
			setPosition(pose.pos().x(), pose.pos().y(), pose.pos().z());
			detached = false;
		}
	}

	//? if >=26 {
	/** Water still narrows it, as it does the player's own. */
	@ModifyArg(method = "calculateFov", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;modifyFovBasedOnDeathOrFluid(FF)F"), index = 1)
	private float ghostcam$fovOfTheShot(float fov) {
		CameraRig rig = CameraRig.get();
		return rig.hasOwnFov() ? (float) rig.pictureFov() : fov;
	}

	/** Blindness and darkness also take the sky. The camera's own entity has no effects. */
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void ghostcam$skyOfTheTarget(CallbackInfo ci, @Local(argsOnly = true) CameraRenderState state) {
		CameraRig.get().sight().ifPresent(e -> state.entityRenderState.doesMobEffectBlockSky = e.hasEffect(MobEffects.BLINDNESS) || e.hasEffect(MobEffects.DARKNESS));
	}
	//?}

	//? if >=26.2 {
	/** Inside a solid block Minecraft hides all terrain, except for a spectator. */
	@ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"))
	private boolean ghostcam$seeFromInsideBlocks(boolean spectator) {
		return spectator || CameraRig.get().active();
	}
	//?}
}
