package ghostcam.core.view;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.ChunkXZ;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneSettings;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChunkPlannerTest {
	/** Zone covering chunks 0..9 x 0..9. */
	static Zone tenByTen(List<Camera> cams) {
		return new Zone("z", "z", "minecraft:overworld", List.of(Box3i.of(0, -64, 0, 159, 200, 159)),
				Set.of(UUID.randomUUID()), new Access.Everyone(), List.of(), cams, ZoneSettings.defaults());
	}

	static ServerConfig wholeZoneMax(int chunks) {
		var d = ServerConfig.defaults();
		return new ServerConfig(d.enabled(), d.createZones(), d.useGhost(), d.maxZoneChunks(), chunks, d.maxGhostViewers());
	}

	static Camera cam(double x, double z) {
		return new Camera("c", "c", new Pos(x, 64, z), 0f, 0f, null, CameraKind.FIXED);
	}

	@Test
	void negativeCoordinatesUseFloorDivision() {
		assertEquals(Set.of(new ChunkXZ(-1, 0), new ChunkXZ(0, 0)),
				ChunkPlanner.chunksOf(List.of(Box3i.of(-1, 0, 0, 0, 0, 0))));
		assertEquals(Set.of(new ChunkXZ(-2, -1)), ChunkPlanner.chunksOf(List.of(Box3i.of(-17, 0, -16, -17, 0, -1))));
	}

	@Test
	void chunksOfUnionsBoxesWithoutDuplicates() {
		assertEquals(Set.of(new ChunkXZ(0, 0), new ChunkXZ(1, 0)),
				ChunkPlanner.chunksOf(List.of(Box3i.of(0, 0, 0, 15, 0, 0), Box3i.of(8, 0, 0, 20, 0, 0))));
	}

	@Test
	void smallZoneIsWholeZone() {
		var plan = ChunkPlanner.plan(tenByTen(List.of()), ServerConfig.defaults());
		assertEquals(ViewMode.WHOLE_ZONE, plan.mode());
		assertEquals(100, plan.resident().size());
	}

	@Test
	void largeZoneStreamsWithCameraPrefetch() {
		var plan = ChunkPlanner.plan(tenByTen(List.of(cam(8, 8))), wholeZoneMax(50));
		assertEquals(ViewMode.STREAMING, plan.mode());
		assertEquals(16, plan.resident().size());
		for (ChunkXZ c : plan.resident()) {
			assertTrue(c.x() >= 0 && c.x() <= 3 && c.z() >= 0 && c.z() <= 3, "outside zone: " + c);
		}
	}

	@Test
	void streamingWithoutCamerasHasNoResidentChunks() {
		var plan = ChunkPlanner.plan(tenByTen(List.of()), wholeZoneMax(50));
		assertEquals(ViewMode.STREAMING, plan.mode());
		assertTrue(plan.resident().isEmpty());
		assertEquals(0, plan.radius());
	}

	@Test
	void centerAndRadiusCoverResident() {
		var plan = ChunkPlanner.plan(tenByTen(List.of()), ServerConfig.defaults());
		assertEquals(5, plan.radius());
		for (ChunkXZ c : plan.resident()) {
			assertTrue(Math.max(Math.abs(c.x() - plan.center().x()), Math.abs(c.z() - plan.center().z())) <= plan.radius());
		}
	}
}
