package ghostcam.client.mixin;

//? if <26.3 {
/*import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^* With the camera on, nothing covers the picture because of where the body is: no block, water, flames or totem. In first person there are the flames of the target. ^/
@Mixin(ScreenEffectRenderer.class)
abstract class ScreenEffectsBefore263Mixin {
	@ModifyExpressionValue(method = {"submit", "renderScreenEffect"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;getViewBlockingState(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/level/block/state/BlockState;"))
	private @Nullable BlockState ghostcam$noBlock(@Nullable BlockState block) {
		return CameraRig.get().active() ? null : block;
	}

	@ModifyExpressionValue(method = {"submit", "renderScreenEffect"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"))
	private boolean ghostcam$forSpectators(boolean spectator) {
		return spectator && !CameraRig.get().active();
	}

	@ModifyExpressionValue(method = {"submit", "renderScreenEffect"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean ghostcam$noWater(boolean water) {
		return water && !CameraRig.get().active();
	}

	@ModifyExpressionValue(method = {"submit", "renderScreenEffect"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isOnFire()Z"))
	private boolean ghostcam$fireOfTheTarget(boolean fire) {
		return CameraRig.get().active() ? CameraRig.get().inBurningHead() : fire;
	}

	@Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true)
	private void ghostcam$noTotem(CallbackInfo ci) {
		if (CameraRig.get().active()) {
			ci.cancel();
		}
	}
}
*///?}
