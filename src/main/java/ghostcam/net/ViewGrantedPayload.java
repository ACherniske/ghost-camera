package ghostcam.net;

import ghostcam.GhostCam;
import ghostcam.core.view.ViewMode;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: the viewer may look at a zone. radius is the value actually sent in the chunk-radius packet. */
public record ViewGrantedPayload(String zoneId, ViewMode mode, int centerX, int centerZ, int radius)
		implements CustomPacketPayload {
	public static final Type<ViewGrantedPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "view_granted"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ViewGrantedPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, ViewGrantedPayload::zoneId,
			GhostNet.enumCodec(ViewMode.values()), ViewGrantedPayload::mode,
			ByteBufCodecs.VAR_INT, ViewGrantedPayload::centerX,
			ByteBufCodecs.VAR_INT, ViewGrantedPayload::centerZ,
			ByteBufCodecs.VAR_INT, ViewGrantedPayload::radius,
			ViewGrantedPayload::new);

	@Override
	public Type<ViewGrantedPayload> type() {
		return TYPE;
	}
}
