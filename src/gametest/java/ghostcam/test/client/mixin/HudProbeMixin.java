package ghostcam.test.client.mixin;

import ghostcam.test.client.FrameProbe;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class HudProbeMixin {
	@Shadow
	private Component overlayMessageString;

	@Inject(method = "extractItemHotbar", at = @At("HEAD"))
	private void countHotbar(CallbackInfo ci) {
		FrameProbe.hotbars++;
	}

	//? if >=26 {
	@Inject(method = "extractRenderState", at = @At("HEAD"))
	//?} else
	//@Inject(method = "render", at = @At("HEAD"))
	private void newFrame(CallbackInfo ci) {
		FrameProbe.texts.clear();
		FrameProbe.allTexts.clear();
		FrameProbe.sprites.clear();
		FrameProbe.textures.clear();
	}

	@Inject(method = "extractCrosshair", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;nextStratum()V"))
	private void countCrosshair(CallbackInfo ci) {
		FrameProbe.crosshairs++;
	}

	@Inject(method = "extractEffects", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffectInstance;showIcon()Z"))
	private void countEffectIcon(CallbackInfo ci) {
		FrameProbe.effectIcons++;
	}

	@Inject(method = "extractVignette", at = @At("HEAD"))
	private void countVignette(CallbackInfo ci) {
		FrameProbe.vignettes++;
	}

	@Inject(method = "extractOverlayMessage", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;textWithBackdrop(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIII)V"))
	private void readOverlay(CallbackInfo ci) {
		FrameProbe.overlayText = overlayMessageString.getString();
	}
}
