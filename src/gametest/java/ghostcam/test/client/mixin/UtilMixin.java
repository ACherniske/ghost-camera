package ghostcam.test.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import ghostcam.test.client.TestClock;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What client and server take the time from. */
@Mixin(Util.class)
abstract class UtilMixin {
	@ModifyReturnValue(method = "getNanos", at = @At("RETURN"))
	private static long ghostcamtest$fast(long nanos) {
		return TestClock.fast(nanos);
	}
}
