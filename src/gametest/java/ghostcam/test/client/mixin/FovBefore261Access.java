package ghostcam.test.client.mixin;

//? if <26 {
/*import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface FovBefore261Access {
	@Invoker("getFov")
	float ghostcam$fov(Camera camera, float partialTick, boolean world);
}
*///?}
