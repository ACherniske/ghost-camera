package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.director.Spotlight.Signs;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SpotlightTest {
	private static final double TICK = 0.05;
	private static final UUID ALICE = new UUID(0, 1);
	private static final UUID BOB = new UUID(0, 2);
	private static final Signs WALKS = new Signs(false, false, false, true);
	private static final Signs STANDS = new Signs(false, false, false, false);
	private static final Signs HUNTED = new Signs(true, false, false, true);
	private static final Signs HUNTED_AND_WEAK = new Signs(true, false, true, true);
	private static final Signs HURT = new Signs(false, true, false, true);

	private final Spotlight light = new Spotlight();
	private UUID on = ALICE;
	private double now;

	/** The seconds at which it moved to somebody else. */
	private List<Double> watch(double seconds, Signs alice, Signs bob) {
		var moves = new ArrayList<Double>();
		for (double end = now + seconds; now < end; now += TICK) {
			UUID next = light.step(on, Map.of(ALICE, alice, BOB, bob), now);
			if (!next.equals(on)) {
				moves.add(now);
				on = next;
			}
		}
		return moves;
	}

	@Test
	void whoIsInDangerIsShown() {
		light.chosen(now, false);
		watch(20, WALKS, WALKS);
		assertEquals(ALICE, on, "nothing happens");
		var moves = watch(3, WALKS, HUNTED);
		assertEquals(BOB, on);
		assertTrue(moves.getFirst() < 21, "soon, was " + moves);
	}

	@Test
	void nobodyIsLeftAtOnce() {
		light.chosen(now, false);
		var moves = watch(20, WALKS, HUNTED);
		assertEquals(5, moves.getFirst(), 0.1);
	}

	@Test
	void whoIsInDangerIsNotLeftForAnother() {
		light.chosen(now, false);
		assertTrue(watch(60, HUNTED, HUNTED).isEmpty());
		assertTrue(watch(60, HUNTED, HURT).isEmpty());
		assertEquals(1, watch(20, HUNTED, HUNTED_AND_WEAK).size(), "but for one who is nearly dead");
	}

	@Test
	void itDoesNotGoToAndFro() {
		light.chosen(now, false);
		int moves = 0;
		for (int i = 0; i < 60; i++) {
			moves += watch(1, i % 2 == 0 ? HUNTED : WALKS, i % 2 == 0 ? WALKS : HUNTED).size();
		}
		assertTrue(moves <= 2, "moves in a minute: " + moves);
	}

	@Test
	void whoWasChosenByHandStaysLonger() {
		light.chosen(now, true);
		var moves = watch(40, WALKS, HUNTED);
		assertEquals(20, moves.getFirst(), 0.1);
	}

	@Test
	void whoStandsAboutIsLeftForWhoMoves() {
		light.chosen(now, false);
		var moves = watch(60, STANDS, WALKS);
		assertEquals(1, moves.size());
		assertTrue(moves.getFirst() >= 15, "not at once, was " + moves);
		assertTrue(watch(60, STANDS, STANDS).isEmpty(), "both stand");
	}

	@Test
	void aFindIsWorthALook() {
		light.chosen(now, false);
		watch(10, WALKS, WALKS);
		light.found(BOB, now);
		watch(1, WALKS, WALKS);
		assertEquals(BOB, on);
		watch(20, WALKS, WALKS);
		assertEquals(BOB, on, "and no way back without a reason");
	}

	@Test
	void whoPicksThingsUpAllTheTimeHasFoundNothing() {
		light.chosen(now, false);
		light.found(BOB, now);
		for (int i = 0; i < 30; i++) {
			watch(1, WALKS, WALKS);
			light.found(BOB, now);
		}
		assertEquals(ALICE, on);
	}

	@Test
	void whoIsGoneIsLeftForTheOneWithMostGoingOn() {
		light.chosen(now, false);
		UUID eve = new UUID(0, 3);
		assertEquals(BOB, light.best(Map.of(BOB, HUNTED, eve, WALKS), now).orElseThrow());
		assertTrue(light.best(Map.of(), now).isEmpty());
	}
}
