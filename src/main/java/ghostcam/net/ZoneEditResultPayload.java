package ghostcam.net;

import ghostcam.GhostCam;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: why the last {@link ZoneEditPayload} was refused, or nothing if it was done. */
public record ZoneEditResultPayload(Optional<String> refused) implements CustomPacketPayload {
	public static final Type<ZoneEditResultPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "zone_edit_result"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ZoneEditResultPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), ZoneEditResultPayload::refused, ZoneEditResultPayload::new);

	@Override
	public Type<ZoneEditResultPayload> type() {
		return TYPE;
	}
}
