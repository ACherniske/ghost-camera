package ghostcam.client.mixin;

import com.llamalad7.mixinextras.expression.Definition;
import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.AutoDirector;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.extract.LevelExtractor;
//? if >=26.3
import net.minecraft.client.renderer.state.level.PlayerRenderState;
//? if <26
//import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** With the camera on, the own body is drawn like any other unless it spectates or the camera is inside it, and nothing the body sees or holds is. In first person only the hands of the target are drawn, and nobody the director's camera goes through. */
@Mixin(LevelExtractor.class)
abstract class LevelExtractorMixin {
	/** Minecraft skips the own body here unless it is the camera. */
	// Not by the name as a text, which would stay as it is in the jar for 1.21.11.
	@Definition(id = "LocalPlayer", type = LocalPlayer.class)
	@Expression("? instanceof LocalPlayer")
	@ModifyExpressionValue(method = "extractVisibleEntities", at = @At("MIXINEXTRAS:EXPRESSION"))
	private boolean ghostcam$drawOwnBody(boolean isOwnBody) {
		CameraRig rig = CameraRig.get();
		// Of a spectator there would only be a head, which floats where the player is.
		return isOwnBody && (!rig.active() || rig.inOwnBody() || Minecraft.getInstance().player.isSpectator());
	}

	@ModifyExpressionValue(method = "extractVisibleEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;isEntityVisible(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDDFJ)Z"))
	private boolean ghostcam$hideFirstPersonTarget(boolean visible, @Local Entity entity) {
		return visible && !CameraRig.get().inHeadOf(entity) && !AutoDirector.get().byTheLens(entity);
	}

	//? if >=26.3 {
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
	//?}
	//? if <26.2 {
	/*/^* Inside a solid block Minecraft hides all terrain, except for a spectator. ^/
	@ModifyExpressionValue(method = {"update", "renderLevel"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"))
	private boolean ghostcam$seeFromInsideBlocks(boolean spectator) {
		return spectator || CameraRig.get().active();
	}
	*///?}

	//? if <26 {
	/*/^* Blindness and darkness also take the sky. The camera's own entity has no effects. ^/
	@com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "doesMobEffectBlockSky", at = @At("RETURN"))
	private boolean ghostcam$skyOfTheTarget(boolean blocked) {
		return CameraRig.get().sight().map(e -> e.hasEffect(MobEffects.BLINDNESS) || e.hasEffect(MobEffects.DARKNESS)).orElse(blocked);
	}
	*///?}
}
