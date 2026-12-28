package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import ghostcam.net.OwnScreenPayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.MenuMemory;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers what is open. */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin implements MenuMemory {
	@Unique
	private static final float ghostcam$BIG = 40;
	@Unique
	private Component ghostcam$title = Component.empty();
	@Unique
	private boolean ghostcam$inventory;
	@Unique
	private OwnScreenPayload ghostcam$screen = OwnScreenPayload.NOTHING;

	@ModifyExpressionValue(method = "openMenu", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/MenuProvider;getDisplayName()Lnet/minecraft/network/chat/Component;"))
	private Component ghostcam$remember(Component title) {
		ghostcam$title = title;
		ghostcam$inventory = false;
		return title;
	}

	/** Viewers hear of a big one, not of every spider. */
	@Inject(method = "awardKillScore", at = @At("HEAD"))
	private void ghostcam$tellViewers(Entity victim, DamageSource source, CallbackInfo ci) {
		ServerPlayer player = (ServerPlayer) (Object) this;
		if (victim != player && (victim instanceof Player || victim instanceof Enemy && victim instanceof LivingEntity mob && mob.getMaxHealth() >= ghostcam$BIG)) {
			GhostSessions.running(player.level().getServer()).ifPresent(s -> s.news(player, Component.translatable("ghostcam.info.defeated", player.getDisplayName(), victim.getDisplayName())));
		}
	}

	@Inject(method = "die", at = @At("HEAD"))
	private void ghostcam$tellTheEnd(DamageSource source, CallbackInfo ci) {
		ServerPlayer player = (ServerPlayer) (Object) this;
		GhostSessions.running(player.level().getServer()).ifPresent(s -> s.died(player));
	}

	@Inject(method = {"doCloseContainer", "die"}, at = @At("HEAD"))
	private void ghostcam$closeInventory(CallbackInfo ci) {
		ghostcam$inventory = false;
		ghostcam$screen = OwnScreenPayload.NOTHING;
	}

	@Override
	public boolean ghostcam$inventoryOpen() {
		return ghostcam$inventory;
	}

	@Override
	public void ghostcam$setInventoryOpen(boolean open) {
		ghostcam$inventory = open;
	}

	@Override
	public OwnScreenPayload ghostcam$ownScreen() {
		return ghostcam$screen;
	}

	@Override
	public void ghostcam$setOwnScreen(OwnScreenPayload screen) {
		ghostcam$screen = screen;
		ghostcam$inventory = screen.inventory();
	}

	@Override
	public Component ghostcam$menuTitle() {
		return ghostcam$title;
	}
}
