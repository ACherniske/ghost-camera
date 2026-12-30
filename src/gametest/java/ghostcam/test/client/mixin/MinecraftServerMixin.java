package ghostcam.test.client.mixin;

import ghostcam.test.client.TestClock;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Until the next tick the server sleeps by the real clock. */
@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
	@ModifyArg(method = "waitForTasks", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/locks/LockSupport;parkNanos(Ljava/lang/Object;J)V"), index = 1)
	private long ghostcamtest$sleepLess(long nanos) {
		return nanos / TestClock.SPEED;
	}
}
