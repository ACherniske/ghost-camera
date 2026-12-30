package ghostcam.mixin;

import ghostcam.server.GhostAudio;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A sound sent to one player alone is also for who listens through that player's ears. */
@Mixin(ServerCommonPacketListenerImpl.class)
abstract class ServerCommonPacketListenerImplMixin {
	@Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V", at = @At("HEAD"), cancellable = true)
	private void ghostcam$shareSound(Packet<?> packet, @Nullable ChannelFutureListener listener, CallbackInfo ci) {
		if (GhostAudio.isSound(packet) && (Object) this instanceof ServerGamePacketListenerImpl game && !GhostAudio.sentTo(game.player, packet)) {
			ci.cancel();
		}
	}
}
