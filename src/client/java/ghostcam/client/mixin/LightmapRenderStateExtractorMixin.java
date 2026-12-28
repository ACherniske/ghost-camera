package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.Finish;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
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

/** In first person darkness and night vision are the followed player's. The director lifts dark places a little. */
@Mixin(LightmapRenderStateExtractor.class)
abstract class LightmapRenderStateExtractorMixin {
	@WrapOperation(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getEffectBlendFactor(Lnet/minecraft/core/Holder;F)F"))
	private float ghostcam$darknessOfTheTarget(LocalPlayer body, Holder<MobEffect> effect, float partialTicks, Operation<Float> original) {
		return CameraRig.get().sight().map(e -> e.getEffectBlendFactor(effect, partialTicks)).orElseGet(() -> original.call(body, effect, partialTicks));
	}

	@WrapOperation(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private boolean ghostcam$effectsOfTheTarget(LocalPlayer body, Holder<MobEffect> effect, Operation<Boolean> original) {
		return CameraRig.get().sight().map(e -> e.hasEffect(effect)).orElseGet(() -> original.call(body, effect));
	}

	@ModifyArg(method = "extract", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LightmapRenderStateExtractor;calculateDarknessScale(Lnet/minecraft/world/entity/LivingEntity;FF)F"))
	private LivingEntity ghostcam$pulseOfTheTarget(LivingEntity body) {
		return CameraRig.get().sight().orElse(body);
	}

	@ModifyArg(method = "extract", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/GameRenderer;nightVisionScale(Lnet/minecraft/world/entity/LivingEntity;F)F"))
	private LivingEntity ghostcam$nightVisionOfTheTarget(LivingEntity body) {
		return CameraRig.get().sight().orElse(body);
	}

	@Inject(method = "extract", at = @At("RETURN"))
	private void ghostcam$liftTheDark(LightmapRenderState state, float partialTicks, CallbackInfo info) {
		float lift = Finish.get().lift();
		if (lift > 0 && state.needsUpdate) {
			state.ambientColor = state.ambientColor.max(new Vector3f(lift), new Vector3f());
		}
	}
}
