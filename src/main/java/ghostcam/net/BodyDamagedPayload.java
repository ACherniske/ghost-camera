package ghostcam.net;

import ghostcam.GhostCam;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: the viewer's real body took damage while they were away from it. */
public record BodyDamagedPayload(float amount, float healthAfter) implements CustomPacketPayload {
	public static final Type<BodyDamagedPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "body_damaged"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BodyDamagedPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, BodyDamagedPayload::amount,
			ByteBufCodecs.FLOAT, BodyDamagedPayload::healthAfter,
			BodyDamagedPayload::new);

	@Override
	public Type<BodyDamagedPayload> type() {
		return TYPE;
	}
}
