package ghostcam.test.client.mixin;

import ghostcam.test.client.FrameProbe;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
abstract class FireProbeMixin {
	@Inject(method = "submitFire", at = @At("HEAD"))
	private static void noteFire(CallbackInfo ci) {
		FrameProbe.fireDrawn = true;
	}
}
