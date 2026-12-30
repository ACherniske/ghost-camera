package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.geom.Pos;
import java.util.List;
import org.junit.jupiter.api.Test;

class VantageTest {
	private static final Pos EYES = new Pos(0, 1.6, 0);

	/** Between the walls of a box round the origin, 0 to {@code height} high. */
	private static Reveal.Room box(double x, double height, double z) {
		return (from, to) -> {
			double length = Math.hypot(Math.hypot(to.x() - from.x(), to.y() - from.y()), to.z() - from.z());
			double part = 1;
			double[][] sides = {{from.x(), to.x(), -x, x}, {from.y(), to.y(), 0, height}, {from.z(), to.z(), -z, z}};
			for (double[] s : sides) {
				double way = s[1] - s[0];
				if (way != 0) {
					part = Math.min(part, Math.max(0, ((way > 0 ? s[3] : s[2]) - s[0]) / way));
				}
			}
			return length * part;
		};
	}

	@Test
	void aRoomIsWatchedFromItsFarSideFromAbove() {
		Pos at = Vantage.corner(EYES, 0, List.of(new Pos(0, 1.6, 2), new Pos(0, 1.6, 4)), box(9, 6, 9));
		assertNotNull(at);
		assertTrue(at.z() > 5 && at.y() > 3, "before her and above, was " + at);
		assertTrue(Math.abs(at.x()) <= 8.8 && at.y() <= 5.8 && at.z() <= 8.8, "off the walls, was " + at);
	}

	@Test
	void aTunnelHasNoCorner() {
		assertNull(Vantage.corner(EYES, 90, List.of(), box(1.5, 3, 4)));
	}

	@Test
	void whatSheSoonLeavesIsNoRoomToWatch() {
		// A wall right ahead: none of where she goes is in sight.
		Reveal.Room room = (from, to) -> from.z() < 1 != to.z() < 1 ? 1 : box(9, 6, 9).clear(from, to);
		assertNull(Vantage.corner(EYES, 0, List.of(new Pos(0, 1.6, 3), new Pos(0, 1.6, 5)), room));
	}

	@Test
	void aDeathIsLeftBackwardsAndUp() {
		Pos camera = new Pos(0, 1.6, -3);
		Pos at = Vantage.away(new Pos(0, 0.6, 0), camera, box(9, 6, 9));
		assertNotNull(at);
		assertEquals(0, at.x(), 0.6);
		assertTrue(at.z() < -3.5 && at.y() > 2.5, "was " + at);
	}

	@Test
	void whereThereIsNoRoomTheCameraStays() {
		assertNull(Vantage.away(new Pos(0, 0.6, 0), new Pos(0, 1.6, -1), box(1.5, 2, 1.5)));
	}

	/** Whoever is killed often stands with the back to the wall. A lens right beside it shows half a wall. */
	@Test
	void aBodyInACornerIsSeenFromOffTheWalls() {
		Pos body = new Pos(-8.7, 0.5, -8.7);
		for (int turn = 0; turn <= 90; turn++) {
			double from = Math.toRadians(turn);
			Pos killer = new Pos(body.x() + 3 * Math.sin(from), 1.8, body.z() + 3 * Math.cos(from));
			Pos at = Vantage.near(body, killer, box(9, 6, 9), p -> true);
			assertNotNull(at, "from " + turn);
			assertTrue(at.x() > -8.6 && at.z() > -8.6, "off the walls from " + turn + ", was " + at);
			Pos to = Vantage.away(body, at, box(9, 6, 9));
			assertTrue(to == null || to.x() > -8.6 && to.z() > -8.6, "and on its way from " + turn + ", was " + to);
		}
	}

	@Test
	void aBodyIsSeenOnlyFromAGoodPlace() {
		Pos body = new Pos(0, 0.5, 0);
		Pos killer = new Pos(0, 1.8, 3);
		assertTrue(Vantage.near(body, killer, box(9, 6, 9), p -> p.x() < 0).x() < 0);
		assertNull(Vantage.near(body, killer, box(9, 6, 9), p -> false));
	}
}
