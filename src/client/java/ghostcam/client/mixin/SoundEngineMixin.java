package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.Camera;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Through a player's ears, sounds are as near as they are to that player. The direction stays the picture's. */
@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
	@WrapOperation(method = "updateSource", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;position()Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 ghostcam$listenAtTheTarget(Camera camera, Operation<Vec3> original) {
		return CameraRig.get().ears().orElseGet(() -> original.call(camera));
	}
}
