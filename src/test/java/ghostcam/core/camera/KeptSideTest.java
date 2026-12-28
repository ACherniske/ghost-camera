package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KeptSideTest {
	private final KeptSide side = new KeptSide();

	private void ticks(int n, double left, double right) {
		for (int i = 0; i < n; i++) {
			side.room(left, right);
			side.tick();
		}
	}

	@Test
	void staysWhereItFitsWhateverTheOtherSideOffers() {
		ticks(30, 5, 500);
		assertFalse(side.right());
		side.cut();
		ticks(30, 1, 500);
		assertFalse(side.right());
		assertEquals(1, side.shown());
	}

	@Test
	void changesOnlyWhileItIsNotSeen() {
		ticks(20, 50, 50);
		boolean before = side.right();
		for (int i = 0; i < 40; i++) {
			side.room(-20, 50);
			side.tick();
			if (side.right() != before) {
				assertEquals(0, side.shown(), 0.2);
				before = side.right();
			}
		}
		assertTrue(side.right());
		assertEquals(1, side.shown());
	}

	@Test
	void doesNotComeBackWhenThereIsRoomAgain() {
		ticks(20, 50, 50);
		ticks(40, -20, 50);
		ticks(40, 50, 50);
		assertTrue(side.right());
	}

	/** Panels open at the right, so there it would have to change in the middle of a shot. */
	@Test
	void everyNewPictureBeginsAtTheLeftIfItCan() {
		ticks(20, 50, 50);
		ticks(40, -20, 50);
		side.cut();
		side.room(5, 50);
		assertTrue(side.right(), "barely any room is none");
		side.cut();
		side.room(50, 50);
		assertFalse(side.right());
		assertEquals(1, side.shown());
	}

	@Test
	void aCutChangesAtOnceIfItMust() {
		ticks(20, 50, 50);
		side.cut();
		side.room(-20, 50);
		assertTrue(side.right());
		assertEquals(1, side.shown());
	}

	@Test
	void staysIfNeitherSideHasRoom() {
		ticks(60, -20, -10);
		assertFalse(side.right());
		assertEquals(1, side.shown());
		ticks(60, -20, 4);
		assertFalse(side.right(), "barely any room is none, or it would go to and fro");
	}
}
