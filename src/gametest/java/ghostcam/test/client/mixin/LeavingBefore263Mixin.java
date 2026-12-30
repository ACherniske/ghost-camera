package ghostcam.test.client.mixin;

//? if <26.3 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/^* The older test framework stops the server thread here, so leaving the world would wait for it forever. ^/
@Mixin(IntegratedServer.class)
abstract class LeavingBefore263Mixin {
	@WrapOperation(method = "halt", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;executeBlocking(Ljava/lang/Runnable;)V"))
	private void runHere(IntegratedServer server, Runnable work, Operation<Void> run) {
		work.run();
	}
}
*///?}
