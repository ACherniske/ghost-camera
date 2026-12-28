package ghostcam.test.client.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import ghostcam.test.client.FrameProbe;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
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

	@Inject(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", at = @At("HEAD"))
	private void readPlainText(Font font, FormattedCharSequence text, int x, int y, int color, boolean dropShadow, CallbackInfo ci) {
		var read = new StringBuilder();
		text.accept((index, style, codePoint) -> {
			read.appendCodePoint(codePoint);
			return true;
		});
		FrameProbe.allTexts.add(read.toString());
		var graphics = (GuiGraphicsExtractor) (Object) this;
		FrameProbe.textY.put(read.toString(), (double) (graphics.pose().m21() + graphics.pose().m11() * y));
		FrameProbe.textAt.put(read.toString(), (double) (graphics.pose().m20() + graphics.pose().m00() * x) / graphics.guiWidth());
	}

	@Inject(method = "map", at = @At("HEAD"))
	private void countMap(CallbackInfo ci) {
		FrameProbe.maps++;
		var pose = ((GuiGraphicsExtractor) (Object) this).pose();
		FrameProbe.mapX = pose.m20();
		FrameProbe.mapY = pose.m21();
	}

	@Inject(method = "blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIII)V", at = @At("HEAD"))
	private void readSprite(RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height, int color, CallbackInfo ci) {
		FrameProbe.sprites.add(sprite.getPath());
		var graphics = (GuiGraphicsExtractor) (Object) this;
		FrameProbe.spriteAt.put(sprite.getPath(), (double) (graphics.pose().m20() + graphics.pose().m00() * x) / graphics.guiWidth());
	}

	@Inject(method = "innerBlit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIIFFFFI)V", at = @At("HEAD"))
	private void readTexture(RenderPipeline pipeline, Identifier texture, int left, int right, int top, int bottom, float u0, float u1, float v0, float v1, int color, CallbackInfo ci) {
		FrameProbe.textures.add(texture.getPath());
	}
}
