package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ZoneBoundsTest {
	private static final Box3i BOX = Box3i.of(0, 0, 0, 9, 9, 9);

	private static void assertPos(double x, double y, double z, Pos actual) {
		assertEquals(x, actual.x(), 1e-6, () -> "x of " + actual);
		assertEquals(y, actual.y(), 1e-6, () -> "y of " + actual);
		assertEquals(z, actual.z(), 1e-6, () -> "z of " + actual);
	}

	@Test
	void freeInside() {
		var to = new Pos(8.3, 1.1, 6.7);
		assertEquals(to, ZoneBounds.slide(List.of(BOX), new Pos(5, 5, 5), to));
	}

	@Test
	void stopsAtFace() {
		assertPos(9.999, 5, 5, ZoneBounds.slide(List.of(BOX), new Pos(5, 5, 5), new Pos(20, 5, 5)));
	}

	@Test
	void stopsAtLowerAndTopFaces() {
		assertPos(0, 5, 5, ZoneBounds.slide(List.of(BOX), new Pos(5, 5, 5), new Pos(-20, 5, 5)));
		assertPos(5, 9.999, 5, ZoneBounds.slide(List.of(BOX), new Pos(5, 5, 5), new Pos(5, 20, 5)));
	}

	@Test
	void slidesAlongFace() {
		assertPos(9.999, 5, 8, ZoneBounds.slide(List.of(BOX), new Pos(9, 5, 5), new Pos(12, 5, 8)));
	}

	@Test
	void crossesTouchingBoxes() {
		var boxes = List.of(BOX, Box3i.of(10, 0, 0, 19, 9, 9));
		assertPos(15, 5, 5, ZoneBounds.slide(boxes, new Pos(5, 5, 5), new Pos(15, 5, 5)));
	}

	@Test
	void doesNotJumpAGap() {
		var boxes = List.of(BOX, Box3i.of(11, 0, 0, 99, 9, 9));
		assertPos(9.999, 5, 5, ZoneBounds.slide(boxes, new Pos(5, 5, 5), new Pos(55, 5, 5)));
	}

	@Test
	void outsideStartsAtNearestPoint() {
		var boxes = List.of(BOX, Box3i.of(100, 0, 0, 109, 9, 9));
		assertPos(100, 5, 9.999, ZoneBounds.slide(boxes, new Pos(-50, 5, 5), new Pos(90, 5, 30)));
	}

	@Test
	void insideCornerOfLShape() {
		// The wide box ends at x 10; the arm beyond it only covers z 0..5.
		var boxes = List.of(BOX, Box3i.of(10, 0, 0, 19, 9, 4));
		assertPos(9.999, 5, 8, ZoneBounds.slide(boxes, new Pos(5, 5, 8), new Pos(15, 5, 8)));
		var round = ZoneBounds.slide(boxes, new Pos(9, 5, 8), new Pos(12, 5, 3));
		assertTrue(round.x() > 10, "rounds the corner into the arm, was " + round);
		assertEquals(3, round.z(), 1e-6);
	}

	/** The server denies a camera outside the zone, so no move may ever end there. */
	@Test
	void neverLeavesTheZone() {
		var boxes = List.of(BOX, Box3i.of(10, 0, 0, 19, 9, 4), Box3i.of(5, 5, 5, 14, 14, 14), Box3i.of(25, 0, 0, 29, 9, 9));
		var random = new Random(1);
		var at = new Pos(5, 5, 5);
		for (int i = 0; i < 20_000; i++) {
			var from = at;
			var to = new Pos(at.x() + random.nextGaussian() * 8, at.y() + random.nextGaussian() * 8, at.z() + random.nextGaussian() * 8);
			at = ZoneBounds.slide(boxes, from, to);
			var end = at;
			assertTrue(boxes.stream().anyMatch(b -> b.contains(end)), () -> from + " to " + to + " ended at " + end);
			assertTrue(end.x() < 20, () -> "jumped the gap from " + from + " to " + to);
		}
	}

	@Test
	void reachIsTheWholeWayInside() {
		assertEquals(5, ZoneBounds.reach(List.of(BOX), new Pos(1, 1, 1), new Pos(4, 1, 5)), 1e-9);
	}

	@Test
	void reachEndsAtTheFace() {
		assertEquals(5, ZoneBounds.reach(List.of(BOX), new Pos(5, 5, 5), new Pos(20, 5, 5)), 1e-9);
		assertEquals(5, ZoneBounds.reach(List.of(BOX), new Pos(5, 5, 5), new Pos(5, -20, 5)), 1e-9);
		assertEquals(5 * Math.sqrt(2), ZoneBounds.reach(List.of(BOX), new Pos(5, 5, 5), new Pos(15, 5, 15)), 1e-9);
	}

	@Test
	void reachCrossesIntoATouchingBox() {
		var boxes = List.of(BOX, Box3i.of(10, 0, 0, 14, 9, 9), Box3i.of(17, 0, 0, 30, 9, 9));
		assertEquals(8, ZoneBounds.reach(boxes, new Pos(2, 5, 5), new Pos(10, 5, 5)), 1e-9);
		assertEquals(13, ZoneBounds.reach(boxes, new Pos(2, 5, 5), new Pos(25, 5, 5)), 1e-9, "stops at the gap");
	}

	@Test
	void reachFromOutsideIsNothing() {
		assertEquals(0, ZoneBounds.reach(List.of(BOX), new Pos(-1, 5, 5), new Pos(5, 5, 5)));
	}

	@Test
	void reachWithoutDistanceIsNothing() {
		assertEquals(0, ZoneBounds.reach(List.of(BOX), new Pos(5, 5, 5), new Pos(5, 5, 5)));
	}

	@Test
	void crossesWhatLiesOnTheWay() {
		var boxes = List.of(Box3i.of(50, 0, 0, 59, 9, 9), BOX);
		assertTrue(ZoneBounds.crosses(boxes, new Pos(-5, 5, 5), new Pos(15, 5, 5)));
		assertTrue(ZoneBounds.crosses(boxes, new Pos(15, 5, 5), new Pos(-5, 5, 5)), "backwards");
		assertTrue(ZoneBounds.crosses(boxes, new Pos(-1, 5, 2), new Pos(2, 5, -1)), "across a corner");
		assertTrue(ZoneBounds.crosses(boxes, new Pos(5, 5, 5), new Pos(5, 5, 5)), "standing in it");
	}

	@Test
	void doesNotCrossWhatLiesBeside() {
		var boxes = List.of(BOX);
		assertFalse(ZoneBounds.crosses(boxes, new Pos(-5, 5, 5), new Pos(-1, 5, 5)), "ends before it");
		assertFalse(ZoneBounds.crosses(boxes, new Pos(11, 5, 5), new Pos(20, 5, 5)), "begins after it");
		assertFalse(ZoneBounds.crosses(boxes, new Pos(-5, 12, 5), new Pos(15, 12, 5)), "passes above");
		assertFalse(ZoneBounds.crosses(boxes, new Pos(-3, 5, 1), new Pos(1, 5, -3)), "round a corner");
		assertFalse(ZoneBounds.crosses(boxes, new Pos(1, -3, 5), new Pos(-3, 1, 5)), "round a lower corner");
		assertFalse(ZoneBounds.crosses(boxes, new Pos(-5, -5, -5), new Pos(-1, -1, -1)), "slanting, ends before it");
		assertFalse(ZoneBounds.crosses(boxes, new Pos(11, 11, 11), new Pos(20, 20, 20)), "slanting, begins after it");
		assertFalse(ZoneBounds.crosses(boxes, new Pos(20, 5, 5), new Pos(20, 5, 5)), "standing outside");
	}
}
