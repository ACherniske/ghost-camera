package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.geom.Pos;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AmbushTest {
	private static final UUID MOB = new UUID(0, 1);
	private static final UUID OTHER = new UUID(0, 2);

	private static Ambush watching() {
		var ambush = new Ambush();
		ambush.start(0);
		return ambush;
	}

	private static boolean comes(Ambush ambush, double seconds) {
		return ambush.surprises(MOB, 8, 1, true, 0, seconds);
	}

	@Test
	void nearAttackersThatLookSurprise() {
		var ambush = watching();
		assertTrue(ambush.surprises(MOB, 14, 0.7, true, 0, 5));
		assertTrue(ambush.surprises(MOB, 2.5, 1, false, 1, 5));
		assertFalse(ambush.surprises(MOB, 14.1, 1, true, 5, 5), "too far");
		assertFalse(ambush.surprises(MOB, 2.4, 1, true, 5, 5), "there already");
		assertFalse(ambush.surprises(MOB, 8, 0.69, true, 5, 5), "looks elsewhere");
		assertFalse(ambush.surprises(MOB, 8, 1, false, 0.9, 5), "only strolls");
	}

	@Test
	void aMobThatWasSeenIsNoSurpriseForAWhile() {
		var ambush = watching();
		ambush.saw(MOB, 5);
		assertFalse(comes(ambush, 14.9));
		assertTrue(ambush.surprises(OTHER, 8, 1, true, 0, 6), "another one is");
		assertTrue(comes(ambush, 15));
	}

	@Test
	void nobodyIsSurprisedRightAfterBeingHurt() {
		var ambush = watching();
		ambush.hurt(10);
		assertFalse(comes(ambush, 12.9));
		assertTrue(comes(ambush, 13));
	}

	@Test
	void theFirstSecondsOfAFilmDoNotCount() {
		var ambush = watching();
		assertFalse(comes(ambush, 2.9));
		assertTrue(comes(ambush, 3));
		ambush.saw(MOB, 4);
		ambush.start(20);
		assertFalse(comes(ambush, 22.9));
		assertTrue(comes(ambush, 23));
	}

	@Test
	void openChestsAndWallsHideAMob() {
		assertTrue(Ambush.inView(0.5, true, false));
		assertFalse(Ambush.inView(0.49, true, false));
		assertFalse(Ambush.inView(1, false, false), "behind a wall");
		assertFalse(Ambush.inView(1, true, true), "in a chest");
	}

	@Test
	void theCameraIsBeyondThePlayer() {
		var eyes = new Pos(10, 65, 10);
		var mob = new Pos(10, 65, 2);
		double yaw = Ambush.yaw(eyes, mob, 0);
		assertEquals(180, Math.abs(yaw), 1e-9, "looks north, to the mob");
		Pos camera = Ambush.camera(eyes, yaw, 3.5);
		assertEquals(10, camera.x(), 1e-6);
		assertTrue(camera.z() > 13 && camera.y() > 65.5, "was " + camera);
	}

	@Test
	void bothAreInThePictureOrThePlaceIsNoGood() {
		var eyes = new Pos(0, 65, 0);
		var mob = new Pos(0, 65, 8);
		assertTrue(Ambush.framed(Ambush.camera(eyes, Ambush.yaw(eyes, mob, 25), 3.5), eyes, mob));
		assertTrue(Ambush.framed(Ambush.camera(eyes, Ambush.yaw(eyes, mob, -45), 3.5), eyes, mob));
		assertFalse(Ambush.framed(Ambush.camera(eyes, Ambush.yaw(eyes, mob, 90), 3.5), eyes, mob));
	}

	/** The picture is not as high as it is wide. */
	@Test
	void aMobFarAboveOrBelowIsNotInThePicture() {
		var eyes = new Pos(0, 65, 0);
		for (double y : new double[] {70, 58}) {
			var mob = new Pos(0, y, 5);
			assertFalse(Ambush.framed(Ambush.camera(eyes, Ambush.yaw(eyes, mob, 25), 3.5), eyes, mob), "at " + y);
		}
		assertTrue(Ambush.framed(Ambush.camera(eyes, 25, 3.5), eyes, new Pos(0, 66.5, 8)));
	}

	@Test
	void aMobIsSpottedOnceAndAnewAfterAWhile() {
		Ambush ambush = new Ambush();
		UUID mob = UUID.randomUUID();
		assertFalse(ambush.spots(mob, 0.5, 10, 0), "at the edge of its view");
		assertFalse(ambush.spots(mob, 1, 20, 0), "far away");
		assertTrue(ambush.spots(mob, 0.9, 10, 1));
		assertFalse(ambush.spots(mob, 0.9, 10, 2));
		assertFalse(ambush.spots(mob, 0.9, 10, 9), "it has looked at it since");
		assertTrue(ambush.spots(mob, 0.9, 10, 18));
	}

	@Test
	void aMobThatStandsAboutDoesNotCome() {
		Ambush ambush = new Ambush();
		UUID mob = UUID.randomUUID();
		assertFalse(ambush.comes(mob, 0));
		ambush.walks(mob, 2, 12, 1);
		assertTrue(ambush.comes(mob, 1.5));
		ambush.walks(mob, 0, 12, 2);
		assertFalse(ambush.comes(mob, 2), "it has stopped");
		ambush.walks(mob, 0, 3, 3);
		assertTrue(ambush.comes(mob, 3), "it is there already");
	}

	@Test
	void whoOnlyTakesAStepDoesNotKeepComing() {
		var ambush = new Ambush();
		var mob = new java.util.UUID(0, 7);
		ambush.start(0);
		ambush.walks(mob, 2, 10, 5);
		assertTrue(ambush.comes(mob, 5.1));
		assertFalse(ambush.keepsComing(mob, 5.1));
		for (double t = 5.1; t < 6; t += 0.05) {
			ambush.walks(mob, 2, 10, t);
		}
		assertTrue(ambush.keepsComing(mob, 6));
		assertTrue(ambush.justCame(mob, 7) && !ambush.comes(mob, 7) && !ambush.justCame(mob, 8));
		// After a pause it begins anew.
		ambush.walks(mob, 2, 10, 8);
		assertFalse(ambush.keepsComing(mob, 8));
	}
}
