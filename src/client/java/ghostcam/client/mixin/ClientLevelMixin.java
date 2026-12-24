package ghostcam.client.mixin;

import ghostcam.client.body.BodyGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No physics for a held body, nor for what carries it. */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
	@Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
	private void ghostcam$holdBody(Entity entity, CallbackInfo ci) {
		var body = Minecraft.getInstance().player;
		if (body != null && entity == body.getRootVehicle() && BodyGuard.held()) {
			ci.cancel();
		}
	}
}
