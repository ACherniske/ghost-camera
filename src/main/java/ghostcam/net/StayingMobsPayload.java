package ghostcam.net;

import ghostcam.GhostCam;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S: which of these mobs never despawn? S2C: these. Minecraft does not tell the client.
 *
 * @param mobs entity ids, at most {@link #MOST}
 */
public record StayingMobsPayload(List<Integer> mobs) implements CustomPacketPayload {
	public static final int MOST = 1024;
	public static final Type<StayingMobsPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "staying_mobs"));
	public static final StreamCodec<RegistryFriendlyByteBuf, StayingMobsPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MOST)), StayingMobsPayload::mobs,
			StayingMobsPayload::new);

	@Override
	public Type<StayingMobsPayload> type() {
		return TYPE;
	}
}
