package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.server.GhostSessions;
import java.util.List;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A view-distance change sends every player the new chunk-cache radius. A whole-zone ghost viewer
 * must keep the zone's radius, or the client throws away zone chunks the server still counts as sent;
 * streaming views are rebuilt for the new distance.
 */
@Mixin(PlayerList.class)
abstract class PlayerListMixin {
	@Shadow
	@Final
	private MinecraftServer server;

	@Shadow
	public abstract List<ServerPlayer> getPlayers();

	@WrapOperation(method = "setViewDistance", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/players/PlayerList;broadcastAll(Lnet/minecraft/network/protocol/Packet;)V"))
	private void ghostcam$radiusPerViewer(PlayerList self, Packet<?> packet, Operation<Void> original) {
		if (!GhostSessions.anyActive(server)) {
			original.call(self, packet);
			return;
		}
		int viewDistance = ((ClientboundSetChunkCacheRadiusPacket) packet).getRadius();
		for (ServerPlayer player : getPlayers()) {
			player.connection.send(new ClientboundSetChunkCacheRadiusPacket(GhostSessions.radiusFor(player, viewDistance)));
		}
	}

	@Inject(method = "setViewDistance", at = @At("TAIL"))
	private void ghostcam$rebuildGhostViews(int viewDistance, CallbackInfo ci) {
		GhostSessions.onViewDistanceChanged(server, viewDistance);
	}
}
