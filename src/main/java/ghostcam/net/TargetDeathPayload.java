package ghostcam.net;

import ghostcam.GhostCam;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * S2C: the followed player has died.
 *
 * @param message as Minecraft says it in the chat
 * @param lived ticks since they died before
 * @param carried what they had, as far as it fits
 * @param more how many stacks there were besides
 */
public record TargetDeathPayload(Component message, int lived, List<ItemStack> carried, int more) implements CustomPacketPayload {
	public static final Type<TargetDeathPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "target_death"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TargetDeathPayload> STREAM_CODEC = StreamCodec.composite(
			ComponentSerialization.STREAM_CODEC, TargetDeathPayload::message,
			ByteBufCodecs.VAR_INT, TargetDeathPayload::lived,
			ItemStack.OPTIONAL_LIST_STREAM_CODEC, TargetDeathPayload::carried,
			ByteBufCodecs.VAR_INT, TargetDeathPayload::more,
			TargetDeathPayload::new);

	@Override
	public Type<TargetDeathPayload> type() {
		return TYPE;
	}
}
