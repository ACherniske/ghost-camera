package ghostcam.net;

import ghostcam.GhostCam;
import ghostcam.core.zone.AudioMode;
import java.util.OptionalInt;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: the viewer's camera. Values pass through unchecked; GhostSessionPolicy rejects bad ones. */
public record CameraUpdatePayload(
		boolean active,
		double x,
		double y,
		double z,
		float yaw,
		float pitch,
		Identifier dimension,
		OptionalInt followEntityId,
		OptionalInt subjectId,
		AudioMode audioMode) implements CustomPacketPayload {
	/** The camera is with whom it is about. */
	public CameraUpdatePayload(boolean active, double x, double y, double z, float yaw, float pitch, Identifier dimension, OptionalInt followEntityId, AudioMode audioMode) {
		this(active, x, y, z, yaw, pitch, dimension, followEntityId, followEntityId, audioMode);
	}

	public static final Type<CameraUpdatePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "camera_update"));
	public static final StreamCodec<RegistryFriendlyByteBuf, CameraUpdatePayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, CameraUpdatePayload::active,
			ByteBufCodecs.DOUBLE, CameraUpdatePayload::x,
			ByteBufCodecs.DOUBLE, CameraUpdatePayload::y,
			ByteBufCodecs.DOUBLE, CameraUpdatePayload::z,
			ByteBufCodecs.FLOAT, CameraUpdatePayload::yaw,
			ByteBufCodecs.FLOAT, CameraUpdatePayload::pitch,
			Identifier.STREAM_CODEC, CameraUpdatePayload::dimension,
			ByteBufCodecs.OPTIONAL_VAR_INT, CameraUpdatePayload::followEntityId,
			ByteBufCodecs.OPTIONAL_VAR_INT, CameraUpdatePayload::subjectId,
			GhostNet.enumCodec(AudioMode.values()), CameraUpdatePayload::audioMode,
			CameraUpdatePayload::new);

	@Override
	public Type<CameraUpdatePayload> type() {
		return TYPE;
	}
}
