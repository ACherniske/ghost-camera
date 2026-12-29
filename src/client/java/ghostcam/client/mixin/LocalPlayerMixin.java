package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.client.body.BodyGuard;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What the server is told about the body while the camera is away from it. */
@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin /*? if <26.3 {*//*implements ghostcam.client.body.HeldBefore263 *//*?}*/{
	@Shadow
	private void sendIsSprintingIfNeeded() {
		throw new AssertionError();
	}

	/** The server reports a sprint back to its player. Late, that would start it again, and so on without end. */
	//? if >=26.3 {
	@Inject(method = "sendChanges", at = @At("HEAD"))
	//?} else {
	/*@Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Input;equals(Ljava/lang/Object;)Z"))
	*///?}
	private void ghostcam$noSprintWithoutKeys(CallbackInfo ci) {
		ghostcam$endSprint();
	}

	@Unique
	private void ghostcam$endSprint() {
		LocalPlayer body = (LocalPlayer) (Object) this;
		if (CameraRig.get().active() && body.isSprinting()) {
			body.setSprinting(false);
		}
	}

	/** Minecraft sends the position only while the body is the camera. */
	@ModifyExpressionValue(method = "sendPosition", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isControlledCamera()Z"))
	private boolean ghostcam$keepSending(boolean controlled) {
		return controlled || CameraRig.get().active();
	}

	//? if >=26.3 {
	/** After the keys are sent, so the server still hears that they were let go. */
	@Inject(method = "sendChanges", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isPassenger()Z"), cancellable = true)
	private void ghostcam$noMovementWhileHeld(CallbackInfo ci) {
		if (BodyGuard.held()) {
			sendIsSprintingIfNeeded();
			BodyGuard.keepStill((LocalPlayer) (Object) this);
			ci.cancel();
		}
	}
	//?} else {
	/*@Shadow
	private net.minecraft.world.entity.player.Input lastSentInput;

	/^* So the server still hears that keys were let go. ^/
	@Override
	public void ghostcam$tickHeld() {
		LocalPlayer body = (LocalPlayer) (Object) this;
		if (!body.connection.hasClientLoaded()) {
			return;
		}
		ghostcam$endSprint();
		var keys = body.input.keyPresses;
		if (!lastSentInput.equals(keys)) {
			body.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerInputPacket(keys));
			lastSentInput = keys;
		}
		sendIsSprintingIfNeeded();
		BodyGuard.keepStill(body);
	}
	*///?}
}
