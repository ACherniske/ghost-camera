package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import ghostcam.server.GhostAudio;
import ghostcam.server.GhostSessions;
import java.util.List;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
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
 * viewer the camera stands in for the body, or for sounds the player they listen through, and what they
 * must hear is always at distance zero.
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

	@WrapMethod(method = "broadcast")
	private void ghostcam$broadcasting(@Nullable Player except, double x, double y, double z, double range, ResourceKey<Level> dimension, Packet<?> packet,
			Operation<Void> original) {
		if (!GhostAudio.isSound(packet) || !server.isSameThread()) {
			original.call(except, x, y, z, range, dimension, packet);
			return;
		}
		GhostAudio.broadcasting(true);
		try {
			original.call(except, x, y, z, range, dimension, packet);
		} finally {
			GhostAudio.broadcasting(false);
		}
	}

	@WrapOperation(method = "broadcast", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getX()D"))
	private double ghostcam$broadcastFromCameraX(ServerPlayer player, Operation<Double> original, @Local(argsOnly = true) Packet<?> packet,
			@Local(argsOnly = true, ordinal = 0) double x, @Local(argsOnly = true, ordinal = 1) double y, @Local(argsOnly = true, ordinal = 2) double z) {
		return GhostSessions.sessionFor(player).map(s -> s.nearFor(packet, new Vec3(x, y, z)).x).orElseGet(() -> original.call(player));
	}

	@WrapOperation(method = "broadcast", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getY()D"))
	private double ghostcam$broadcastFromCameraY(ServerPlayer player, Operation<Double> original, @Local(argsOnly = true) Packet<?> packet,
			@Local(argsOnly = true, ordinal = 0) double x, @Local(argsOnly = true, ordinal = 1) double y, @Local(argsOnly = true, ordinal = 2) double z) {
		return GhostSessions.sessionFor(player).map(s -> s.nearFor(packet, new Vec3(x, y, z)).y).orElseGet(() -> original.call(player));
	}

	@WrapOperation(method = "broadcast", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getZ()D"))
	private double ghostcam$broadcastFromCameraZ(ServerPlayer player, Operation<Double> original, @Local(argsOnly = true) Packet<?> packet,
			@Local(argsOnly = true, ordinal = 0) double x, @Local(argsOnly = true, ordinal = 1) double y, @Local(argsOnly = true, ordinal = 2) double z) {
		return GhostSessions.sessionFor(player).map(s -> s.nearFor(packet, new Vec3(x, y, z)).z).orElseGet(() -> original.call(player));
	}
}
