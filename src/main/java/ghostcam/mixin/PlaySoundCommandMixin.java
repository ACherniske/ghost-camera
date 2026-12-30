package ghostcam.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import ghostcam.server.GhostSession;
import ghostcam.server.GhostSessions;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
//? if >=26.3
import net.minecraft.server.commands.CommandResponseTracker;
import net.minecraft.server.commands.PlaySoundCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * /playsound measures each player's distance itself, and plays a too-distant sound with a minimum
 * volume 2 blocks from them: for a ghost viewer both are from the camera. The number of players it
 * reports, which command blocks can read, stays what the bodies would give, as for /particle.
 */
@Mixin(PlaySoundCommand.class)
abstract class PlaySoundCommandMixin {
	@WrapOperation(method = "playSound", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getX()D"))
	private static double ghostcam$hearFromCameraX(ServerPlayer player, Operation<Double> original) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		return session.isPresent() ? session.get().camera().x : original.call(player);
	}

	@WrapOperation(method = "playSound", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getY()D"))
	private static double ghostcam$hearFromCameraY(ServerPlayer player, Operation<Double> original) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		return session.isPresent() ? session.get().camera().y : original.call(player);
	}

	@WrapOperation(method = "playSound", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;getZ()D"))
	private static double ghostcam$hearFromCameraZ(ServerPlayer player, Operation<Double> original) {
		Optional<GhostSession> session = GhostSessions.sessionFor(player);
		return session.isPresent() ? session.get().camera().z : original.call(player);
	}

	//? if >=26.3 {
	/** With a ghost viewer among the targets, counts again by vanilla's rule, from every player's body. */
	@WrapOperation(method = "playSound", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/commands/CommandResponseTracker;sendFeedback(Lnet/minecraft/commands/CommandSourceStack;ZLnet/minecraft/server/commands/CommandResponseTracker$MessagesWithArg;Ljava/lang/Object;)I"))
	private static int ghostcam$countBodies(CommandResponseTracker<ServerPlayer> tracker, CommandSourceStack source, boolean broadcast,
			CommandResponseTracker.MessagesWithArg<ServerPlayer, Object> messages, Object sound, Operation<Integer> original,
			@Local(argsOnly = true) Collection<ServerPlayer> players, @Local(argsOnly = true) Vec3 position,
			@Local(argsOnly = true, ordinal = 0) float volume, @Local(argsOnly = true, ordinal = 2) float minVolume) {
		if (players.stream().noneMatch(player -> GhostSessions.sessionFor(player).isPresent())) {
			return original.call(tracker, source, broadcast, messages, sound);
		}
		double range = SoundEvent.createVariableRangeEvent((Identifier) sound).getRange(volume);
		CommandResponseTracker<ServerPlayer> bodies = CommandResponseTracker.create();
		for (ServerPlayer player : players) {
			if (player.level() == source.getLevel() && (minVolume > 0 || player.distanceToSqr(position) <= range * range)) {
				bodies.track(player);
			}
		}
		return original.call(bodies, source, broadcast, messages, sound);
	}
	//?} else {
	/*/^* With a ghost viewer among the targets, counts again by vanilla's rule, from every player's body. The list is also what the answer names. ^/
	@WrapOperation(method = "playSound", at = @At(value = "INVOKE", target = "Ljava/util/List;size()I"))
	private static int ghostcam$countBodies(List<ServerPlayer> playedFor, Operation<Integer> original, @Local(argsOnly = true) CommandSourceStack source,
			@Local(argsOnly = true) Identifier sound, @Local(argsOnly = true) Collection<ServerPlayer> players, @Local(argsOnly = true) Vec3 position,
			@Local(argsOnly = true, ordinal = 0) float volume, @Local(argsOnly = true, ordinal = 2) float minVolume) {
		if (players.stream().anyMatch(player -> GhostSessions.sessionFor(player).isPresent())) {
			double range = SoundEvent.createVariableRangeEvent(sound).getRange(volume);
			playedFor.clear();
			for (ServerPlayer player : players) {
				if (player.level() == source.getLevel() && (minVolume > 0 || player.distanceToSqr(position) <= range * range)) {
					playedFor.add(player);
				}
			}
		}
		return original.call(playedFor);
	}
	*///?}
}
