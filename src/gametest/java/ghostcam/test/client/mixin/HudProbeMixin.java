package ghostcam.test.client.mixin;

import ghostcam.test.client.FrameProbe;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class HudProbeMixin {
	@Inject(method = "extractItemHotbar", at = @At("HEAD"))
	private void countHotbar(CallbackInfo ci) {
		FrameProbe.hotbars++;
	}

	@Inject(method = "extractVignette", at = @At("HEAD"))
	private void countVignette(CallbackInfo ci) {
		FrameProbe.vignettes++;
	}
}
