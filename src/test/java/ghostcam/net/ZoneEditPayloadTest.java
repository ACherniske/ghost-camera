package ghostcam.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Area;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.RunTimer;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneInfo;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

class ZoneEditPayloadTest {
	private static final Box3i BOX = Box3i.of(-30_000_000, -64, 5, 6, 319, 30_000_000);
	private static final Camera CAMERA = new Camera("door", "Door", new Pos(1.5, 2.5, 3.5), 90, -10, 70.0, CameraKind.LOOK_AT_TARGET);
	private static final Camera PLAIN = new Camera("b", "B", new Pos(1, 2, 3), 0, 0, null, CameraKind.FIXED);
	private static final UUID PLAYER = new UUID(1, 2);
	private static final List<ZoneEdit> ALL = List.of(new ZoneEdit.Create("Decked Out", "minecraft:overworld", BOX), new ZoneEdit.Delete("z"),
			new ZoneEdit.Rename("z", "ダンジョン"), new ZoneEdit.AddBox("z", BOX), new ZoneEdit.RemoveBox("z", BOX), new ZoneEdit.OpenToAll("z", true),
			new ZoneEdit.AddPlayer("z", PLAYER, true), new ZoneEdit.RemovePlayer("z", PLAYER, false), new ZoneEdit.BroadcastGroup("z", Optional.of("g")),
			new ZoneEdit.AddCamera("z", CAMERA), new ZoneEdit.RenameCamera("z", "door", "Gate"), new ZoneEdit.RemoveCamera("z", "door"), new ZoneEdit.ChangeCamera("z", CAMERA),
			new ZoneEdit.PutArea("z", new Area("a", "A", List.of(BOX), List.of("door"))), new ZoneEdit.RemoveArea("z", "a"),
			new ZoneEdit.TimeRuns("z", Optional.empty(), true), new ZoneEdit.TimeRuns("z", Optional.of("a"), false));

	private static RegistryFriendlyByteBuf buffer() {
		return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
	}

	@Test
	void everyKindRoundTrips() {
		assertEquals(ZoneEdit.class.getPermittedSubclasses().length, ALL.stream().map(Object::getClass).collect(Collectors.toSet()).size(), "all kinds tried");
		for (ZoneEdit edit : ALL) {
			var buf = buffer();
			ZoneEditPayload.STREAM_CODEC.encode(buf, new ZoneEditPayload(edit));
			assertEquals(edit, ZoneEditPayload.STREAM_CODEC.decode(buf).edit());
			assertEquals(0, buf.readableBytes());
		}
	}

	@Test
	void anUnknownKindFails() {
		var buf = buffer();
		buf.writeByte(200);
		assertThrows(DecoderException.class, () -> ZoneEditPayload.STREAM_CODEC.decode(buf));
	}

	@Test
	void anEndlessListFails() {
		var buf = buffer();
		var many = Collections.nCopies(65, BOX);
		assertThrows(RuntimeException.class, () -> {
			ZoneEditPayload.STREAM_CODEC.encode(buf, new ZoneEditPayload(new ZoneEdit.PutArea("z", new Area("a", "A", many, List.of()))));
			ZoneEditPayload.STREAM_CODEC.decode(buf);
		});
	}

	@Test
	void zonesGoWithTheirCamerasAndRights() {
		var rights = new ZoneInfo.Rights(List.of(new ZoneInfo.Person(PLAYER, "Tester")), Optional.of(List.of()), Optional.of("g"), new RunTimer(true, Set.of("a", "b")));
		var zone = new ZoneInfo("z", "Z", "minecraft:overworld", List.of(BOX), List.of(CAMERA, PLAIN),
				List.of(new Area("a", "A", List.of(BOX), List.of("b"))), Optional.of(rights));
		var buf = buffer();
		ZoneListPayload.STREAM_CODEC.encode(buf, new ZoneListPayload(List.of(zone, ZoneInfoFor.viewer(zone))));
		assertEquals(List.of(zone, ZoneInfoFor.viewer(zone)), ZoneListPayload.STREAM_CODEC.decode(buf).zones());
	}

	@Test
	void theAnswerRoundTrips() {
		for (var answer : List.of(new ZoneEditResultPayload(Optional.empty()), new ZoneEditResultPayload(Optional.of("too large")))) {
			var buf = buffer();
			ZoneEditResultPayload.STREAM_CODEC.encode(buf, answer);
			assertEquals(answer, ZoneEditResultPayload.STREAM_CODEC.decode(buf));
		}
	}

	private static final class ZoneInfoFor {
		static ZoneInfo viewer(ZoneInfo z) {
			return new ZoneInfo(z.id(), z.name(), z.dimension(), z.boxes(), z.cameras(), z.areas(), Optional.empty());
		}
	}
}
