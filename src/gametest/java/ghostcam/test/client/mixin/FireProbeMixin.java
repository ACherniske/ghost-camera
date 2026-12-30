package ghostcam.test.client.mixin;

import ghostcam.test.client.FrameProbe;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
abstract class FireProbeMixin {
	@Inject(method = {"submitFire", "renderFire"}, at = @At("HEAD"))
	private static void noteFire(CallbackInfo ci) {
		FrameProbe.fireDrawn = true;
		//? if <26.3
		//FrameProbe.bodyOverlay = true;
	}

	//? if <26.3 {
	/*@Inject(method = {"submitWater", "renderWater"}, at = @At("HEAD"))
	private static void noteWater(CallbackInfo ci) {
		FrameProbe.bodyOverlay = true;
	}
	*///?}
}
