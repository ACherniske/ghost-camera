package ghostcam.net;

import ghostcam.GhostCam;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * S2C: the followed player has defeated somebody worth telling.
 *
 * @param weapon what they held; may be empty
 */
public record TargetWinPayload(Component defeated, ItemStack weapon) implements CustomPacketPayload {
	public static final Type<TargetWinPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "target_win"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TargetWinPayload> STREAM_CODEC = StreamCodec.composite(
			ComponentSerialization.STREAM_CODEC, TargetWinPayload::defeated,
			ItemStack.OPTIONAL_STREAM_CODEC, TargetWinPayload::weapon,
			TargetWinPayload::new);

	@Override
	public Type<TargetWinPayload> type() {
		return TYPE;
	}
}
