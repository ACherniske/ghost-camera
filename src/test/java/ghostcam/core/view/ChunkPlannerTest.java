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
	void chunksOfABoxAreCountedWithoutListingThem() {
		assertEquals(1, ChunkPlanner.chunkCount(new Box3i(0, 0, 0, 15, 5, 15)));
		assertEquals(6, ChunkPlanner.chunkCount(new Box3i(-1, 0, 0, 16, 5, 16)));
		assertEquals(3_750_001L * 3_750_001L, ChunkPlanner.chunkCount(new Box3i(-30_000_000, 0, -30_000_000, 30_000_000, 5, 30_000_000)));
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

	@Test
	void farApartBoxesUseStreamingBecauseOfCoveringSquare() {
		var z = new Zone("z", "z", "minecraft:overworld",
				List.of(Box3i.of(0, 0, 0, 15, 10, 15), Box3i.of(100_000, 0, 0, 100_015, 10, 15)),
				Set.of(UUID.randomUUID()), new Access.Everyone(), List.of(), List.of(), ZoneSettings.defaults());
		assertEquals(2, ChunkPlanner.chunksOf(z.boxes()).size());
		assertEquals(ViewMode.STREAMING, ChunkPlanner.plan(z, ServerConfig.defaults()).mode());
	}

	@Test
	void coveringSquareAreaDoesNotOverflowAtWorldEdges() {
		var boxes = List.of(Box3i.of(-30_000_000, 0, 0, -30_000_000, 0, 0), Box3i.of(29_999_999, 0, 0, 29_999_999, 0, 0));
		assertTrue(ChunkPlanner.coveringSquareChunks(boxes) > 1_000_000L);
	}

	@Test
	void coveringSquareOfTenByTenIsElevenSquared() {
		assertEquals(121L, ChunkPlanner.coveringSquareChunks(List.of(Box3i.of(0, 0, 0, 159, 0, 159))));
	}
}
