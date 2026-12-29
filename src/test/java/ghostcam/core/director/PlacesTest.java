package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.geom.Pos;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** She is at the origin and goes to z+ (yaw 0). */
class PlacesTest {
	private static final Pos EYES = new Pos(0, 1.6, 0);

	/** What a ray meets that goes on in small steps, where {@code solid} is a wall. */
	private static Reveal.Room room(Predicate<Pos> solid) {
		return (from, to) -> {
			double length = Math.hypot(Math.hypot(to.x() - from.x(), to.y() - from.y()), to.z() - from.z());
			for (double at = 0; at < length; at += 0.02) {
				double p = at / length;
				if (solid.test(new Pos(from.x() + (to.x() - from.x()) * p, from.y() + (to.y() - from.y()) * p, from.z() + (to.z() - from.z()) * p))) {
					return at;
				}
			}
			return length;
		};
	}

	private static boolean corridor(Pos p, double half) {
		return Math.abs(p.x()) > half || p.y() < 0 || p.y() > 3;
	}

	@Test
	void aRunnerIsPassedLowBesideTheWay() {
		Pos at = Places.flyBy(EYES, 0, 5, 1, room(p -> p.y() < 0));
		assertNotNull(at);
		assertTrue(at.z() >= 5 && at.z() <= 10, "ahead, was " + at);
		assertTrue(Math.abs(at.x()) >= 1.3 && Math.abs(at.x()) <= 2.6, "beside, was " + at);
		assertTrue(at.y() < 1.2 && at.y() > 0.3, "low, was " + at);
	}

	@Test
	void aCorridorHasRoomForItAtTheWall() {
		Pos at = Places.flyBy(EYES, 0, 5, 1, room(p -> corridor(p, 2)));
		assertNotNull(at);
		assertTrue(Math.abs(at.x()) <= 1.61, "off the wall, was " + at);
	}

	@Test
	void aNarrowCorridorOrOneThatEndsHasNone() {
		assertNull(Places.flyBy(EYES, 0, 5, 1, room(p -> corridor(p, 1))));
		assertNull(Places.flyBy(EYES, 0, 5, 1, room(p -> p.z() > 6)));
	}

	@Test
	void whoSoonTurnsOffIsNotPassed() {
		// She would be in the picture for hardly more than two seconds.
		assertNull(Places.flyBy(EYES, 0, 5, 1, room(p -> p.y() < 0 || p.z() > 12)));
	}

	/** The wall beside the camera ends a side way that she may take: from there she would be gone at once. */
	@Test
	void whoMayTurnOffBehindAWallIsNotPassedThere() {
		// A passage goes off to x+ before the camera, and past it the corridor goes on.
		Reveal.Room crossing = room(p -> p.y() < 0 || p.y() > 3 || Math.abs(p.x()) > 2 && !(p.x() > 0 && p.z() > 1.5 && p.z() < 5));
		Pos at = Places.flyBy(EYES, 0, 5, -1, crossing);
		assertTrue(at == null || crossing.clear(at, new Pos(3.2, 1.6, 3.8)) >= Math.hypot(Math.hypot(at.x() - 3.2, at.y() - 1.6), at.z() - 3.8) - 0.05, "loses her round the corner, was " + at);
		assertNotNull(at, "from the other side it would see her");
		assertTrue(at.x() < 0, "was " + at);
	}

	/** A camera three blocks beside her, that goes along with her at three blocks a second. */
	private static boolean room(Reveal.Room room) {
		return Places.keepsRoom(EYES, new Pos(3, 1.6, 0), new Pos(0, 0, 5.4), new double[] {0, 40, -40}, 1.9, room);
	}

	@Test
	void aPillarSoonBesideTheWayIsSeenBeforehand() {
		assertTrue(room(room(p -> p.y() < 0)));
		assertFalse(room(room(p -> p.x() > 1 && p.z() > 1.5 && p.z() < 2.5)), "a pillar that is behind her at the end");
		assertFalse(room(room(p -> p.x() > 1 && p.z() > 4.5)), "a wall at the end");
		assertTrue(room(room(p -> p.z() > 1 && p.z() < 1.5)), "through a wall she does not go");
	}

	/** She does not run up to the side walls of a hall: only a way that goes on is one that she may take. */
	@Test
	void aWideHallHasRoomBesideHer() {
		Reveal.Room hall = room(p -> p.y() < 0 || Math.abs(p.x()) > 5.5);
		assertTrue(Places.keepsRoom(EYES, new Pos(3, 1.6, 0), new Pos(0, 0, 10), new double[] {0, 40, -40}, 1.9, hall));
	}

	@Test
	void theCameraDoesNotLookUpSteeply() {
		Pos at = Places.flyBy(EYES, 0, 5, 1, room(p -> corridor(p, 2)));
		assertNotNull(at);
		assertTrue(Math.toDegrees(Math.atan2(EYES.y() - at.y(), Math.abs(at.x()))) < 24, "was " + at);
	}

	/** A corridor of this width up to z = 6, and then a room. */
	private static Reveal.Room door(double half) {
		return room(p -> p.y() < 0 || p.y() > 4 || (p.z() < 6 ? Math.abs(p.x()) > half : Math.abs(p.x()) > 6 || p.z() > 16));
	}

	@Test
	void whoComesThroughADoorIsWaitedForInTheRoom() {
		Pos at = Places.doorway(EYES, 0, 5, 1, door(1));
		assertNotNull(at);
		assertTrue(at.z() > 8 && at.z() < 13, "in the room, was " + at);
		assertTrue(Math.abs(at.x()) > 0.8, "not in the way, was " + at);
	}

	@Test
	void noDoorNoWaiting() {
		assertNull(Places.doorway(EYES, 0, 5, 1, room(p -> p.y() < 0)), "a field");
		assertNull(Places.doorway(EYES, 0, 5, 1, room(p -> corridor(p, 1))), "only a corridor");
		assertNull(Places.doorway(EYES, 0, 1.2, 1, door(1)), "it takes too long");
	}

	@Test
	void theHandIsSeenFromBesideHer() {
		Pos hand = new Pos(0, 0.9, 1.5);
		Pos at = Places.hand(EYES, hand, 1, room(p -> p.y() < 0 || p.z() > 1.7));
		assertNotNull(at);
		assertTrue(Math.abs(at.x()) > 1.3, "beside, was " + at);
		assertEquals(2.2, Math.hypot(Math.hypot(at.x() - hand.x(), at.y() - hand.y()), at.z() - hand.z()), 0.7);
		assertNull(Places.hand(EYES, hand, 1, room(p -> corridor(p, 0.7))));
	}

	/** A row of blocks along the way hides her legs. */
	@Test
	void aWallAsHighAsTheHipsIsNotFilmedOver() {
		Pos at = Places.flyBy(EYES, 0, 5, 1, room(p -> p.y() < 0 || p.x() > 0.8 && p.x() < 1.2 && p.y() < 0.95));
		assertNotNull(at);
		assertTrue(at.x() < 0, "from the other side, was " + at);
		assertNull(Places.flyBy(EYES, 0, 5, 1, room(p -> p.y() < 0 || Math.abs(p.x()) > 0.8 && Math.abs(p.x()) < 1.2 && p.y() < 0.95)));
	}

	@Test
	void whoRunsOffALedgeIsNotWaitedFor() {
		assertNull(Places.flyBy(EYES, 0, 5, 1, room(p -> p.y() < 0 && p.z() < 4)));
	}
}
