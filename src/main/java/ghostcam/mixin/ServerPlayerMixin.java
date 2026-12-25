package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.server.MenuTitle;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Remembers the title of the menu that was opened. */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin implements MenuTitle {
	@Unique
	private Component ghostcam$title = Component.empty();

	@ModifyExpressionValue(method = "openMenu", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/MenuProvider;getDisplayName()Lnet/minecraft/network/chat/Component;"))
	private Component ghostcam$remember(Component title) {
		ghostcam$title = title;
		return title;
	}

	@Override
	public Component ghostcam$menuTitle() {
		return ghostcam$title;
	}
}
