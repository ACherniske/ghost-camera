package ghostcam.net;

import ghostcam.GhostCam;
import ghostcam.core.zone.ZoneEdit;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S: one change to a zone. The server answers with a {@link ZoneEditResultPayload}. */
public record ZoneEditPayload(ZoneEdit edit) implements CustomPacketPayload {
	public static final Type<ZoneEditPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "zone_edit"));

	private record Kind<E extends ZoneEdit>(Class<E> type, StreamCodec<ByteBuf, E> codec) {
		void write(ByteBuf buf, ZoneEdit edit) {
			codec.encode(buf, type.cast(edit));
		}
	}

	private static final StreamCodec<ByteBuf, String> TEXT = ZoneCodecs.TEXT;
	/** The place in this list is what is sent, so new kinds go last. */
	private static final List<Kind<?>> KINDS = List.of(
			new Kind<>(ZoneEdit.Create.class, StreamCodec.composite(TEXT, ZoneEdit.Create::name, TEXT, ZoneEdit.Create::dimension,
					ZoneCodecs.BOX, ZoneEdit.Create::box, ZoneEdit.Create::new)),
			new Kind<>(ZoneEdit.Delete.class, StreamCodec.composite(TEXT, ZoneEdit.Delete::zone, ZoneEdit.Delete::new)),
			new Kind<>(ZoneEdit.Rename.class, StreamCodec.composite(TEXT, ZoneEdit.Rename::zone, TEXT, ZoneEdit.Rename::name, ZoneEdit.Rename::new)),
			new Kind<>(ZoneEdit.AddBox.class, StreamCodec.composite(TEXT, ZoneEdit.AddBox::zone, ZoneCodecs.BOX, ZoneEdit.AddBox::box, ZoneEdit.AddBox::new)),
			new Kind<>(ZoneEdit.RemoveBox.class, StreamCodec.composite(TEXT, ZoneEdit.RemoveBox::zone, ZoneCodecs.BOX, ZoneEdit.RemoveBox::box, ZoneEdit.RemoveBox::new)),
			new Kind<>(ZoneEdit.OpenToAll.class, StreamCodec.composite(TEXT, ZoneEdit.OpenToAll::zone, ByteBufCodecs.BOOL, ZoneEdit.OpenToAll::open, ZoneEdit.OpenToAll::new)),
			new Kind<>(ZoneEdit.AddPlayer.class, StreamCodec.composite(TEXT, ZoneEdit.AddPlayer::zone, ZoneCodecs.PLAYER, ZoneEdit.AddPlayer::player,
					ByteBufCodecs.BOOL, ZoneEdit.AddPlayer::owner, ZoneEdit.AddPlayer::new)),
			new Kind<>(ZoneEdit.RemovePlayer.class, StreamCodec.composite(TEXT, ZoneEdit.RemovePlayer::zone, ZoneCodecs.PLAYER, ZoneEdit.RemovePlayer::player,
					ByteBufCodecs.BOOL, ZoneEdit.RemovePlayer::owner, ZoneEdit.RemovePlayer::new)),
			new Kind<>(ZoneEdit.BroadcastGroup.class, StreamCodec.composite(TEXT, ZoneEdit.BroadcastGroup::zone,
					ByteBufCodecs.optional(TEXT), ZoneEdit.BroadcastGroup::group, ZoneEdit.BroadcastGroup::new)),
			new Kind<>(ZoneEdit.AddCamera.class, StreamCodec.composite(TEXT, ZoneEdit.AddCamera::zone, ZoneCodecs.CAMERA, ZoneEdit.AddCamera::camera, ZoneEdit.AddCamera::new)),
			new Kind<>(ZoneEdit.RenameCamera.class, StreamCodec.composite(TEXT, ZoneEdit.RenameCamera::zone, TEXT, ZoneEdit.RenameCamera::camera,
					TEXT, ZoneEdit.RenameCamera::name, ZoneEdit.RenameCamera::new)),
			new Kind<>(ZoneEdit.RemoveCamera.class, StreamCodec.composite(TEXT, ZoneEdit.RemoveCamera::zone, TEXT, ZoneEdit.RemoveCamera::camera, ZoneEdit.RemoveCamera::new)),
			new Kind<>(ZoneEdit.PutArea.class, StreamCodec.composite(TEXT, ZoneEdit.PutArea::zone, ZoneCodecs.AREA, ZoneEdit.PutArea::area, ZoneEdit.PutArea::new)),
			new Kind<>(ZoneEdit.RemoveArea.class, StreamCodec.composite(TEXT, ZoneEdit.RemoveArea::zone, TEXT, ZoneEdit.RemoveArea::area, ZoneEdit.RemoveArea::new)),
			new Kind<>(ZoneEdit.TimeRuns.class, StreamCodec.composite(TEXT, ZoneEdit.TimeRuns::zone, ByteBufCodecs.optional(TEXT), ZoneEdit.TimeRuns::area,
					ByteBufCodecs.BOOL, ZoneEdit.TimeRuns::on, ZoneEdit.TimeRuns::new)),
			new Kind<>(ZoneEdit.ChangeCamera.class, StreamCodec.composite(TEXT, ZoneEdit.ChangeCamera::zone, ZoneCodecs.CAMERA, ZoneEdit.ChangeCamera::camera, ZoneEdit.ChangeCamera::new)));

	public static final StreamCodec<RegistryFriendlyByteBuf, ZoneEditPayload> STREAM_CODEC = StreamCodec.of(
			(buf, payload) -> {
				for (int i = 0; i < KINDS.size(); i++) {
					if (KINDS.get(i).type().isInstance(payload.edit())) {
						buf.writeByte(i);
						KINDS.get(i).write(buf, payload.edit());
						return;
					}
				}
				throw new IllegalStateException("no codec for " + payload.edit());
			},
			buf -> {
				int kind = buf.readUnsignedByte();
				if (kind >= KINDS.size()) {
					throw new DecoderException("Unknown zone edit " + kind);
				}
				return new ZoneEditPayload(KINDS.get(kind).codec().decode(buf));
			});

	@Override
	public Type<ZoneEditPayload> type() {
		return TYPE;
	}
}
