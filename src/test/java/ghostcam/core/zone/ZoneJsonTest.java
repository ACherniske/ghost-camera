package ghostcam.core.zone;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ZoneJsonTest {
	@Test
	void roundTripsFullZone() {
		var a = UUID.fromString("00000000-0000-0000-0000-00000000000a");
		var b = UUID.fromString("00000000-0000-0000-0000-00000000000b");
		var c1 = new Camera("c1", "Gate", new Pos(1.5, 64, -3.25), 180f, -12.5f, 70.0, CameraKind.FIXED);
		var c2 = new Camera("c2", "Tower", new Pos(-40, 90, 12), 0f, 30f, null, CameraKind.LOOK_AT_TARGET);
		var area = new Area("village", "Graywick Village", List.of(Box3i.of(-10, 0, -10, 10, 80, 10)), List.of("c2", "c1"));
		var z = new Zone("do3", "Decked Out 3", "minecraft:overworld",
				List.of(Box3i.of(-100, -64, -100, 100, 120, 100), Box3i.of(101, 0, 0, 150, 50, 20)),
				Set.of(a), new Access.Listed(Set.of(a, b)), List.of(area), List.of(c1, c2),
				new ZoneSettings(6.0, AudioMode.CAMERA, Optional.of("Decked Out"), new RunTimer(true, Set.of("a", "b"))));
		var z2 = new Zone("empty", "Plain", "minecraft:the_nether", List.of(Box3i.of(0, 0, 0, 1, 1, 1)),
				Set.of(b), new Access.Everyone(), List.of(), List.of(), ZoneSettings.defaults());

		assertEquals(List.of(z, z2), ZoneJson.fromJson(ZoneJson.toJson(List.of(z, z2))));
	}

	/** Zones from before there was a timer have none. */
	@Test
	void noTimerIsNotWritten() {
		var z = new Zone("a", "A", "w", List.of(Box3i.of(0, 0, 0, 1, 1, 1)), Set.of(), new Access.Everyone(), List.of(), List.of(), ZoneSettings.defaults());
		String json = ZoneJson.toJson(List.of(z));
		assertFalse(json.contains("timer"), json);
		assertEquals(RunTimer.OFF, ZoneJson.fromJson(json).getFirst().settings().timer());
	}

	@Test
	void rejectsUnknownVersion() {
		assertThrows(IllegalArgumentException.class, () -> ZoneJson.fromJson("{\"version\":2,\"zones\":[]}"));
	}
}
