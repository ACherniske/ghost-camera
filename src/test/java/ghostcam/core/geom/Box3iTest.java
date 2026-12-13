package ghostcam.core.geom;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class Box3iTest {
	@Test
	void ofNormalizesCornerOrder() {
		assertEquals(Box3i.of(0, 0, 0, 10, 5, 10), Box3i.of(10, 5, 10, 0, 0, 0));
	}

	@Test
	void containsCoversWholeMaxBlock() {
		var b = Box3i.of(0, 0, 0, 9, 9, 9);
		assertTrue(b.contains(new Pos(9.99, 9.5, 0.0)));
		assertFalse(b.contains(new Pos(10.0, 5, 5)));
		assertTrue(b.contains(new Pos(0.0, 0.0, 0.0)));
	}

	@Test
	void containsWithMargin() {
		var b = Box3i.of(0, 0, 0, 9, 9, 9);
		assertTrue(b.containsWithMargin(new Pos(11.5, 5, 5), 2.0));
		assertFalse(b.containsWithMargin(new Pos(12.5, 5, 5), 2.0));
	}

	@Test
	void intersects() {
		assertTrue(Box3i.of(0, 0, 0, 9, 9, 9).intersects(Box3i.of(9, 9, 9, 20, 20, 20)));
		assertFalse(Box3i.of(0, 0, 0, 9, 9, 9).intersects(Box3i.of(10, 0, 0, 20, 9, 9)));
	}

	@Test
	void constructorRejectsInverted() {
		assertThrows(IllegalArgumentException.class, () -> new Box3i(5, 0, 0, 0, 0, 0));
	}

	@Test
	void posIsFinite() {
		assertTrue(new Pos(1, 2, 3).isFinite());
		assertFalse(new Pos(Double.NaN, 2, 3).isFinite());
		assertFalse(new Pos(1, Double.POSITIVE_INFINITY, 3).isFinite());
	}
}
