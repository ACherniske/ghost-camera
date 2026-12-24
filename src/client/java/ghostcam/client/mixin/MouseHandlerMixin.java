package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.ScrollWheelHandler;
import net.minecraft.client.player.LocalPlayer;
import org.joml.Vector2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The mouse turns the camera while it is on, and the wheel sets its speed. */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	@WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void ghostcam$turnCamera(LocalPlayer body, double x, double y, Operation<Void> original) {
		CameraRig rig = CameraRig.get();
		if (rig.active()) {
			rig.turn(x, y);
		} else {
			original.call(body, x, y);
		}
	}

	/** Minecraft does nothing more with a wheel that has not moved a full notch. */
	@WrapOperation(method = "onScroll", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ScrollWheelHandler;onMouseScroll(DD)Lorg/joml/Vector2i;"))
	private Vector2i ghostcam$changeSpeed(ScrollWheelHandler handler, double x, double y, Operation<Vector2i> original) {
		Vector2i notches = original.call(handler, x, y);
		CameraRig rig = CameraRig.get();
		if (!rig.active()) {
			return notches;
		}
		rig.changeSpeed(notches.y == 0 ? -notches.x : notches.y);
		return new Vector2i();
	}
}
