package ghostcam.client.mixin;

import ghostcam.client.camera.CameraRig;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the body's hotbar, bars (with the locator bar) and overlays while the camera is on. */
@Mixin(Hud.class)
abstract class HudMixin {
	@Inject(method = {"extractHotbarAndDecorations", "extractCameraOverlays"}, at = @At("HEAD"), cancellable = true)
	private void ghostcam$hideBodyHud(CallbackInfo ci) {
		if (CameraRig.get().active()) {
			ci.cancel();
		}
	}
}
