package ghostcam.net;

import ghostcam.GhostCam;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S, when it changes: what the player's own client has on the screen and Minecraft tells nobody.
 *
 * @param inventory whether it is their own inventory
 * @param menu the id of the menu that the slot belongs to
 * @param slot where the mouse rests, -1 for nowhere
 * @param page of the signed book in their hand, from 0, -1 if they do not read
 */
public record OwnScreenPayload(boolean inventory, int menu, int slot, int page) implements CustomPacketPayload {
	public static final OwnScreenPayload NOTHING = new OwnScreenPayload(false, 0, -1, -1);
	public static final Type<OwnScreenPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "own_screen"));
	public static final StreamCodec<RegistryFriendlyByteBuf, OwnScreenPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, OwnScreenPayload::inventory,
			ByteBufCodecs.VAR_INT, OwnScreenPayload::menu,
			ByteBufCodecs.VAR_INT, OwnScreenPayload::slot,
			ByteBufCodecs.VAR_INT, OwnScreenPayload::page,
			OwnScreenPayload::new);

	@Override
	public Type<OwnScreenPayload> type() {
		return TYPE;
	}
}
