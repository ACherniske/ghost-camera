package ghostcam.client.mixin;

//? if <26
//import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.Finish;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
//? if >=26
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** In first person darkness and night vision are the followed player's. In other shots no darkness, as a warden near the body gives it, comes into the picture. The director lifts dark places a little. */
@Mixin(LightmapRenderStateExtractor.class)
abstract class LightmapRenderStateExtractorMixin {
	@WrapOperation(method = {"extract", "updateLightTexture"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getEffectBlendFactor(Lnet/minecraft/core/Holder;F)F"))
	private float ghostcam$darknessOfTheTarget(LocalPlayer body, Holder<MobEffect> effect, float partialTicks, Operation<Float> original) {
		return CameraRig.get().sight().map(e -> e.getEffectBlendFactor(effect, partialTicks)).orElseGet(() -> CameraRig.get().active() ? 0 : original.call(body, effect, partialTicks));
	}

	@WrapOperation(method = {"extract", "updateLightTexture"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private boolean ghostcam$effectsOfTheTarget(LocalPlayer body, Holder<MobEffect> effect, Operation<Boolean> original) {
		return CameraRig.get().sight().map(e -> e.hasEffect(effect)).orElseGet(() -> original.call(body, effect));
	}

	@ModifyArg(method = {"extract", "updateLightTexture"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LightmapRenderStateExtractor;calculateDarknessScale(Lnet/minecraft/world/entity/LivingEntity;FF)F"))
	private LivingEntity ghostcam$pulseOfTheTarget(LivingEntity body) {
		return CameraRig.get().sight().orElse(body);
	}

	@ModifyArg(method = {"extract", "updateLightTexture"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/GameRenderer;nightVisionScale(Lnet/minecraft/world/entity/LivingEntity;F)F"))
	private LivingEntity ghostcam$nightVisionOfTheTarget(LivingEntity body) {
		return CameraRig.get().sight().orElse(body);
	}

	//? if >=26 {
	@Inject(method = {"extract", "updateLightTexture"}, at = @At("RETURN"))
	private void ghostcam$liftTheDark(LightmapRenderState state, float partialTicks, CallbackInfo info) {
		float lift = Finish.get().lift();
		if (lift > 0 && state.needsUpdate) {
			state.ambientColor = state.ambientColor.max(new Vector3f(lift), new Vector3f());
		}
	}
	//?} else {
	/*@ModifyExpressionValue(method = {"extract", "updateLightTexture"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/dimension/DimensionType;ambientLight()F"))
	private float ghostcam$liftTheDark(float ambient) {
		return Math.max(ambient, Finish.get().lift());
	}
	*///?}
}
