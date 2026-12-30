package ghostcam.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Calls ChunkMap.TrackedEntity (a private class) from {@link ChunkMapMixin}. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public interface TrackedEntityAccess {
	/** Pairs the entity with the player, or unpairs it, by range and tracked chunks (through {@link TrackedEntityMixin}). */
	@Invoker("updatePlayer")
	void ghostcam$updatePlayer(ServerPlayer player);
}
