package ghostcam.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.AbstractMountInventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whose saddle and chest it is. */
@Mixin(AbstractMountInventoryMenu.class)
public interface MountMenuAccess {
	@Accessor("mount")
	LivingEntity ghostcam$mount();
}
