package ghostcam.net;

import ghostcam.GhostCam;
import ghostcam.core.run.RunClock;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C, when it changes and once a second: the timed run of the followed player. The client counts on by itself. */
public record TargetRunPayload(int entityId, RunClock.State state, int ticks) implements CustomPacketPayload {
	public static final Type<TargetRunPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "target_run"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TargetRunPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, TargetRunPayload::entityId,
			GhostNet.enumCodec(RunClock.State.values()), TargetRunPayload::state,
			ByteBufCodecs.VAR_INT, TargetRunPayload::ticks,
			TargetRunPayload::new);

	@Override
	public Type<TargetRunPayload> type() {
		return TYPE;
	}
}
