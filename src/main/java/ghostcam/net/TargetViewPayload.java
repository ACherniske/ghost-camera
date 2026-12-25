package ghostcam.net;

import ghostcam.GhostCam;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C, every tick: where the followed entity stands and looks, without the rounding of Minecraft's own packets. */
public record TargetViewPayload(int entityId, long tick, double x, double y, double z, float eyeHeight, float yaw, float pitch)
		implements CustomPacketPayload {
	public static final Type<TargetViewPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "target_view"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TargetViewPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, TargetViewPayload::entityId,
			ByteBufCodecs.VAR_LONG, TargetViewPayload::tick,
			ByteBufCodecs.DOUBLE, TargetViewPayload::x,
			ByteBufCodecs.DOUBLE, TargetViewPayload::y,
			ByteBufCodecs.DOUBLE, TargetViewPayload::z,
			ByteBufCodecs.FLOAT, TargetViewPayload::eyeHeight,
			ByteBufCodecs.FLOAT, TargetViewPayload::yaw,
			ByteBufCodecs.FLOAT, TargetViewPayload::pitch,
			TargetViewPayload::new);

	@Override
	public Type<TargetViewPayload> type() {
		return TYPE;
	}
}
