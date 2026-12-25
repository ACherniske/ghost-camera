package ghostcam.test.client.mixin;

import ghostcam.test.client.FrameProbe;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiGraphicsExtractor.class)
abstract class GuiTextProbeMixin {
	@Inject(method = "textWithBackdrop", at = @At("HEAD"))
	private void readText(Font font, Component text, int x, int y, int width, int color, CallbackInfo ci) {
		FrameProbe.texts.put(text.getString(), color);
	}
}
