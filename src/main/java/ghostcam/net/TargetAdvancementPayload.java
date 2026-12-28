package ghostcam.net;

import ghostcam.GhostCam;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** An advancement the followed player just made. */
public record TargetAdvancementPayload(DisplayInfo display) implements CustomPacketPayload {
	public static final Type<TargetAdvancementPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "target_advancement"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TargetAdvancementPayload> STREAM_CODEC =
			StreamCodec.composite(DisplayInfo.STREAM_CODEC, TargetAdvancementPayload::display, TargetAdvancementPayload::new);

	@Override
	public Type<TargetAdvancementPayload> type() {
		return TYPE;
	}
}
