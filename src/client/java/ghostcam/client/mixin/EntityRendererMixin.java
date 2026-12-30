package ghostcam.client.mixin;

import ghostcam.client.director.Finish;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The director shows who it films without a name. */
@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin<T extends Entity, S extends EntityRenderState> {
	//? if >=26.2 {
	@Inject(method = "extractNameTags(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FDD)V", at = @At("TAIL"))
	private void ghostcam$noName(T entity, S state, float partialTicks, double nameTagDistance, double belowNameDistance, CallbackInfo ci) {
	//?} else {
	/*@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void ghostcam$noName(T entity, S state, float partialTicks, CallbackInfo ci) {
	*///?}
		if (Finish.get().hidesNameOf(entity)) {
			state.nameTag = null;
		}
	}
}
