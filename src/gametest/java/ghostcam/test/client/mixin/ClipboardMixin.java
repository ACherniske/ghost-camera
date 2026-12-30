package ghostcam.test.client.mixin;

import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The tests leave the clipboard of the computer alone. */
@Mixin(KeyboardHandler.class)
abstract class ClipboardMixin {
	@Unique
	private String ghostcam$clipboard = "";

	@Inject(method = "getClipboard", at = @At("HEAD"), cancellable = true)
	private void ghostcam$get(CallbackInfoReturnable<String> info) {
		info.setReturnValue(ghostcam$clipboard);
	}

	@Inject(method = "setClipboard", at = @At("HEAD"), cancellable = true)
	private void ghostcam$set(String text, CallbackInfo info) {
		ghostcam$clipboard = text;
		info.cancel();
	}
}
