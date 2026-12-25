package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	/** The body's third-person setting says nothing about the hands of a target. Without a target there are none to draw. */
	@ModifyExpressionValue(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
	private boolean ghostcam$drawTargetHands(boolean firstPerson) {
		return firstPerson || CameraRig.get().active();
	}
}
