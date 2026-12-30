package ghostcam.test.client.mixin;

//? if <26.3 {
/*import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.test.client.FrameProbe;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^* A lower priority is asked after the mod's own mixin, so it sees what that leaves. ^/
@Mixin(value = GameRenderer.class, priority = 500)
abstract class RendererBefore263ProbeMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void newFrame(CallbackInfo ci) {
		FrameProbe.look = null;
	}

	@ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F"))
	private float readSwirl(float strength) {
		FrameProbe.nausea = strength;
		FrameProbe.portal = strength;
		return strength;
	}

	@ModifyExpressionValue(method = "render", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/GameRenderer;postEffectId:Lnet/minecraft/resources/Identifier;"))
	private @Nullable Identifier readLook(@Nullable Identifier look) {
		FrameProbe.look = look;
		return look;
	}
}
*///?}
