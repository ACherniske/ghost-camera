package ghostcam.mixin;

import ghostcam.net.OwnScreenPayload;
import ghostcam.server.MenuMemory;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells from what a player does whether their own inventory is open. Minecraft's client says only that it closes. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
	@Shadow
	public ServerPlayer player;

	/** Who clicks in it has it open, also without this mod. */
	@Inject(method = "handleContainerClick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V"))
	private void ghostcam$clicked(ServerboundContainerClickPacket packet, CallbackInfo ci) {
		if (packet.containerId() == player.inventoryMenu.containerId && player.containerMenu == player.inventoryMenu) {
			((MenuMemory) player).ghostcam$setInventoryOpen(true);
		}
	}

	/** Nobody walks with a screen open. Not sneaking and sprinting, which can be switched on. */
	@Inject(method = "handlePlayerInput", at = @At("TAIL"))
	private void ghostcam$walked(ServerboundPlayerInputPacket packet, CallbackInfo ci) {
		var input = packet.input();
		if (input.forward() || input.backward() || input.left() || input.right() || input.jump()) {
			((MenuMemory) player).ghostcam$setOwnScreen(OwnScreenPayload.NOTHING);
		}
	}
}
