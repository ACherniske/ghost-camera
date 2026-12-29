package ghostcam.server;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.ChunkXZ;
import ghostcam.core.view.ChunkPlan;
import ghostcam.core.view.ViewMode;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GhostChunkViewTest {
	/** Older versions read a registry for the views. */
	@BeforeAll
	static void start() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	/** Chunks 0..9 x 0..9. */
	static Set<ChunkXZ> tenByTen() {
		Set<ChunkXZ> out = new HashSet<>();
		for (int x = 0; x <= 9; x++) {
			for (int z = 0; z <= 9; z++) {
				out.add(new ChunkXZ(x, z));
			}
		}
		return out;
	}

	@Test
	void wholeZoneContainsPlanChunksPlusOneRing() {
		var resident = Set.of(new ChunkXZ(0, 0), new ChunkXZ(1, 0), new ChunkXZ(-3, 7));
		var view = GhostChunkView.wholeZone(new ChunkPlan(ViewMode.WHOLE_ZONE, resident, new ChunkXZ(-1, 3), 4));

		for (ChunkXZ c : resident) {
			assertTrue(view.contains(c.x(), c.z(), false), "zone chunk in view distance " + c);
			assertTrue(view.contains(c.x(), c.z(), true), "zone chunk tracked " + c);
		}
		assertTrue(view.contains(2, 1, true), "ring chunk tracked (the client needs it to draw (1,0))");
		assertFalse(view.contains(2, 1, false), "ring chunk is not in view distance");
		assertFalse(view.contains(3, 0, true), "two past the zone is not tracked");
		assertFalse(view.contains(-1, 3, true), "plan centre outside the zone is not tracked");
		Set<ChunkPos> visited = new HashSet<>();
		view.forEach(visited::add);
		assertTrue(visited.containsAll(Set.of(new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(-3, 7))));
		assertEquals(3 + 10 + 8, visited.size(), "zone chunks + ring around the 2x1 pair + ring around the single chunk");
	}

	@Test
	void streamingClipsToZoneAndSquare() {
		var view = GhostChunkView.streaming(tenByTen(), new ChunkXZ(8, 8), 2);

		assertTrue(view.contains(9, 9, false), "zone corner inside the square");
		assertTrue(view.contains(6, 6, false), "square corner");
		assertFalse(view.contains(5, 8, false), "one past the square");
		assertTrue(view.contains(5, 8, true), "one past the square is the ring");
		assertFalse(view.contains(4, 8, true), "two past the square");
		assertFalse(view.contains(10, 8, false), "in the square but outside the zone");
		assertEquals(16, view.chunks().size(), "x and z each 6..9");

		var middle = GhostChunkView.streaming(tenByTen(), new ChunkXZ(5, 5), 2);
		assertTrue(middle.contains(7, 7, false), "far square corner inside the zone");
		assertTrue(middle.contains(3, 3, false), "near square corner inside the zone");
		assertFalse(middle.contains(8, 5, false), "one past the far edge");
		assertEquals(25, middle.chunks().size(), "full 5x5 square");
	}

	@Test
	void equalViewsAreEqual() {
		assertEquals(GhostChunkView.streaming(tenByTen(), new ChunkXZ(8, 8), 2),
				GhostChunkView.streaming(tenByTen(), new ChunkXZ(8, 8), 2));
		var plan = new ChunkPlan(ViewMode.WHOLE_ZONE, tenByTen(), new ChunkXZ(4, 4), 5);
		assertEquals(GhostChunkView.wholeZone(plan), GhostChunkView.wholeZone(plan));
		assertNotEquals(GhostChunkView.streaming(tenByTen(), new ChunkXZ(8, 8), 2),
				GhostChunkView.streaming(tenByTen(), new ChunkXZ(7, 8), 2));
	}

	private static Set<ChunkPos> tracked(GhostChunkView view) {
		Set<ChunkPos> out = new HashSet<>();
		view.forEach(out::add);
		return out;
	}

	@Test
	void differenceBetweenGhostViewsReportsOnlyChanges() {
		var from = GhostChunkView.streaming(tenByTen(), new ChunkXZ(5, 5), 2);
		var to = GhostChunkView.streaming(tenByTen(), new ChunkXZ(6, 5), 2);
		Set<ChunkPos> entered = new HashSet<>();
		Set<ChunkPos> left = new HashSet<>();
		GhostChunkView.difference(from, to, entered::add, left::add);

		Set<ChunkPos> expectedLeft = new HashSet<>(tracked(from));
		expectedLeft.removeAll(tracked(to));
		Set<ChunkPos> expectedEntered = new HashSet<>(tracked(to));
		expectedEntered.removeAll(tracked(from));
		assertEquals(expectedLeft, left);
		assertEquals(expectedEntered, entered);
		assertEquals(7, left.size(), "column x=2, z 2..8");
		assertEquals(7, entered.size(), "column x=9, z 2..8");
	}

	@Test
	void differenceFromVanillaViewKeepsSharedChunks() {
		ChunkTrackingView body = ChunkTrackingView.of(new ChunkPos(4, 4), 2);
		var ghost = GhostChunkView.streaming(tenByTen(), new ChunkXZ(6, 4), 2);
		Set<ChunkPos> entered = new HashSet<>();
		Set<ChunkPos> left = new HashSet<>();
		GhostChunkView.difference(body, ghost, entered::add, left::add);
		GhostChunkView.difference(ghost, body, entered::add, left::add);

		for (ChunkPos p : left) {
			assertFalse(body.contains(p) && ghost.contains(p), "shared chunk left: " + p);
		}
		for (ChunkPos p : entered) {
			assertFalse(body.contains(p) && ghost.contains(p), "shared chunk entered: " + p);
		}
		assertFalse(left.isEmpty(), "chunks only one view has are reported");
	}
}
