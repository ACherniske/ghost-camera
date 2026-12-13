package ghostcam.core.zone;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ZoneTest {
	static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000001");

	static Camera cam(String id) {
		return new Camera(id, "Cam " + id, new Pos(1, 2, 3), 90f, 10f, null, CameraKind.FIXED);
	}

	static Zone zone(List<Box3i> boxes, List<Area> areas, List<Camera> cams) {
		return new Zone("z1", "Zone 1", "minecraft:overworld", boxes, Set.of(OWNER),
				new Access.Everyone(), areas, cams, ZoneSettings.defaults());
	}

	@Test
	void rejectsEmptyBoxes() {
		assertThrows(IllegalArgumentException.class, () -> zone(List.of(), List.of(), List.of()));
	}

	@Test
	void rejectsAreaWithUnknownCamera() {
		var area = new Area("a1", "Village", List.of(Box3i.of(0, 0, 0, 5, 5, 5)), List.of("missing"));
		assertThrows(IllegalArgumentException.class,
				() -> zone(List.of(Box3i.of(0, 0, 0, 9, 9, 9)), List.of(area), List.of(cam("c1"))));
	}

	@Test
	void camerasForKeepsAreaOrder() {
		var area = new Area("a1", "Village", List.of(Box3i.of(0, 0, 0, 5, 5, 5)), List.of("c2", "c1"));
		var z = zone(List.of(Box3i.of(0, 0, 0, 9, 9, 9)), List.of(area), List.of(cam("c1"), cam("c2")));
		assertEquals(List.of("c2", "c1"), z.camerasFor(area).stream().map(Camera::id).toList());
	}

	@Test
	void containsChecksEveryBox() {
		var z = zone(List.of(Box3i.of(0, 0, 0, 9, 9, 9), Box3i.of(100, 0, 0, 109, 9, 9)), List.of(), List.of());
		assertTrue(z.contains(new Pos(105, 5, 5)));
		assertFalse(z.contains(new Pos(50, 5, 5)));
	}

	@Test
	void listedAccessAllowsOnlyListed() {
		var other = UUID.fromString("00000000-0000-0000-0000-000000000002");
		Access a = new Access.Listed(Set.of(OWNER));
		assertTrue(a.allows(OWNER));
		assertFalse(a.allows(other));
		assertTrue(new Access.Everyone().allows(other));
	}

	@Test
	void settingsDefaultsMatchPlan() {
		assertEquals(new ZoneSettings(4.0, AudioMode.RUNNER, Optional.empty()), ZoneSettings.defaults());
	}

	@Test
	void rejectsDuplicateCameraIds() {
		assertThrows(IllegalArgumentException.class,
				() -> zone(List.of(Box3i.of(0, 0, 0, 9, 9, 9)), List.of(), List.of(cam("c1"), cam("c1"))));
	}

	@Test
	void rejectsDuplicateAreaIds() {
		var a = new Area("a1", "Village", List.of(Box3i.of(0, 0, 0, 5, 5, 5)), List.of());
		assertThrows(IllegalArgumentException.class,
				() -> zone(List.of(Box3i.of(0, 0, 0, 9, 9, 9)), List.of(a, a), List.of()));
	}
}
