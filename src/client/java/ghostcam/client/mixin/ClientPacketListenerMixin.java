package ghostcam.client.mixin;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.ui.PlayerInfo;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An explosion shakes the director's camera, and other things are worth telling of the followed player. */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	@Shadow
	private ClientLevel level;

	/** At the end, which only the game's own thread reaches. */
	@Inject(method = "handleExplosion", at = @At("TAIL"))
	private void ghostcam$shake(ClientboundExplodePacket packet, CallbackInfo ci) {
		AutoDirector.get().exploded(packet.center());
	}

	/** The ghost that an elder guardian sends to everyone near it is for the body, not for the film. On the game's own thread. */
	@Inject(method = "handleGameEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundGameEventPacket;getEvent()Lnet/minecraft/network/protocol/game/ClientboundGameEventPacket$Type;", ordinal = 0), cancellable = true)
	private void ghostcam$noGhost(ClientboundGameEventPacket packet, CallbackInfo ci) {
		if (packet.getEvent() == ClientboundGameEventPacket.GUARDIAN_ELDER_EFFECT && CameraRig.get().active()) {
			ci.cancel();
		}
	}

	/** The first of two calls is on a network thread. */
	@Inject(method = "handleTakeItemEntity", at = @At("TAIL"))
	private void ghostcam$pickedUp(ClientboundTakeItemEntityPacket packet, CallbackInfo ci) {
		AutoDirector.get().pickedUp(packet.getPlayerId());
	}

	/** On the game's own thread, and before the item is gone. */
	@Inject(method = "handleTakeItemEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundTakeItemEntityPacket;getItemId()I", ordinal = 0))
	private void ghostcam$tellPickup(ClientboundTakeItemEntityPacket packet, CallbackInfo ci) {
		PlayerInfo.get().moments().pickedUp(packet.getPlayerId(), level.getEntity(packet.getItemId()), packet.getAmount());
	}

	/** On the game's own thread, and before a broken item is gone. */
	@Inject(method = "handleEntityEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundEntityEventPacket;getEntity(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;"))
	private void ghostcam$tellEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
		PlayerInfo.get().moments().event(packet.getEntity(level), packet.getEventId());
	}

	@Inject(method = "handleDamageEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundDamageEventPacket;entityId()I", ordinal = 0))
	private void ghostcam$tellFight(ClientboundDamageEventPacket packet, CallbackInfo ci) {
		PlayerInfo.get().moments().hurt(level.getEntity(packet.entityId()), level.getEntity(packet.sourceCauseId()));
	}
}
