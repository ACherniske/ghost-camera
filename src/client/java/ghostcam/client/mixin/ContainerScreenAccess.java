package ghostcam.client.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which slot is under the mouse. */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccess {
	//? if >=26.4 {
	/*@org.spongepowered.asm.mixin.gen.Invoker("getHoveredSlot")
	net.minecraft.client.gui.components.inventory.@Nullable SlotWidget ghostcam$widget();
	*///?} else {
	@Accessor("hoveredSlot")
	@Nullable Slot ghostcam$hovered();
	//?}
}
