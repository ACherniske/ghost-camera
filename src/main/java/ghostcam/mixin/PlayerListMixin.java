package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import ghostcam.server.GhostSession;
import ghostcam.server.GhostSessions;
import java.util.List;
import java.util.Optional;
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
 *
 * <p>Sounds, level events and block events are broadcast to players within range of them; for a ghost
 * viewer the camera stands in for the body, and what they must hear is always at distance zero.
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

	@WrapOperation(method = "broadcast", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getX()D"))
	private double ghostcam$broadcastFromCameraX(ServerPlayer player, Operation<Double> original,
			@Local(argsOnly = true) Packet<?> packet, @Local(argsOnly = true, ordinal = 0) double x) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		if (session.isEmpty()) {
			return original.call(player);
		}
		return session.get().mustHear(packet) ? x : session.get().camera().x;
	}

	@WrapOperation(method = "broadcast", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getY()D"))
	private double ghostcam$broadcastFromCameraY(ServerPlayer player, Operation<Double> original,
			@Local(argsOnly = true) Packet<?> packet, @Local(argsOnly = true, ordinal = 1) double y) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		if (session.isEmpty()) {
			return original.call(player);
		}
		return session.get().mustHear(packet) ? y : session.get().camera().y;
	}

	@WrapOperation(method = "broadcast", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getZ()D"))
	private double ghostcam$broadcastFromCameraZ(ServerPlayer player, Operation<Double> original,
			@Local(argsOnly = true) Packet<?> packet, @Local(argsOnly = true, ordinal = 2) double z) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		if (session.isEmpty()) {
			return original.call(player);
		}
		return session.get().mustHear(packet) ? z : session.get().camera().z;
	}
}
