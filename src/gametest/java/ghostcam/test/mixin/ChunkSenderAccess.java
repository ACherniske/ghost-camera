package ghostcam.test.mixin;

import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.server.network.PlayerChunkSender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerChunkSender.class)
public interface ChunkSenderAccess {
	@Accessor("pendingChunks")
	LongSet ghostcamtest$pendingChunks();
}
