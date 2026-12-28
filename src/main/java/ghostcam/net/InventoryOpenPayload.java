package ghostcam.net;

import ghostcam.GhostCam;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: the player has opened their own inventory. Minecraft tells the server only that it is closed. */
public record InventoryOpenPayload() implements CustomPacketPayload {
	public static final Type<InventoryOpenPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "inventory_open"));
	public static final StreamCodec<RegistryFriendlyByteBuf, InventoryOpenPayload> STREAM_CODEC = StreamCodec.unit(new InventoryOpenPayload());

	@Override
	public Type<InventoryOpenPayload> type() {
		return TYPE;
	}
}
