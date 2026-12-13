package ghostcam.net;

import ghostcam.GhostCam;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: the view ended; reason is shown to the viewer. */
public record ViewRevokedPayload(String reason) implements CustomPacketPayload {
	public static final Type<ViewRevokedPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "view_revoked"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ViewRevokedPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, ViewRevokedPayload::reason,
			ViewRevokedPayload::new);

	@Override
	public Type<ViewRevokedPayload> type() {
		return TYPE;
	}
}
