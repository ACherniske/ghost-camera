package ghostcam.client.mixin;

import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which page is open. */
@Mixin(BookViewScreen.class)
public interface BookScreenAccess {
	@Accessor("currentPage")
	int ghostcam$page();
}
