package ghostcam.net;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Registers the ghost camera's payload types. Call once from the mod initializer, on both sides. */
public final class GhostNet {
	private GhostNet() {}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(CameraUpdatePayload.TYPE, CameraUpdatePayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ZoneEditPayload.TYPE, ZoneEditPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(OwnScreenPayload.TYPE, OwnScreenPayload.STREAM_CODEC);
		PayloadTypeRegistry.serverboundPlay().register(StayingMobsPayload.TYPE, StayingMobsPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(StayingMobsPayload.TYPE, StayingMobsPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ZoneEditResultPayload.TYPE, ZoneEditResultPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ViewGrantedPayload.TYPE, ViewGrantedPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ViewRevokedPayload.TYPE, ViewRevokedPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BodyDamagedPayload.TYPE, BodyDamagedPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ZoneListPayload.TYPE, ZoneListPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TargetViewPayload.TYPE, TargetViewPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TargetInfoPayload.TYPE, TargetInfoPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TargetWinPayload.TYPE, TargetWinPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TargetRunPayload.TYPE, TargetRunPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TargetAdvancementPayload.TYPE, TargetAdvancementPayload.STREAM_CODEC);
		PayloadTypeRegistry.clientboundPlay().register(TargetDeathPayload.TYPE, TargetDeathPayload.STREAM_CODEC);
	}

	/** An enum as its ordinal; an unknown ordinal fails the decode instead of picking a default. */
	static <E extends Enum<E>> StreamCodec<ByteBuf, E> enumCodec(E[] values) {
		return ByteBufCodecs.idMapper(i -> {
			if (i < 0 || i >= values.length) {
				throw new DecoderException("Unknown " + values[0].getDeclaringClass().getSimpleName() + " id " + i);
			}
			return values[i];
		}, Enum::ordinal);
	}
}
