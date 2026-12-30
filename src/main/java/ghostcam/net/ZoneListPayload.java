package ghostcam.net;

import ghostcam.GhostCam;
import ghostcam.core.zone.ZoneInfo;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: every zone the player may view, in all dimensions. Replaces the list sent before. */
public record ZoneListPayload(List<ZoneInfo> zones) implements CustomPacketPayload {
	public static final Type<ZoneListPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "zone_list"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ZoneListPayload> STREAM_CODEC = StreamCodec.composite(
			ZoneCodecs.ZONE.apply(ByteBufCodecs.list()), ZoneListPayload::zones,
			ZoneListPayload::new);

	public ZoneListPayload {
		zones = List.copyOf(zones);
	}

	@Override
	public Type<ZoneListPayload> type() {
		return TYPE;
	}
}
