package ghostcam.test.client.mixin;

//? if <26 {
/*import ghostcam.test.client.FrameProbe;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightTexture.class)
abstract class LightBefore261ProbeMixin {
	/^* Only once per tick, not for every picture. ^/
	@Inject(method = "updateLightTexture", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/buffers/Std140Builder;intoBuffer(Ljava/nio/ByteBuffer;)Lcom/mojang/blaze3d/buffers/Std140Builder;"))
	private void begin(CallbackInfo ci) {
		FrameProbe.light.clear();
	}

	/^* In the order they are written for the shader: ambient, sky, block, night vision, darkness, boss, brightness. ^/
	@ModifyArg(method = "updateLightTexture", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;"))
	private float read(float value) {
		FrameProbe.light.add(value);
		return value;
	}
}
*///?}
