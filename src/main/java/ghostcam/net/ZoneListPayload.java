package ghostcam.net;

import ghostcam.GhostCam;
import ghostcam.core.geom.Box3i;
import ghostcam.core.zone.ZoneInfo;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: every zone the player may view, in all dimensions. Replaces the list sent before. */
public record ZoneListPayload(List<ZoneInfo> zones) implements CustomPacketPayload {
	public static final Type<ZoneListPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "zone_list"));
	private static final StreamCodec<ByteBuf, Box3i> BOX = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Box3i::minX,
			ByteBufCodecs.VAR_INT, Box3i::minY,
			ByteBufCodecs.VAR_INT, Box3i::minZ,
			ByteBufCodecs.VAR_INT, Box3i::maxX,
			ByteBufCodecs.VAR_INT, Box3i::maxY,
			ByteBufCodecs.VAR_INT, Box3i::maxZ,
			Box3i::new);
	private static final StreamCodec<ByteBuf, ZoneInfo> ZONE = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, ZoneInfo::id,
			ByteBufCodecs.STRING_UTF8, ZoneInfo::name,
			ByteBufCodecs.STRING_UTF8, ZoneInfo::dimension,
			BOX.apply(ByteBufCodecs.list()), ZoneInfo::boxes,
			ZoneInfo::new);
	public static final StreamCodec<RegistryFriendlyByteBuf, ZoneListPayload> STREAM_CODEC = StreamCodec.composite(
			ZONE.apply(ByteBufCodecs.list()), ZoneListPayload::zones,
			ZoneListPayload::new);

	public ZoneListPayload {
		zones = List.copyOf(zones);
	}

	@Override
	public Type<ZoneListPayload> type() {
		return TYPE;
	}
}
