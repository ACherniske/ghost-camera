package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.client.body.BodyGuard;
import ghostcam.client.camera.BodyInput;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands the camera and the keys between the body and the rig. */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Shadow
	@Final
	public Options options;

	/** Leaving the world, respawning, changing dimension and spectating all give the camera to another entity. */
	@Inject(method = "setCameraEntity", at = @At("HEAD"))
	private void ghostcam$cameraTaken(Entity cameraEntity, CallbackInfo ci) {
		CameraRig.get().cameraGivenTo(cameraEntity);
		if (cameraEntity == null) {
			BodyGuard.forget();
		}
	}

	@Inject(method = "handleKeybinds", at = @At("HEAD"))
	private void ghostcam$ignoreBodyKeys(CallbackInfo ci) {
		if (CameraRig.get().active()) {
			BodyInput.ignorePresses(options);
		}
	}

	/** From here on it is only attack, use and pick, which also act while held. */
	@Inject(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 0), cancellable = true)
	private void ghostcam$noAttackOrUse(CallbackInfo ci) {
		if (CameraRig.get().active()) {
			ci.cancel();
		}
	}

	//? if >=26 {
	/** Else blocks near the camera are outlined as if they could be mined, and the own body can be hit. */
	@ModifyExpressionValue(method = "pick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;raycastHitResult(FLnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/HitResult;"))
	private HitResult ghostcam$targetNothing(HitResult hit) {
		if (!CameraRig.get().active()) {
			return hit;
		}
		var at = hit.getLocation();
		return BlockHitResult.miss(at, Direction.UP, BlockPos.containing(at));
	}
	//?}

	/** Torches, fire and lava smoke and sound only near this spot. */
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;animateTick(III)V"))
	private void ghostcam$animateNearCamera(ClientLevel level, int x, int y, int z, Operation<Void> animate) {
		CameraRig rig = CameraRig.get();
		if (rig.active()) {
			BlockPos camera = rig.blockPos();
			animate.call(level, camera.getX(), camera.getY(), camera.getZ());
		} else {
			animate.call(level, x, y, z);
		}
	}
}
