package ghostcam.core.zone;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ZoneInfoTest {
	@Test
	void containsPointsOfEveryBox() {
		var zone = new ZoneInfo("a", "A", "minecraft:overworld", List.of(new Box3i(0, 0, 0, 9, 9, 9), new Box3i(20, 0, 0, 29, 9, 9)));
		assertTrue(zone.contains(new Pos(9.9, 5, 5)));
		assertTrue(zone.contains(new Pos(20, 5, 5)));
		assertFalse(zone.contains(new Pos(15, 5, 5)));
	}

	private static Camera camera(String id) {
		return new Camera(id, id, new Pos(1, 1, 1), 0, 0, null, CameraKind.FIXED);
	}

	@Test
	void camerasOfTheAreaComeFirst() {
		var all = List.of(camera("a"), camera("b"), camera("c"));
		var zone = new ZoneInfo("z", "Z", "w", List.of(new Box3i(0, 0, 0, 99, 9, 9)), all,
				List.of(new Area("left", "left", List.of(new Box3i(0, 0, 0, 9, 9, 9)), List.of("c", "b")),
						new Area("near", "near", List.of(new Box3i(5, 0, 0, 20, 9, 9)), List.of("b", "a"))), Optional.empty());
		assertEquals(all, zone.camerasFor(new Pos(50, 5, 5)));
		assertEquals(List.of(camera("c"), camera("b"), camera("a")), zone.camerasFor(new Pos(2, 5, 5)));
		assertEquals(List.of(camera("b"), camera("a"), camera("c")), zone.camerasFor(new Pos(15, 5, 5)));
		assertEquals(List.of(camera("c"), camera("b"), camera("a")), zone.camerasFor(new Pos(7, 5, 5)), "in two areas");
	}

	@Test
	void onlyEditorsAreToldTheRights() {
		var owner = new UUID(0, 1);
		var viewer = new UUID(0, 2);
		var zone = new Zone("z", "Z", "w", List.of(new Box3i(0, 0, 0, 9, 9, 9)), Set.of(owner), new Access.Listed(Set.of(owner, viewer)), List.of(), List.of(),
				new ZoneSettings(4, AudioMode.RUNNER, Optional.of("g"), new RunTimer(false, Set.of("a"))));
		assertEquals(Optional.empty(), ZoneInfo.of(zone).rights());
		var rights = ZoneInfo.forEditor(zone, id -> id.equals(owner) ? "Zoe" : "adam").rights().orElseThrow();
		assertEquals(List.of(new ZoneInfo.Person(viewer, "adam"), new ZoneInfo.Person(owner, "Zoe")), rights.viewers().orElseThrow());
		assertEquals(Optional.of("g"), rights.broadcastGroup());
		assertEquals(new RunTimer(false, Set.of("a")), rights.timer());
	}
}
