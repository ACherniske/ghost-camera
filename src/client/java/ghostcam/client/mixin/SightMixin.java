package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.fog.environment.BlindnessFogEnvironment;
import net.minecraft.client.renderer.fog.environment.DarknessFogEnvironment;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** In first person the fog of blindness and darkness is the followed player's. */
@Mixin({FogRenderer.class, BlindnessFogEnvironment.class, DarknessFogEnvironment.class})
abstract class SightMixin {
	@ModifyExpressionValue(method = {"computeFogColor", "setupFog"}, require = 1,
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;entity()Lnet/minecraft/world/entity/Entity;"))
	private Entity ghostcam$sightOfTheTarget(Entity body) {
		return CameraRig.get().sight().<Entity>map(e -> e).orElse(body);
	}
}
