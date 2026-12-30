package ghostcam.mixin;

import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whose trades they are. The menu itself knows its level only on the client of who trades. */
@Mixin(MerchantMenu.class)
public interface MerchantMenuAccess {
	@Accessor("trader")
	Merchant ghostcam$trader();
}
