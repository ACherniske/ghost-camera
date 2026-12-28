package ghostcam.mixin;

import ghostcam.server.GhostSessions;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells viewers of a player's advancement, whether or not the chat does. */
@Mixin(PlayerAdvancements.class)
abstract class PlayerAdvancementsMixin {
	@Shadow
	private ServerPlayer player;

	@Inject(method = "award", at = @At(value = "INVOKE", target = "Lnet/minecraft/advancements/AdvancementRewards;grant(Lnet/minecraft/server/level/ServerPlayer;)V"))
	private void ghostcam$tellViewers(AdvancementHolder holder, String criterion, CallbackInfoReturnable<Boolean> cir) {
		holder.value().display().filter(display -> display.announceToChat())
				.ifPresent(display -> GhostSessions.running(player.level().getServer()).ifPresent(s -> s.news(player, Component.translatable("ghostcam.info.advanced", player.getDisplayName(), display.title()))));
	}
}
