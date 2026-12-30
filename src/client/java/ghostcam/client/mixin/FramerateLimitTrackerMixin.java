package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.mojang.blaze3d.platform.FramerateLimitTracker.FramerateThrottleReason;
import ghostcam.client.camera.CameraRig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The camera films on its own, so no input is no reason to draw fewer pictures. */
@Mixin(FramerateLimitTracker.class)
abstract class FramerateLimitTrackerMixin {
	@ModifyReturnValue(method = "getThrottleReason", at = @At("RETURN"))
	private FramerateThrottleReason ghostcam$keepFilming(FramerateThrottleReason reason) {
		boolean away = reason == FramerateThrottleReason.SHORT_AFK || reason == FramerateThrottleReason.LONG_AFK;
		return away && CameraRig.get().active() ? FramerateThrottleReason.NONE : reason;
	}
}
