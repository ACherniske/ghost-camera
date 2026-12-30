package ghostcam.server;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * What happens to the viewer's body ends their ghost view (death, respawn, dimension change, leaving)
 * or, for damage, alerts them. Joining players are told the zones they may view.
 */
public final class GhostLifecycle {
	private GhostLifecycle() {
	}

	public static void register() {
		ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> ZoneBroadcast.sendTo(listener.player));
		// Fired when the connection closes, usually on a network thread; execute runs at once on the server thread.
		ServerPlayConnectionEvents.DISCONNECT.register((listener, server) ->
				server.execute(() -> GhostSessions.running(server).ifPresent(s -> s.drop(listener.player))));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) ->
				forPlayer(entity, player -> GhostSessions.get(player.level().getServer()).end(player, "death")));
		// Before the level-change event, which a respawn into another dimension also fires.
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
				GhostSessions.get(newPlayer.level().getServer()).respawned(newPlayer));
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) ->
				GhostSessions.get(destination.getServer()).end(player, "dimension change"));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			forPlayer(entity, player -> GhostSessions.get(player.level().getServer()).beforeDamage(player));
			return true;
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			forPlayer(entity, player -> GhostSessions.get(player.level().getServer()).lethalDamage(player));
			return true;
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked) ->
				forPlayer(entity, player -> GhostSessions.get(player.level().getServer()).afterDamage(player)));
	}

	private static void forPlayer(LivingEntity entity, Consumer<ServerPlayer> action) {
		if (entity instanceof ServerPlayer player) {
			action.accept(player);
		}
	}
}
