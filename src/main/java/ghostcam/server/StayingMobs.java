package ghostcam.server;

import ghostcam.net.StayingMobsPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/** Tells a client which mobs never despawn, however far away the players are. */
public final class StayingMobs {
	/** Further than any mob may be from a player before it despawns. */
	private static final double FAR = 1e9;

	private StayingMobs() {
	}

	public static StayingMobsPayload among(ServerPlayer asker, StayingMobsPayload asked) {
		return new StayingMobsPayload(asked.mobs().stream().filter(id -> asker.level().getEntity(id) instanceof Mob mob && stays(mob)).toList());
	}

	private static boolean stays(Mob mob) {
		return mob.isPersistenceRequired() || mob.requiresCustomPersistence() || !mob.removeWhenFarAway(FAR);
	}
}
