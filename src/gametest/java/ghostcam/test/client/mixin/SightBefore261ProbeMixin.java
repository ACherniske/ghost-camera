package ghostcam.test.client.mixin;

//? if <26 {
/*import ghostcam.test.client.FrameProbe;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(FogRenderer.class)
abstract class SightBefore261ProbeMixin {
	@ModifyArg(method = "setupFog", index = 4, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;updateBuffer(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
	private float readFog(float end) {
		FrameProbe.fogEnd = end;
		return end;
	}
}
*///?}
