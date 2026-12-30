package ghostcam.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.Finish;
import ghostcam.client.ui.CameraHud;
import ghostcam.client.ui.PlayerInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the camera is on, its own HUD takes the place of the body's hotbar, bars (with the locator bar), effects, crosshair and overlays. */
@Mixin(Hud.class)
abstract class HudMixin {
	@Inject(method = {"extractCameraOverlays", "extractCrosshair", "extractEffects"}, at = @At("HEAD"), cancellable = true)
	private void ghostcam$hideBodyHud(CallbackInfo ci) {
		if (CameraRig.get().active()) {
			ci.cancel();
		}
	}

	@Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"), cancellable = true)
	private void ghostcam$cameraHud(CallbackInfo ci, @Local(argsOnly = true) GuiGraphicsExtractor graphics) {
		if (CameraRig.get().active()) {
			var time = Minecraft.getInstance().getDeltaTracker();
			Finish.get().extract(graphics, time.getGameTimeDeltaPartialTick(false));
			PlayerInfo.get().extract(graphics, time);
			CameraHud.get().extract(graphics);
			ci.cancel();
		}
	}
}
