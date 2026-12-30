package ghostcam.net;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Area;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.RunTimer;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.core.zone.ZoneInfo;
import io.netty.buffer.ByteBuf;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Parts of zones. Lists are limited, as they may come from any client. */
final class ZoneCodecs {
	static final StreamCodec<ByteBuf, String> TEXT = ByteBufCodecs.stringUtf8(256);
	static final StreamCodec<ByteBuf, UUID> PLAYER = UUIDUtil.STREAM_CODEC;
	static final StreamCodec<ByteBuf, Box3i> BOX = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Box3i::minX,
			ByteBufCodecs.VAR_INT, Box3i::minY,
			ByteBufCodecs.VAR_INT, Box3i::minZ,
			ByteBufCodecs.VAR_INT, Box3i::maxX,
			ByteBufCodecs.VAR_INT, Box3i::maxY,
			ByteBufCodecs.VAR_INT, Box3i::maxZ,
			Box3i::new);
	static final StreamCodec<ByteBuf, List<Box3i>> BOXES = BOX.apply(ByteBufCodecs.list(ZoneEdits.MAX_BOXES));
	private static final StreamCodec<ByteBuf, Pos> POS = StreamCodec.composite(
			ByteBufCodecs.DOUBLE, Pos::x, ByteBufCodecs.DOUBLE, Pos::y, ByteBufCodecs.DOUBLE, Pos::z, Pos::new);
	static final StreamCodec<ByteBuf, Camera> CAMERA = StreamCodec.composite(
			TEXT, Camera::id,
			TEXT, Camera::name,
			POS, Camera::pos,
			ByteBufCodecs.FLOAT, Camera::yaw,
			ByteBufCodecs.FLOAT, Camera::pitch,
			ByteBufCodecs.optional(ByteBufCodecs.DOUBLE), c -> Optional.ofNullable(c.fov()),
			GhostNet.enumCodec(CameraKind.values()), Camera::kind,
			(id, name, pos, yaw, pitch, fov, kind) -> new Camera(id, name, pos, yaw, pitch, fov.orElse(null), kind));
	static final StreamCodec<ByteBuf, Area> AREA = StreamCodec.composite(
			TEXT, Area::id,
			TEXT, Area::name,
			BOXES, Area::boxes,
			TEXT.apply(ByteBufCodecs.list(ZoneEdits.MAX_CAMERAS)), Area::cameraIds,
			Area::new);
	private static final StreamCodec<ByteBuf, List<ZoneInfo.Person>> PEOPLE = StreamCodec.composite(
			PLAYER, ZoneInfo.Person::id, TEXT, ZoneInfo.Person::name, ZoneInfo.Person::new).apply(ByteBufCodecs.list());
	private static final StreamCodec<ByteBuf, RunTimer> TIMER = StreamCodec.composite(
			ByteBufCodecs.BOOL, RunTimer::everywhere,
			TEXT.apply(ByteBufCodecs.list()), t -> List.copyOf(t.areas()),
			(everywhere, areas) -> new RunTimer(everywhere, new HashSet<>(areas)));
	private static final StreamCodec<ByteBuf, ZoneInfo.Rights> RIGHTS = StreamCodec.composite(
			PEOPLE, ZoneInfo.Rights::owners,
			ByteBufCodecs.optional(PEOPLE), ZoneInfo.Rights::viewers,
			ByteBufCodecs.optional(TEXT), ZoneInfo.Rights::broadcastGroup,
			TIMER, ZoneInfo.Rights::timer,
			ZoneInfo.Rights::new);
	/** Zones made by command or by hand may have more of everything. */
	static final StreamCodec<ByteBuf, ZoneInfo> ZONE = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, ZoneInfo::id,
			ByteBufCodecs.STRING_UTF8, ZoneInfo::name,
			ByteBufCodecs.STRING_UTF8, ZoneInfo::dimension,
			BOX.apply(ByteBufCodecs.list()), ZoneInfo::boxes,
			CAMERA.apply(ByteBufCodecs.list()), ZoneInfo::cameras,
			AREA.apply(ByteBufCodecs.list()), ZoneInfo::areas,
			ByteBufCodecs.optional(RIGHTS), ZoneInfo::rights,
			ZoneInfo::new);

	private ZoneCodecs() {
	}
}
