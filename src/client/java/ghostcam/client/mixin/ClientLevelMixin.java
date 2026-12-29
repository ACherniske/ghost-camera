package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.client.body.BodyGuard;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No physics for a held body, nor for what carries it; and mobs die where the camera is. */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
	@Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
	private void ghostcam$holdBody(Entity entity, CallbackInfo ci) {
		var body = Minecraft.getInstance().player;
		if (body != null && entity == body.getRootVehicle() && BodyGuard.held()) {
			//? if <26.3
			//((ghostcam.client.body.HeldBefore263) body).ghostcam$tickHeld();
			ci.cancel();
		}
	}

	/** Only mobs near the player fall over when they die. */
	@ModifyExpressionValue(method = "shouldTickDeath", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;chunkPosition()Lnet/minecraft/world/level/ChunkPos;"))
	private ChunkPos ghostcam$dieNearCamera(ChunkPos body) {
		CameraRig rig = CameraRig.get();
		return rig.active() ? ChunkPos.containing(rig.blockPos()) : body;
	}
}
