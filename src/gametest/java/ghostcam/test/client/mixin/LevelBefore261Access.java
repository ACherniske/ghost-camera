package ghostcam.test.client.mixin;

//? if <26 {
/*import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LevelRenderer.class)
public interface LevelBefore261Access {
	@Invoker("doesMobEffectBlockSky")
	boolean ghostcam$skyHidden(Camera camera);
}
*///?}
