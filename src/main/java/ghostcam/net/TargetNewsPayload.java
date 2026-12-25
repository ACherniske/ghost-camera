package ghostcam.net;

import ghostcam.GhostCam;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Something worth a caption that the followed player just did. */
public record TargetNewsPayload(Component text) implements CustomPacketPayload {
	public static final Type<TargetNewsPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "target_news"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TargetNewsPayload> STREAM_CODEC =
			StreamCodec.composite(ComponentSerialization.STREAM_CODEC, TargetNewsPayload::text, TargetNewsPayload::new);

	@Override
	public Type<TargetNewsPayload> type() {
		return TYPE;
	}
}
