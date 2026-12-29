package ghostcam.test.client.mixin;

//? if <26.3 {
/*import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LocalPlayer.class)
public interface BodyBefore263Access {
	@Invoker("sendPosition")
	void ghostcam$send();
}
*///?}
