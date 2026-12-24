package ghostcam.client.mixin;

import ghostcam.client.camera.CameraRig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leaving the world, respawning, changing dimension and spectating all give the camera to another entity. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Inject(method = "setCameraEntity", at = @At("HEAD"))
	private void ghostcam$cameraTaken(Entity cameraEntity, CallbackInfo ci) {
		CameraRig.get().cameraGivenTo(cameraEntity);
	}
}
