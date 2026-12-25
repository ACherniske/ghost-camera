package ghostcam.server;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import org.jspecify.annotations.Nullable;

/** Tells viewers which effects on the followed player's sight there are. Minecraft tells only the player. */
final class SharedEffects {
	private static final List<Holder<MobEffect>> SIGHT = List.of(MobEffects.DARKNESS, MobEffects.BLINDNESS, MobEffects.NIGHT_VISION);
	/** For a client that has got the player anew, and for the time left. */
	private static final int TICKS_BETWEEN_REPEATS = 20;

	private record Sent(int amplifier, int duration) {
	}

	private record Told(int entityId, Map<Holder<MobEffect>, Sent> effects) {
	}

	private final Map<UUID, Told> told = new HashMap<>();

	/** Once per tick for every viewer; {@code runner} is null without a followed player. */
	void tick(ServerPlayer viewer, @Nullable ServerPlayer runner, int tick) {
		Told before = told.get(viewer.getUUID());
		if (before != null && (runner == null || runner.getId() != before.entityId())) {
			forget(viewer);
			before = null;
		}
		if (runner == null) {
			return;
		}
		if (before == null) {
			before = new Told(runner.getId(), new HashMap<>());
			told.put(viewer.getUUID(), before);
		}
		for (var kind : SIGHT) {
			var effect = runner.getEffect(kind);
			Sent last = before.effects().get(kind);
			if (effect == null) {
				if (last != null) {
					before.effects().remove(kind);
					viewer.connection.send(new ClientboundRemoveMobEffectPacket(runner.getId(), kind));
				}
				continue;
			}
			boolean renewed = last != null && !effect.isInfiniteDuration() && effect.getDuration() > last.duration();
			if (last == null || last.amplifier() != effect.getAmplifier() || renewed || tick % TICKS_BETWEEN_REPEATS == 0) {
				viewer.connection.send(new ClientboundUpdateMobEffectPacket(runner.getId(), effect, true));
			}
			before.effects().put(kind, new Sent(effect.getAmplifier(), effect.getDuration()));
		}
	}

	/** The viewer has left the game. */
	void left(UUID viewer) {
		told.remove(viewer);
	}

	/** The viewer does not follow that player any more. */
	void forget(ServerPlayer viewer) {
		Told before = told.remove(viewer.getUUID());
		if (before != null) {
			before.effects().keySet().forEach(kind -> viewer.connection.send(new ClientboundRemoveMobEffectPacket(before.entityId(), kind)));
		}
	}
}
