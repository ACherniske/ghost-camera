package ghostcam.client.mixin;

import ghostcam.client.director.AutoDirector;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An explosion shakes the director's camera. */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	/** At the end, which only the game's own thread reaches. */
	@Inject(method = "handleExplosion", at = @At("TAIL"))
	private void ghostcam$shake(ClientboundExplodePacket packet, CallbackInfo ci) {
		AutoDirector.get().exploded(packet.center());
	}
}
