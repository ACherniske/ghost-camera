package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.director.Shot.Kind;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class ShotPickerTest {
	private static final double TICK = 0.05;
	private static final Situation RUNNING = new Situation(5, false, false, List.of(1, 4), false);
	private static final Situation STANDING = new Situation(0, false, false, List.of(), false);
	private static final Situation HUNTED = new Situation(5, true, true, List.of(), false);

	private record Cut(double at, Shot shot) {
	}

	/** Where there is no door and no room beside the way: with that always there, every chase would end after five seconds. */
	private static List<Cut> film(long seed, double from, double to, Situation situation, ShotPicker picker) {
		return film(from, to, situation, picker, s -> s.kind() != Kind.DOORWAY && s.kind() != Kind.FLY_BY && s.kind() != Kind.LOW);
	}

	private static List<Cut> film(double from, double to, Situation situation, ShotPicker picker, Predicate<Shot> good) {
		var cuts = new ArrayList<Cut>();
		Shot before = null;
		for (double t = from; t < to; t += TICK) {
			Shot shot = picker.step(situation, t, good);
			// A chase that goes on in another way is no cut.
			if (cuts.isEmpty() || shot != before && !shot.continues(before)) {
				cuts.add(new Cut(t, shot));
			}
			before = shot;
		}
		return cuts;
	}

	private static List<Cut> film(long seed, double to, Situation situation) {
		return film(seed, 0, to, situation, new ShotPicker(new Random(seed)));
	}

	private static Set<Kind> kinds(List<Cut> cuts) {
		var kinds = EnumSet.noneOf(Kind.class);
		cuts.forEach(c -> kinds.add(c.shot().kind()));
		return kinds;
	}

	private static void assertLengths(List<Cut> cuts, double min, double max) {
		for (int i = 1; i < cuts.size(); i++) {
			// These have lengths of their own.
			if (Set.of(Kind.FIRST_PERSON, Kind.LOW, Kind.PASS_OVER, Kind.FACE).contains(cuts.get(i - 1).shot().kind())) {
				continue;
			}
			double length = cuts.get(i).at() - cuts.get(i - 1).at();
			assertTrue(length >= min - 0.001 && length <= max + 2 * TICK, "shot of " + length);
		}
	}

	@Test
	void theFirstCameraIsPreferred() {
		var shots = film(3, 6000, new Situation(5, false, false, List.of(104, 101, 2), false)).stream().map(Cut::shot).filter(s -> s.kind() == Kind.CAMERA).toList();
		long first = shots.stream().filter(s -> s.camera() == 104).count();
		long second = shots.stream().filter(s -> s.camera() == 101).count();
		long third = shots.stream().filter(s -> s.camera() == 2).count();
		assertTrue(first > second * 1.2 && second > third * 1.1 && third > 10, first + ", " + second + ", " + third);
	}

	@Test
	void calmShotsAreLongAndDangerShotsShort() {
		assertLengths(film(1, 600, RUNNING), 8, 12);
		assertLengths(film(1, 600, HUNTED), 4, 7);
	}

	@Test
	void everyKindThatFitsIsUsed() {
		assertEquals(EnumSet.of(Kind.CHASE, Kind.SIDE, Kind.CAMERA, Kind.FIRST_PERSON, Kind.TOP, Kind.PASS_OVER), kinds(film(2, 1800, RUNNING)));
		assertEquals(EnumSet.of(Kind.CHASE, Kind.ORBIT, Kind.FIRST_PERSON, Kind.HERO, Kind.TOP, Kind.CRANE, Kind.REVEAL, Kind.FACE), kinds(film(2, 1800, STANDING)));
		assertEquals(EnumSet.of(Kind.CHASE, Kind.SIDE, Kind.FIRST_PERSON, Kind.HUNTER, Kind.PURSUIT, Kind.TOP), kinds(film(2, 1800, HUNTED)));
	}

	@Test
	void neverTheSameTwiceInARow() {
		for (var situation : List.of(RUNNING, STANDING, HUNTED)) {
			var cuts = film(3, 900, situation);
			for (int i = 1; i < cuts.size(); i++) {
				Shot a = cuts.get(i - 1).shot();
				Shot b = cuts.get(i).shot();
				assertFalse(a.kind() == b.kind() && a.camera() == b.camera(), a + " then " + b);
			}
		}
	}

	@Test
	void onlyCamerasThatSeeTheTarget() {
		var used = film(4, 900, RUNNING).stream().map(Cut::shot).filter(s -> s.kind() == Kind.CAMERA).map(Shot::camera).distinct().sorted().toList();
		assertEquals(List.of(1, 4), used);
	}

	@Test
	void dangerCutsInSoonButNotAtOnce() {
		var picker = new ShotPicker(new Random(5));
		Shot calm = picker.step(RUNNING, 10);
		assertSame(calm, picker.step(HUNTED, 12.9));
		assertNotSame(calm, picker.step(HUNTED, 13));
	}

	@Test
	void theEndOfDangerDoesNotCut() {
		var picker = new ShotPicker(new Random(5));
		Shot shot = picker.step(HUNTED, 10);
		assertSame(shot, picker.step(RUNNING, 12.4));
	}

	@Test
	void firstPersonIsMoreCommonInDanger() {
		var calm = film(6, 3000, RUNNING);
		var danger = film(6, 3000, HUNTED);
		double calmPart = calm.stream().filter(c -> c.shot().kind() == Kind.FIRST_PERSON).count() / (double) calm.size();
		double dangerPart = danger.stream().filter(c -> c.shot().kind() == Kind.FIRST_PERSON).count() / (double) danger.size();
		assertTrue(calmPart < 0.2, "calm: " + calmPart);
		assertTrue(dangerPart > calmPart * 1.3, "danger: " + dangerPart + ", calm: " + calmPart);
	}

	@Test
	void firstPersonDoesNotComeBackSoon() {
		var cuts = film(6, 3000, HUNTED);
		double end = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < cuts.size() - 1; i++) {
			if (cuts.get(i).shot().kind() == Kind.FIRST_PERSON) {
				assertTrue(cuts.get(i).at() - end >= ShotPicker.EYES_PAUSE - 0.001, "pause of " + (cuts.get(i).at() - end));
				end = cuts.get(i + 1).at();
			}
		}
	}

	@Test
	void aPursuitIsSeenFromTheFrontAndOften() {
		var cuts = film(6, 3000, HUNTED);
		var pursuits = cuts.stream().map(Cut::shot).filter(s -> s.kind() == Kind.PURSUIT).toList();
		assertTrue(pursuits.size() > cuts.size() * 0.3, pursuits.size() + " of " + cuts.size());
		pursuits.forEach(s -> assertTrue(Math.abs(s.yawOffset()) >= 155 && Math.abs(s.yawOffset()) <= 170, "was " + s));
	}

	@Test
	void aPursuitShowsTheMobAlready() {
		var picker = new ShotPicker(new Random(5));
		double t = 0;
		while (picker.step(HUNTED, t).kind() != Kind.PURSUIT) {
			t += TICK;
		}
		assertEquals(Kind.PURSUIT, picker.step(new Situation(5, true, true, List.of(), false, new Surprise(20.0)), t + 1.5).kind());
	}

	@Test
	void whoStandsIsNotPursued() {
		assertFalse(kinds(film(2, 900, new Situation(0, true, true, List.of(), false))).contains(Kind.PURSUIT));
		assertFalse(kinds(film(2, 900, new Situation(5, true, false, List.of(), false))).contains(Kind.PURSUIT), "hurt, but by nobody in sight");
	}

	private static void assertPause(List<Cut> cuts, Kind kind, double pause) {
		double end = Double.NEGATIVE_INFINITY;
		int count = 0;
		for (int i = 0; i < cuts.size() - 1; i++) {
			if (cuts.get(i).shot().kind() == kind) {
				count++;
				assertTrue(cuts.get(i).at() - end >= pause - 0.001, kind + " after " + (cuts.get(i).at() - end));
				end = cuts.get(i + 1).at();
			}
		}
		assertTrue(count > 5, kind + " were " + count);
	}

	@Test
	void showyShotsAreFarApart() {
		assertPause(film(7, 3000, STANDING), Kind.TOP, 25);
		assertPause(film(7, 3000, HUNTED), Kind.TOP, 25);
		assertPause(film(7, 3000, STANDING), Kind.REVEAL, 25);
		assertPause(film(7, 3000, STANDING), Kind.CRANE, 30);
	}

	@Test
	void topLooksStraightDown() {
		film(7, 3000, STANDING).stream().map(Cut::shot).filter(s -> s.kind() == Kind.TOP).forEach(s -> {
			assertTrue(Math.toDegrees(Math.atan2(s.height(), s.distance())) > 86, "was " + s);
			assertTrue(s.height() >= 7 && s.height() <= 10 && Math.abs(s.turn()) <= 5, "was " + s);
		});
	}

	@Test
	void craneRisesOrOpensANewPlace() {
		for (var c : film(7, 3000, STANDING)) {
			Shot s = c.shot();
			if (s.kind() == Kind.CRANE) {
				assertTrue(s.height() < 0.5 && s.end().height() >= 4 && s.end().distance() > s.distance(), "rises, was " + s);
				assertTrue(s.seconds() >= 6 && s.seconds() <= 12, "was " + s);
			}
		}
		var arrived = new Situation(5, false, false, List.of(), false, null, false, true);
		var opening = film(7, 900, arrived).stream().map(Cut::shot).filter(s -> s.kind() == Kind.CRANE).toList();
		assertTrue(opening.stream().anyMatch(s -> s.height() > 4 && s.end().height() < 1.5), "comes down, were " + opening);
	}

	private static Situation enters(boolean surprise) {
		return new Situation(3, true, true, List.of(), false, surprise ? new Surprise(20.0) : null, false, false, new Entrance(1.87));
	}

	@Test
	void aBigMobGetsItsEntrance() {
		var picker = new ShotPicker(new Random(5));
		Shot calm = picker.step(STANDING, 10);
		assertSame(calm, picker.step(enters(false), 12.95));
		Shot shot = picker.step(enters(false), 13);
		assertEquals(Kind.MONSTER, shot.kind());
		assertTrue(shot.height() < -1 && shot.height() > -1.87, "from just above the ground, was " + shot);
		assertTrue(Math.abs(shot.yawOffset()) >= 140 && Math.abs(shot.yawOffset()) <= 170, "from before it, was " + shot);
		assertTrue(shot.end().distance() < shot.distance() && shot.end().distance() > 2.5, "goes in, was " + shot);
		assertTrue(shot.seconds() >= 2.5 && shot.seconds() <= 4, "was " + shot);
		assertSame(shot, picker.step(enters(false), 15), "not twice");
	}

	@Test
	void anEntranceIsNoQuickCut() {
		for (int seed = 0; seed < 50; seed++) {
			var picker = new ShotPicker(new Random(seed * 1_000_003L));
			Shot first = picker.step(RUNNING, 0);
			for (double t = TICK; t < 2.9; t += TICK) {
				assertSame(first, picker.step(enters(false), t), "still the first at " + t);
			}
			assertEquals(Kind.MONSTER, picker.step(enters(false), 3.1).kind());
		}
	}

	@Test
	void anEntranceThatSoonEndsIsLeftOut() {
		var picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 0);
		for (double t = TICK; t < 20; t += TICK) {
			assertNotEquals(Kind.MONSTER, picker.step(enters(false), t, s -> true, s -> s.kind() != Kind.MONSTER).kind());
		}
	}

	@Test
	void nobodySeesThroughTheEyesOfAMobThatHasNotBeenShown() {
		for (int seed = 0; seed < 60; seed++) {
			for (boolean sequences : new boolean[] {true, false}) {
				var picker = new ShotPicker(new Random(seed * 1_000_003L), sequences);
				picker.step(RUNNING, 0);
				for (double t = TICK; t < 30; t += TICK) {
					assertNotEquals(Kind.HUNTER, picker.step(enters(false), t, s -> s.kind() != Kind.MONSTER).kind(), "at " + t);
				}
			}
		}
	}

	@Test
	void anEntranceInHighGrassIsSeenFromAboveIt() {
		var picker = new ShotPicker(new Random(5));
		picker.step(STANDING, 10);
		Shot shot = picker.step(enters(false), 13, s -> s.height() > -1);
		assertEquals(Kind.MONSTER, shot.kind());
		assertTrue(shot.height() < -0.6 && shot.end().height() == shot.height(), "still from below its eyes, was " + shot);
	}

	@Test
	void aCalmSequenceEndsWithAFace() {
		for (int seed = 0; seed < 60; seed++) {
			var picker = new ShotPicker(new Random(seed * 1_000_003L));
			Shot last = film(seed, 0, 24, new Situation(0, false, false, List.of(), false, null, false, true), picker).get(2).shot();
			assertTrue(last.kind() == Kind.CHASE || Math.abs(last.yawOffset()) >= 110, "was " + last);
			assertTrue(last.kind() != Kind.CHASE, "somebody who stands is not chased, was " + last);
		}
	}

	@Test
	void anEntranceThatWouldLookBadIsLeftOut() {
		var picker = new ShotPicker(new Random(5));
		Shot calm = picker.step(STANDING, 10);
		assertSame(calm, picker.step(enters(false), 11.5, s -> s.kind() != Kind.MONSTER));
		for (double t = 12; t < 60; t += TICK) {
			assertNotEquals(Kind.MONSTER, picker.step(enters(false), t, s -> s.kind() != Kind.MONSTER).kind());
		}
	}

	@Test
	void aSurpriseGoesBeforeAnEntrance() {
		var picker = new ShotPicker(new Random(5));
		picker.step(STANDING, 10);
		assertEquals(Kind.SURPRISE, picker.step(enters(true), 11).kind());
		assertEquals(Kind.SURPRISE, picker.step(enters(false), 13).kind(), "is shown to its end");
	}

	@Test
	void aSmallMobHasNoEntrance() {
		assertFalse(kinds(film(2, 900, HUNTED)).contains(Kind.MONSTER));
	}

	/** What is cut to once this begins, without the shot that is on. */
	private static List<Shot> then(double from, double to, Situation situation, ShotPicker picker) {
		Shot before = picker.step(situation.danger() ? RUNNING : HUNTED, from - TICK);
		return film(0, from, to, situation, picker).stream().map(Cut::shot).filter(s -> s != before).toList();
	}

	/** Bigger is nearer. */
	private static double size(Shot s) {
		return 1 / Framing.distance(s);
	}

	@Test
	void dangerBuildsUp() {
		int built = 0;
		for (int seed = 0; seed < 40; seed++) {
			var picker = new ShotPicker(new Random(seed * 1_000_003L));
			// After a chase there would be no other.
			picker.step(RUNNING, 5, x -> x.kind() == Kind.SIDE || x.kind() == Kind.CAMERA);
			var cuts = then(6, 20, HUNTED, picker);
			Shot wide = cuts.get(0);
			Shot middle = cuts.get(1);
			Shot close = cuts.get(2);
			assertTrue(wide.kind() == Kind.TOP || wide.kind() == Kind.CHASE, "wide first, was " + wide);
			assertTrue(Framing.distance(wide) >= 7, "wide first, was " + wide);
			assertTrue(close.kind() == Kind.PURSUIT || close.kind() == Kind.FIRST_PERSON, "close last, was " + cuts);
			assertTrue(close.kind() == Kind.FIRST_PERSON || size(close) > size(wide) * 2, "was " + close);
			assertTrue(wide.seconds() > middle.seconds() && middle.seconds() > close.seconds() && close.seconds() >= 2.4, "faster and faster");
			assertTrue(middle.kind() == Kind.HUNTER || size(middle) > size(wide), "nearer, was " + middle);
			built += close.kind() == Kind.PURSUIT ? 1 : 0;
		}
		assertTrue(built > 8, "were " + built);
	}

	@Test
	void aSequenceStaysOnOneSide() {
		for (int seed = 0; seed < 60; seed++) {
			var picker = new ShotPicker(new Random(seed * 1_000_003L));
			var cuts = film(seed, 0, 20, new Situation(5, false, false, List.of(), false, null, false, true), picker);
			double side = 0;
			for (Cut c : cuts.subList(0, 3)) {
				double now = Math.signum(c.shot().yawOffset());
				assertTrue(now == 0 || side == 0 || now == side, "seed " + seed + " crosses the line: " + cuts);
				side = now == 0 ? side : now;
			}
		}
	}

	@Test
	void aNewPlaceIsToldFromWideToClose() {
		for (int seed = 0; seed < 40; seed++) {
			var picker = new ShotPicker(new Random(seed * 1_000_003L));
			var cuts = film(seed, 0, 26, new Situation(2, false, false, List.of(), false, null, false, true), picker);
			assertTrue(cuts.get(0).shot().kind() == Kind.HIGH || cuts.get(0).shot().kind() == Kind.CRANE, "was " + cuts.get(0));
			assertTrue(size(cuts.get(1).shot()) > size(cuts.get(0).shot()), "nearer, was " + cuts.get(1));
			assertTrue(size(cuts.get(2).shot()) > size(cuts.get(1).shot()), "nearer still, was " + cuts.get(2) + " after " + cuts.get(1));
		}
	}

	@Test
	void aStepThatWouldLookBadIsSkipped() {
		var picker = new ShotPicker(new Random(3));
		film(3, 0, 6, RUNNING, picker);
		Shot next = null;
		for (double t = 6; t < 9; t += TICK) {
			next = picker.step(HUNTED, t, s -> s.kind() != Kind.TOP && s.kind() != Kind.CHASE);
		}
		assertTrue(next.kind() == Kind.SIDE || next.kind() == Kind.HUNTER || next.kind() == Kind.PURSUIT, "the next step, was " + next);
	}

	@Test
	void aCalmSequenceEndsWithDanger() {
		for (int seed = 0; seed < 40; seed++) {
			var picker = new ShotPicker(new Random(seed * 1_000_003L));
			film(seed, 0, 3, new Situation(2, false, false, List.of(), false, null, false, true), picker);
			Shot next = then(3, 9, HUNTED, picker).getFirst();
			assertTrue(next.kind() == Kind.TOP || next.kind() == Kind.CHASE && next.distance() >= 8, "danger is told from its start, was " + next);
		}
	}

	@Test
	void dangerThatBeganWithASurpriseIsToldToo() {
		for (int seed = 0; seed < 20; seed++) {
			for (var first : List.of(new Situation(5, true, true, List.of(), false, new Surprise(20.0)), new Situation(5, true, true, List.of(), false, null, false, false, new Entrance(2)))) {
				var picker = new ShotPicker(new Random(seed * 1_000_003L));
				picker.step(new Situation(2, false, false, List.of(), false, null, false, true), 2);
				Shot opening = picker.step(first, 6);
				assertTrue(opening.kind() == Kind.SURPRISE || opening.kind() == Kind.MONSTER, "was " + opening);
				Shot next = film(seed, 6.05, 11, HUNTED, picker).get(1).shot();
				assertTrue(next.kind() == Kind.TOP || next.kind() == Kind.CHASE && next.distance() >= 8, "then where it is, was " + next);
			}
		}
	}

	@Test
	void aSavedCameraMayOpenASequence() {
		for (var now : List.of(new Situation(0, false, false, List.of(7), false), new Situation(5, false, false, List.of(7), false, null, false, true), new Situation(5, true, true, List.of(7), false))) {
			int opened = 0;
			for (int seed = 0; seed < 300; seed++) {
				opened += new ShotPicker(new Random(seed * 1_000_003L)).step(now, 0).kind() == Kind.CAMERA ? 1 : 0;
			}
			assertTrue(opened > 20 && opened < 225, "opened " + opened + " of 300");
		}
	}

	@Test
	void withoutSequencesEveryShotIsLoose() {
		int close = 0;
		for (int seed = 0; seed < 60; seed++) {
			Kind kind = new ShotPicker(new Random(seed * 1_000_003L), false).step(HUNTED, 0).kind();
			close += kind == Kind.PURSUIT || kind == Kind.FIRST_PERSON ? 1 : 0;
		}
		assertTrue(close > 20, "were " + close);
	}

	@Test
	void looseShotsComeBetweenSequences() {
		var cuts = film(9, 3000, HUNTED);
		var after = cuts.stream().map(Cut::shot).map(Shot::seconds).distinct().count();
		assertTrue(after > 100, "not every shot has a planned length, were " + after);
	}

	@Test
	void hunterShotsAreFarApart() {
		var cuts = film(7, 900, HUNTED);
		double end = Double.NEGATIVE_INFINITY;
		int hunters = 0;
		for (int i = 0; i < cuts.size() - 1; i++) {
			if (cuts.get(i).shot().kind() == Kind.HUNTER) {
				hunters++;
				assertTrue(cuts.get(i).at() - end >= 25 - 0.001, "pause of " + (cuts.get(i).at() - end));
				end = cuts.get(i + 1).at();
			}
		}
		assertTrue(hunters > 5, "were " + hunters);
	}

	private static Situation surprised(Double angle) {
		return new Situation(0, true, true, List.of(), false, new Surprise(angle));
	}

	@Test
	void surpriseCutsInFasterThanOtherDanger() {
		var picker = new ShotPicker(new Random(5));
		Shot calm = picker.step(STANDING, 10);
		assertSame(calm, picker.step(surprised(-155.0), 10.95));
		Shot shot = picker.step(surprised(-155.0), 11);
		assertEquals(Kind.SURPRISE, shot.kind());
		assertEquals(-155, shot.yawOffset());
		assertEquals(0, shot.turn());
		assertTrue(shot.seconds() >= 2.5 && shot.seconds() <= 4, "was " + shot.seconds());
		assertSame(shot, picker.step(surprised(-120.0), 13.4), "a later place does not move it");
	}

	@Test
	void withoutAPlaceTheMobShowsIt() {
		var picker = new ShotPicker(new Random(5));
		picker.step(STANDING, 10);
		assertEquals(Kind.HUNTER, picker.step(surprised(null), 11).kind());
	}

	@Test
	void surprisesAreFarApart() {
		var picker = new ShotPicker(new Random(5));
		picker.step(STANDING, 10);
		assertEquals(Kind.SURPRISE, picker.step(surprised(20.0), 11).kind());
		for (double t = 11.05; t < 30.9; t += TICK) {
			Shot shot = picker.step(surprised(20.0), t);
			assertTrue(shot.kind() != Kind.SURPRISE || t <= 15.1, "again at " + t);
		}
		assertTrue(film(5, 31, 34, surprised(20.0), picker).stream().anyMatch(c -> c.shot().kind() == Kind.SURPRISE), "again after 20 seconds");
	}

	@Test
	void spoiledShotIsLeftAfterAMoment() {
		var picker = new ShotPicker(new Random(8));
		var spoiled = new Situation(5, false, false, List.of(), true);
		Shot shot = picker.step(RUNNING, 0);
		assertSame(shot, picker.step(spoiled, 0.5));
		assertSame(shot, picker.step(RUNNING, 0.6), "clear again");
		assertSame(shot, picker.step(spoiled, 2.15), "not at once after the last cut");
		Shot next = picker.step(spoiled, 2.25);
		assertNotSame(shot, next);
		assertNotEquals(shot.kind(), next.kind());
	}

	@Test
	void newPlaceIsShownFromAbove() {
		var arrived = new Situation(5, false, false, List.of(), false, null, false, true);
		var high = film(4, 900, arrived).stream().map(Cut::shot).filter(s -> s.kind() == Kind.HIGH).toList();
		assertTrue(high.size() > 15, "was " + high.size());
		high.forEach(s -> assertTrue(s.height() >= 8 && s.distance() >= 11, "was " + s));
		assertFalse(kinds(film(4, 600, RUNNING)).contains(Kind.HIGH));
		assertFalse(kinds(film(4, 600, new Situation(5, true, true, List.of(), false, null, false, true))).contains(Kind.HIGH), "not while hunted");
	}

	@Test
	void heroIsSeenFromBelowInQuietMoments() {
		var heroes = film(4, 600, STANDING).stream().map(Cut::shot).filter(s -> s.kind() == Kind.HERO).toList();
		assertTrue(heroes.size() > 5, "was " + heroes.size());
		heroes.forEach(s -> assertTrue(s.height() < 0 && Math.abs(s.yawOffset()) > 130, "from low before her, was " + s));
		assertFalse(kinds(film(4, 600, new Situation(0, true, true, List.of(), false))).contains(Kind.HERO), "somebody in danger is no hero");
	}

	/** Whoever falls, as in a cart down a steep track, is gone at once from any camera that does not come after them. */
	@Test
	void whoFallsIsOnlyFollowed() {
		for (long seed = 0; seed < 20; seed++) {
			Situation falls = new Situation(6, false, false, List.of(1), false).falling(true).with(Event.FOUND).at(new Point(Point.Reason.HAZARD, 20.0));
			var kinds = kinds(film(0, 40, falls, new ShotPicker(new Random(seed)), s -> true));
			assertTrue(Set.of(Kind.CHASE, Kind.FIRST_PERSON, Kind.STAIRS).containsAll(kinds), "was " + kinds);
		}
	}

	private static Set<Kind> inDanger(Situation danger, Predicate<Shot> showsMob) {
		var shown = EnumSet.noneOf(Kind.class);
		for (long seed = 0; seed < 20; seed++) {
			var picker = new ShotPicker(new Random(seed));
			picker.step(RUNNING, 0, s -> s.kind() == Kind.CHASE);
			for (double at = 3; at < 90; at += TICK) {
				shown.add(picker.step(danger, at, s -> true, s -> true, showsMob).kind());
			}
		}
		return shown;
	}

	/** A cut because of a mob that nobody sees looks like chance. */
	@Test
	void dangerThatIsNotInThePictureIsNoReasonToCut() {
		var hunted = new Situation(5.6, true, true, List.of(1), false);
		assertEquals(EnumSet.of(Kind.CHASE, Kind.HUNTER), inDanger(hunted, s -> false));
		assertEquals(EnumSet.of(Kind.CHASE), inDanger(new Situation(5.6, true, false, List.of(1), false), s -> false), "the mob is out of sight for a moment");
	}

	@Test
	void whatShowsTheMobIsShownInDanger() {
		var shown = inDanger(new Situation(5.6, true, true, List.of(), false), s -> s.kind() == Kind.SIDE || s.kind() == Kind.PURSUIT);
		assertEquals(EnumSet.of(Kind.CHASE, Kind.HUNTER, Kind.SIDE, Kind.PURSUIT), shown);
	}

	/** With the mob behind her neither her eyes nor a shot from the front may fit: then the camera comes nearer behind her. */
	@Test
	void dangerEndsNearHerWithoutTheMobToo() {
		for (int seed = 0; seed < 20; seed++) {
			var picker = new ShotPicker(new Random(seed));
			Shot calm = picker.step(RUNNING, 5, s -> s.kind() == Kind.SIDE);
			var shots = new ArrayList<Shot>();
			for (double at = 6; shots.size() < 3; at += TICK) {
				Shot next = picker.step(HUNTED, at, s -> true, s -> true, s -> s.kind() == Kind.SIDE);
				if (next != calm && (shots.isEmpty() || shots.getLast() != next)) {
					shots.add(next);
				}
			}
			// Where nothing fits in the middle, it comes at once.
			assertTrue(shots.stream().skip(1).anyMatch(s -> s.kind() == Kind.CHASE && s.distance() < 4 && s.seconds() == 4), "was " + shots);
		}
	}

	/** Her face at the last heart tells enough by itself; and in quiet moments no mob is asked for. */
	@Test
	void whatNeedsNoMobIsShownWithoutOne() {
		var picker = new ShotPicker(new Random(1));
		picker.step(HUNTED, 0, s -> s.kind() == Kind.CHASE);
		assertEquals(Kind.FACE, picker.step(new Situation(0, true, true, List.of(), false).with(Event.WEAK), 4, s -> true, s -> true, s -> false).kind());
		assertTrue(inDanger(STANDING, s -> false).size() > 4);
	}

	/** In a winding place a shot from beside was over at once: the next ones would be too, so for a while the camera stays behind who runs there. */
	@Test
	void aFailedShotFromBesideMakesItWary() {
		var ruined = new Situation(5, false, false, List.of(), true, null, true, false);
		for (long seed = 0; seed < 20; seed++) {
			var picker = new ShotPicker(new Random(seed));
			assertEquals(Kind.SIDE, picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE).kind());
			Kind next = picker.step(ruined, 2).kind();
			assertTrue(next == Kind.CHASE || next == Kind.FIRST_PERSON, "was " + next);
			var after = kinds(film(2.05, 2 + ShotPicker.WARY - 0.1, RUNNING.with(Event.ROOM), picker, s -> s.camera() != ShotPicker.ROOM_CAMERA));
			assertTrue(EnumSet.of(Kind.CHASE, Kind.STAIRS, Kind.FIRST_PERSON, Kind.CAMERA).containsAll(after), "was " + after);
			var later = kinds(film(2 + ShotPicker.WARY, 120, RUNNING, picker, s -> true));
			assertTrue(later.size() > 3, "and then it tries again, was " + later);
		}
	}

	/** Who stands still is no longer in the winding part, and a shot that was long enough has not failed. */
	@Test
	void whoStandsIsSeenFromEverywhereAgain() {
		var picker = new ShotPicker(new Random(2));
		picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
		picker.step(new Situation(5, false, false, List.of(), true, null, true, false), 2);
		assertTrue(kinds(film(2.05, 2 + ShotPicker.WARY, STANDING, picker, s -> true)).stream().anyMatch(k -> k == Kind.ORBIT || k == Kind.HERO || k == Kind.CRANE || k == Kind.TOP || k == Kind.REVEAL || k == Kind.FACE));
	}

	/** What is on already is not cut because of it. */
	@Test
	void aShotGoesOnInAFall() {
		var picker = new ShotPicker(new Random(1));
		Shot side = picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
		assertSame(side, picker.step(RUNNING.falling(true), 1));
	}

	@Test
	void ruinedShotIsLeftAtOnce() {
		var picker = new ShotPicker(new Random(8));
		var ruined = new Situation(5, false, false, List.of(), true, null, true, false);
		Shot shot = picker.step(RUNNING, 0);
		assertSame(shot, picker.step(RUNNING, 0.1));
		assertNotSame(shot, picker.step(ruined, 0.15));
	}

	@Test
	void eyesNeverFollowEyes() {
		var cuts = film(9, 3000, HUNTED);
		for (int i = 1; i < cuts.size(); i++) {
			assertFalse(eyes(cuts.get(i - 1).shot()) && eyes(cuts.get(i).shot()), "whose eyes, after " + cuts.get(i - 1));
		}
	}

	private static boolean eyes(Shot shot) {
		return shot.kind() == Kind.FIRST_PERSON || shot.kind() == Kind.HUNTER;
	}

	@Test
	void aFilmDoesNotBeginWithTheMobsEyes() {
		for (int seed = 0; seed < 300; seed++) {
			assertNotEquals(Kind.HUNTER, new ShotPicker(new Random(seed * 1_000_003L), false).step(HUNTED, 0).kind());
		}
	}

	@Test
	void aShotThatLastsIsPreferred() {
		var picker = new ShotPicker(new Random(4));
		for (double t = 0; t < 600; t += TICK) {
			Shot shot = picker.step(RUNNING, t, s -> true, s -> s.kind() == Kind.CHASE || s.kind() == Kind.SIDE);
			assertTrue(shot.kind() == Kind.CHASE || shot.kind() == Kind.SIDE || shot.kind() == Kind.FIRST_PERSON, "was " + shot);
		}
	}

	@Test
	void aChaseThatIsGoodGoesOnWhereNothingLasts() {
		for (var situation : List.of(RUNNING, HUNTED)) {
			var picker = new ShotPicker(new Random(4));
			Shot before = picker.step(situation, 0, s -> s.kind() == Kind.CHASE, s -> true);
			assertEquals(Kind.CHASE, before.kind());
			int moves = 0;
			for (double t = TICK; t < 60; t += TICK) {
				Shot shot = picker.step(situation, t, s -> s.kind() == Kind.CHASE || s.kind() == Kind.FIRST_PERSON, s -> false);
				assertEquals(Kind.CHASE, shot.kind(), "no flipping, at " + t);
				assertTrue(shot == before || shot.continues(before));
				moves += shot == before ? 0 : 1;
				before = shot;
			}
			assertTrue(moves >= 4, "but it moves, did " + moves);
		}
	}

	@Test
	void whereOnlyAChaseHasRoomItIsNotLeftForTheEyes() {
		var picker = new ShotPicker(new Random(4));
		double eyes = 0;
		for (double t = 0; t < 600; t += TICK) {
			// Now and then a wall is in the way of every chase.
			boolean blocked = t % 20 > 17;
			var now = new Situation(5, false, false, List.of(), blocked, null, blocked, false);
			eyes += picker.step(now, t, s -> s.kind() == Kind.CHASE && !blocked, s -> false).kind() == Kind.FIRST_PERSON ? TICK : 0;
		}
		assertTrue(eyes > 0 && eyes < 600 * 0.25, "in the eyes for " + eyes);
	}

	@Test
	void theEyesAreASmallPartOfTheFilm() {
		for (var situation : List.of(RUNNING, STANDING, HUNTED)) {
			double eyes = 0;
			for (int seed = 0; seed < 10; seed++) {
				var picker = new ShotPicker(new Random(seed * 1_000_003L));
				for (double t = 0; t < 600; t += TICK) {
					eyes += picker.step(situation, t).kind() == Kind.FIRST_PERSON ? TICK : 0;
				}
			}
			assertTrue(eyes < 6000 * 0.2, "in the eyes for " + eyes / 60 + " %");
		}
	}

	@Test
	void longInTheEyesTheMobsAreAChange() {
		var picker = new ShotPicker(new Random(4));
		picker.step(HUNTED, 0, s -> false);
		boolean seen = false;
		for (double t = TICK; t < 12 && !seen; t += TICK) {
			seen = picker.step(HUNTED, t, s -> s.kind() == Kind.HUNTER).kind() == Kind.HUNTER;
			assertFalse(seen && t < 8, "not at " + t);
		}
		assertTrue(seen, "its view in the end");
	}

	@Test
	void aFilmDoesNotBeginWithAReveal() {
		for (int seed = 0; seed < 300; seed++) {
			assertNotEquals(Kind.REVEAL, new ShotPicker(new Random(seed * 1_000_003L)).step(STANDING, 0).kind());
		}
	}

	@Test
	void staysInTheEyesWhereNothingElseHasRoom() {
		for (var situation : List.of(RUNNING, STANDING, HUNTED)) {
			var picker = new ShotPicker(new Random(6));
			Shot first = picker.step(situation, 0, s -> s.kind() == Kind.FIRST_PERSON);
			double t = 0;
			for (; t < 60; t += TICK) {
				assertSame(first, picker.step(situation, t, s -> false), "no cut at " + t);
			}
			for (double end = t + 1.5; t < end; t += TICK) {
				picker.step(situation, t, s -> s.kind() == Kind.CHASE);
			}
			assertEquals(Kind.CHASE, picker.step(situation, t, s -> s.kind() == Kind.CHASE).kind(), "out as soon as there is room");
		}
	}

	@Test
	void narrowPassageIsFilmedFromItsMiddle() {
		var picker = new ShotPicker(new Random(5));
		for (double t = 0; t < 300; t += TICK) {
			Shot shot = picker.step(RUNNING, t, s -> s.kind() == Kind.CHASE && s.yawOffset() == 0);
			assertTrue(shot.kind() == Kind.CHASE || shot.kind() == Kind.FIRST_PERSON, "was " + shot);
			assertTrue(shot.kind() != Kind.CHASE || shot.yawOffset() == 0, "was " + shot);
		}
	}

	@Test
	void badShotsAreNotShown() {
		for (var situation : List.of(RUNNING, STANDING, HUNTED)) {
			var picker = new ShotPicker(new Random(12));
			for (double t = 0; t < 900; t += TICK) {
				Shot shot = picker.step(situation, t, s -> s.kind() != Kind.CHASE || s.distance() < 4);
				assertTrue(shot.kind() != Kind.CHASE || shot.distance() < 4, "was " + shot);
			}
		}
	}

	@Test
	void whenNothingElseIsGoodTheEyesAreAndThenACloseChase() {
		var picker = new ShotPicker(new Random(12));
		Shot first = picker.step(RUNNING, 0, s -> false);
		assertEquals(Kind.FIRST_PERSON, first.kind());
		assertTrue(first.seconds() <= 4, "not for longer than it must be, was " + first);
		// Only the very last resort has room.
		Shot next = picker.step(RUNNING, 10, s -> s.kind() == Kind.CHASE && s.yawOffset() == 0 && s.distance() == 3.5);
		assertEquals(Kind.CHASE, next.kind());
		assertEquals(0, next.yawOffset());
		assertEquals(3.5, next.distance());
		assertTrue(next.seconds() >= 8 && next.seconds() <= 12, "was " + next.seconds());
	}

	@Test
	void surpriseIsNotTriedAgain() {
		var picker = new ShotPicker(new Random(5));
		picker.step(STANDING, 10);
		assertEquals(Kind.SURPRISE, picker.step(surprised(20.0), 11, s -> false).kind());
	}

	@Test
	void newTargetIsANewShot() {
		var picker = new ShotPicker(new Random(9));
		Shot shot = picker.step(RUNNING, 0);
		picker.reset();
		assertNotSame(shot, picker.step(RUNNING, 0.1));
	}

	@Test
	void dangerStaysAWhile() {
		var danger = new Danger();
		assertFalse(danger.step(false, 0));
		assertTrue(danger.step(true, 1));
		assertTrue(danger.step(false, 4.9));
		assertFalse(danger.step(false, 5));
		danger.step(true, 6);
		danger.reset();
		assertFalse(danger.step(false, 6.1));
	}

	@Test
	void huntersAreNearLookAndCome() {
		assertTrue(Danger.hunts(16, 0.7, false, false, 0.1));
		assertFalse(Danger.hunts(16.1, 1, true, false, 5));
		assertFalse(Danger.hunts(5, 0.69, true, false, 5));
		assertFalse(Danger.hunts(5, 1, false, false, 0));
		assertTrue(Danger.hunts(40, 0.7, false, true, -1), "a ghast that is about to shoot");
		assertFalse(Danger.hunts(49, 1, false, true, 0));
		assertFalse(Danger.hunts(9, 0.69, false, true, 0), "it attacks somebody else");
		assertFalse(Danger.hunts(5, -0.1, false, true, 0), "it attacks somebody behind it");
		assertTrue(Danger.hunts(8, 0.1, false, true, 0), "an angry bee that flies in curves");
		assertTrue(Danger.hunts(5, 1, true, false, -1), "a slow attacker falls behind and is still after it");
	}

	@Test
	void everyShotFromOutsideMoves() {
		for (var situation : List.of(RUNNING, STANDING, HUNTED)) {
			for (int seed = 0; seed < 20; seed++) {
				var picker = new ShotPicker(new Random(seed * 1_000_003L));
				for (var c : film(seed, 0, 120, situation, picker)) {
					Shot s = c.shot();
					if (Set.of(Kind.CHASE, Kind.SIDE, Kind.HERO, Kind.ORBIT, Kind.PURSUIT).contains(s.kind())) {
						Shot end = s.after(s.seconds());
						double way = Math.abs(Framing.distance(end) - Framing.distance(s)) + Math.abs(end.height() - s.height()) + Math.toRadians(Math.abs(s.turn()) * s.seconds()) * s.distance();
						assertTrue(way >= 0.5, "stands still: " + s);
					}
				}
			}
		}
	}

	private static Situation climbing(double climb) {
		return new Situation(3, false, false, List.of(), false).climbing(climb);
	}

	@Test
	void stairsHaveTheirOwnShot() {
		for (double climb : new double[] {2, -2}) {
			var picker = new ShotPicker(new Random(5));
			picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
			assertEquals(Kind.SIDE, picker.step(climbing(climb), 4.9).kind(), "no quick cut");
			Shot shot = picker.step(climbing(climb), 5.1);
			assertEquals(Kind.STAIRS, shot.kind());
			assertTrue(shot.height() > 0 && (climb > 0) == (shot.height() < 1), "never from below, and from further above on the way down, was " + shot);
			assertSame(shot, picker.step(climbing(climb), 8), "for a while");
		}
		assertFalse(kinds(film(5, 600, RUNNING)).contains(Kind.STAIRS));
		assertNotEquals(Kind.STAIRS, new ShotPicker(new Random(5)).step(new Situation(5, true, true, List.of(), false).climbing(2), 5).kind(), "danger is told otherwise");
	}

	@Test
	void aStairShotEndsSoonAfterTheStairs() {
		var picker = new ShotPicker(new Random(5));
		assertEquals(Kind.STAIRS, picker.step(climbing(2), 0).kind());
		assertEquals(Kind.STAIRS, picker.step(climbing(2), 4).kind());
		assertEquals(Kind.STAIRS, picker.step(RUNNING, 4.1).kind());
		assertNotEquals(Kind.STAIRS, picker.step(RUNNING, 5.7).kind());
	}

	@Test
	void aFindIsShownFromNear() {
		var picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
		assertEquals(Kind.SIDE, picker.step(RUNNING.with(Event.FOUND), 2.5).kind(), "no quick cut");
		Shot shot = picker.step(RUNNING.with(Event.FOUND), 3.1);
		assertTrue(Math.abs(shot.yawOffset()) >= 110 && shot.distance() <= 3.5, "her face, was " + shot);
		assertTrue(shot.seconds() <= 5, "was " + shot);
		assertSame(shot, picker.step(RUNNING.with(Event.FOUND), 5), "once");
	}

	@Test
	void lowHealthIsShownFromNear() {
		var picker = new ShotPicker(new Random(5));
		picker.step(HUNTED, 0, s -> s.kind() == Kind.SIDE);
		Shot shot = picker.step(HUNTED.with(Event.WEAK), 3.1);
		assertTrue(shot.kind() == Kind.FIRST_PERSON || shot.distance() <= 3.5, "near, was " + shot);
	}

	@Test
	void aRoomIsShownFromACameraInIt() {
		var picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
		Shot shot = picker.step(new Situation(5, false, false, List.of(1000), false).with(Event.ROOM), 5.1);
		assertEquals(Kind.CAMERA, shot.kind());
		assertEquals(1000, shot.camera());
		// Without such a place, a wide shot.
		picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
		shot = picker.step(new Situation(5, false, false, List.of(), false).with(Event.ROOM), 5.1, s -> s.kind() != Kind.CRANE);
		assertTrue(shot.kind() == Kind.CHASE && shot.distance() >= 7, "was " + shot);
	}

	@Test
	void anEventThatWouldLookBadIsLeftOut() {
		var picker = new ShotPicker(new Random(5));
		Shot before = picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
		assertSame(before, picker.step(RUNNING.with(Event.FOUND), 3.1, s -> s.kind() == Kind.CHASE));
	}

	@Test
	void theStairsGoOnIntoAChase() {
		for (int seed = 0; seed < 50; seed++) {
			ShotPicker picker = new ShotPicker(new Random(seed));
			Shot stairs = picker.step(RUNNING.climbing(2), 0);
			assertEquals(Kind.STAIRS, stairs.kind());
			Shot shot = stairs;
			for (double t = 0.1; shot == stairs; t += 0.05) {
				shot = picker.step(RUNNING, t);
			}
			assertEquals(Kind.CHASE, shot.kind());
			assertTrue(shot.continues(stairs));
		}
	}

	@Test
	void theCameraOfARoomHasAPause() {
		Situation room = new Situation(4, false, false, List.of(ShotPicker.ROOM_CAMERA), false);
		for (int seed = 0; seed < 50; seed++) {
			ShotPicker picker = new ShotPicker(new Random(seed));
			double ended = Double.NEGATIVE_INFINITY;
			Shot before = null;
			for (double t = 0; t < 200; t += 0.05) {
				Shot shot = picker.step(room, t);
				if (before != null && shot != before) {
					if (shot.kind() == Kind.CAMERA) {
						assertTrue(t - ended >= ShotPicker.ROOM_CAMERA_PAUSE - 0.01, "again after " + (t - ended));
					}
					if (before.kind() == Kind.CAMERA) {
						ended = t;
					}
				}
				before = shot;
			}
		}
	}

	@Test
	void whatTheTargetSeesIsShownAtOnce() {
		var picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
		Shot both = picker.step(RUNNING.spotting(new Surprise(25.0)), 2.5);
		assertEquals(Kind.SURPRISE, both.kind());
		assertEquals(25, both.yawOffset());
		picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
		assertEquals(Kind.FIRST_PERSON, picker.step(RUNNING.spotting(new Surprise(null)), 2.5).kind(), "no room over the shoulder");
	}

	@Test
	void aSpoiledChaseIsKeptWhereNothingElseFits() {
		var picker = new ShotPicker(new Random(5));
		Shot chase = picker.step(RUNNING, 0, s -> s.kind() == Kind.CHASE);
		assertEquals(Kind.CHASE, chase.kind());
		Situation spoiled = new Situation(5, false, false, List.of(), true);
		Situation ruined = new Situation(5, false, false, List.of(), true, null, true, false);
		for (double t = 0.05; t < 7; t += 0.05) {
			assertEquals(Kind.CHASE, picker.step(spoiled, t, s -> false).kind(), "at " + t);
		}
		assertEquals(Kind.FIRST_PERSON, picker.step(ruined, 7, s -> false).kind());
	}

	@Test
	void whoTurnsBackIntoTheCameraIsSeenFromTheFront() {
		var picker = new ShotPicker(new Random(5));
		assertEquals(Kind.CHASE, picker.step(RUNNING, 0, s -> s.kind() == Kind.CHASE).kind());
		Situation ruined = new Situation(5, false, false, List.of(), true, null, true, false);
		Shot front = picker.step(ruined, 3, s -> s.kind() == Kind.HERO && Math.abs(s.yawOffset()) > 145);
		assertEquals(Kind.HERO, front.kind());
	}

	@Test
	void shotsThatFailAtOnceAreNotTriedAgainAndAgain() {
		for (int seed = 0; seed < 50; seed++) {
			var picker = new ShotPicker(new Random(seed));
			Situation ruined = new Situation(5, false, false, List.of(), true, null, true, false);
			Shot shot = picker.step(RUNNING, 0, s -> s.kind() == Kind.CHASE);
			int cuts = 0;
			for (double t = 5; t < 7; t += 0.05) {
				// All look good beforehand, and none is.
				Shot next = picker.step(shot.kind() == Kind.FIRST_PERSON ? RUNNING : ruined, t);
				cuts += next == shot ? 0 : 1;
				shot = next;
			}
			assertTrue(cuts <= 3, "cuts " + cuts);
			assertEquals(Kind.FIRST_PERSON, shot.kind());
		}
	}

	/** A wall has ended a shot from the side at once. The next one from elsewhere may end like that too, but a chase goes on. */
	@Test
	void afterAShotThatFailedComesAChase() {
		for (int seed = 0; seed < 50; seed++) {
			var picker = new ShotPicker(new Random(seed), false);
			Situation ruined = new Situation(4, false, false, List.of(1, 4), true, null, true, false);
			assertEquals(Kind.SIDE, picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE).kind());
			assertEquals(Kind.CHASE, picker.step(ruined, 1.3).kind());
		}
	}

	/** What she sees must not cut off a picture that has only just begun. */
	@Test
	void whatTheTargetSeesWaitsForAPictureThatHasJustBegun() {
		var picker = new ShotPicker(new Random(5), false);
		assertEquals(Kind.SIDE, picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE).kind());
		Situation ruined = new Situation(4, false, false, List.of(), true, null, true, false);
		assertEquals(Kind.CHASE, picker.step(ruined, 5, s -> s.kind() == Kind.CHASE).kind());
		Situation sees = RUNNING.spotting(new Surprise(30.0));
		for (double t = 5.05; t < 6.9; t += TICK) {
			assertEquals(Kind.CHASE, picker.step(sees, t).kind(), "at " + t);
		}
		assertEquals(Kind.SURPRISE, picker.step(sees, 7.05).kind());
	}

	@Test
	void nobodyIsInTheEyesForLong() {
		int seen = 0;
		for (Situation situation : List.of(RUNNING, STANDING, HUNTED)) {
			var cuts = film(5, 3000, situation);
			for (int i = 1; i < cuts.size(); i++) {
				if (cuts.get(i - 1).shot().kind() == Kind.FIRST_PERSON) {
					seen++;
					assertTrue(cuts.get(i).at() - cuts.get(i - 1).at() <= 5 + 2 * TICK, "was " + cuts.get(i - 1));
				}
			}
		}
		assertTrue(seen > 10, "seen " + seen);
	}

	@Test
	void aHeldShotGoesOn() {
		var picker = new ShotPicker(new Random(4));
		Shot shot = picker.step(RUNNING, 0, s -> s.kind() == Kind.CHASE);
		picker.hold(true);
		for (double t = TICK; t < 60; t += TICK) {
			assertSame(shot, picker.step(t < 30 ? RUNNING : HUNTED, t), "at " + t);
		}
		assertTrue(picker.holds());
		picker.hold(false);
		assertNotSame(shot, picker.step(RUNNING, 60));
	}

	@Test
	void aHeldShotOfAMobEndsWithIt() {
		var picker = new ShotPicker(new Random(4));
		Shot shot = picker.step(new Situation(5, true, true, List.of(), false, new Surprise(null), false, false), 0);
		assertEquals(Kind.HUNTER, shot.kind());
		picker.hold(true);
		assertSame(shot, picker.step(HUNTED, 30));
		assertNotSame(shot, picker.step(new Situation(5, false, false, List.of(), true, null, true, false), 31));
		assertFalse(picker.holds());
	}

	@Test
	void anotherShotComesWhenAsked() {
		for (int seed = 0; seed < 50; seed++) {
			var picker = new ShotPicker(new Random(seed));
			Shot shot = picker.step(RUNNING, 0);
			picker.hold(seed % 2 == 0);
			picker.skip();
			Shot next = picker.step(RUNNING, TICK);
			assertNotEquals(shot.kind(), next.kind());
			assertFalse(picker.holds());
			assertSame(next, picker.step(RUNNING, 2 * TICK), "once");
		}
	}

	@Test
	void whereNothingElseIsGoodTheShotStays() {
		var picker = new ShotPicker(new Random(4));
		Shot shot = picker.step(RUNNING, 0, s -> s.kind() == Kind.CHASE);
		picker.skip();
		assertSame(shot, picker.step(RUNNING, TICK, s -> s.kind() == Kind.CHASE));
	}

	@Test
	void theEyesCanBeAvoided() {
		for (Situation situation : List.of(RUNNING, STANDING, HUNTED)) {
			var picker = new ShotPicker(new Random(6));
			picker.wants(EnumSet.of(Kind.FIRST_PERSON), 1);
			assertFalse(kinds(film(6, 0, 1800, situation, picker)).contains(Kind.FIRST_PERSON), "in " + situation);
			// But they are still better than a wall.
			picker.reset();
			assertEquals(Kind.FIRST_PERSON, picker.step(situation, 1801, s -> false).kind());
		}
	}

	/** Whatever is left, also only the chase. */
	@Test
	void shotsThatAreOffAreNotShown() {
		var all = EnumSet.complementOf(EnumSet.of(Kind.CHASE));
		for (Situation situation : List.of(RUNNING, STANDING, HUNTED)) {
			for (Kind off : all) {
				var picker = new ShotPicker(new Random(6));
				picker.wants(EnumSet.of(off), 1);
				assertFalse(kinds(film(0, 600, situation, picker, s -> true)).contains(off), off + " in " + situation);
			}
			var picker = new ShotPicker(new Random(6));
			picker.wants(all, 1);
			assertEquals(EnumSet.of(Kind.CHASE), kinds(film(0, 600, situation, picker, s -> true)), "in " + situation);
		}
	}

	/** Those that come by themselves too. */
	@Test
	void surprisesThatAreOffDoNotCome() {
		var sneaks = new Situation(0, false, false, List.of(), false, new Surprise(null));
		var picker = new ShotPicker(new Random(6));
		picker.step(sneaks, 0);
		assertEquals(Kind.HUNTER, picker.step(sneaks, 2).kind());
		picker = new ShotPicker(new Random(6));
		picker.wants(EnumSet.of(Kind.HUNTER), 1);
		picker.step(sneaks, 0);
		assertNotEquals(Kind.HUNTER, picker.step(sneaks, 2).kind());
	}

	@Test
	void shotThatIsSwitchedOffEnds() {
		var picker = new ShotPicker(new Random(6));
		Kind first = picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE).kind();
		assertEquals(Kind.SIDE, first);
		picker.wants(EnumSet.of(Kind.SIDE), 1);
		assertNotEquals(Kind.SIDE, picker.step(RUNNING, TICK).kind());
	}

	@Test
	void paceDecidesHowOftenItCuts() {
		int[] cuts = new int[3];
		for (int seed = 0; seed < 20; seed++) {
			for (int i = 0; i < 3; i++) {
				var picker = new ShotPicker(new Random(seed));
				picker.wants(Set.of(), new double[] {1.5, 1, 0.65}[i]);
				cuts[i] += film(seed, 0, 300, RUNNING, picker).size();
			}
		}
		assertTrue(cuts[0] * 1.2 < cuts[1] && cuts[1] * 1.2 < cuts[2], "calm, normal, fast: " + java.util.Arrays.toString(cuts));
	}

	@Test
	void eyesAreNotLeftForAMoment() {
		var picker = new ShotPicker(new Random(5));
		assertEquals(Kind.FIRST_PERSON, picker.step(RUNNING, 10, s -> false, s -> false).kind());
		for (double t = 10; t < 10 + ShotPicker.EYES_WAIT - 0.3; t += TICK) {
			assertEquals(Kind.FIRST_PERSON, picker.step(RUNNING, t, s -> s.kind() == Kind.CHASE, s -> false).kind(), "nothing else lasts at " + t);
		}
		Shot next = null;
		for (double t = 10 + ShotPicker.EYES_WAIT - 0.3; t < 10 + ShotPicker.EYES_WAIT + 2; t += TICK) {
			next = picker.step(RUNNING, t, s -> s.kind() == Kind.CHASE, s -> false);
		}
		assertEquals(Kind.CHASE, next.kind(), "but not for ever");
	}

	@Test
	void eyesAreLeftForWhatLasts() {
		var picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 10, s -> false, s -> false);
		Shot next = null;
		for (double t = 10; t < 14; t += TICK) {
			next = picker.step(RUNNING, t, s -> s.kind() == Kind.CHASE, s -> true);
		}
		assertEquals(Kind.CHASE, next.kind());
	}

	@Test
	void aSurpriseThatWouldSoonEndIsLeftOut() {
		var picker = new ShotPicker(new Random(5));
		Shot calm = picker.step(STANDING, 10);
		assertSame(calm, picker.step(surprised(20.0), 11, s -> true, s -> s.kind() != Kind.SURPRISE));
		assertEquals(Kind.SURPRISE, picker.step(surprised(20.0), 11.5).kind(), "as soon as there is room");
	}

	@Test
	void whatTheTargetSeesIsNoSurpriseOnceMore() {
		var picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
		assertEquals(Kind.SURPRISE, picker.step(RUNNING.spotting(new Surprise(25.0)), 2.5).kind());
		for (double t = 2.55; t < 12; t += TICK) {
			assertTrue(picker.step(surprised(20.0), t).kind() != Kind.SURPRISE || t < 6.6, "again at " + t);
		}
	}

	@Test
	void whatTheTargetSeesIsSeenWithItsEyesIfThereIsNoRoomForLong() {
		var picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 0, s -> s.kind() == Kind.SIDE);
		var sees = RUNNING.spotting(new Surprise(25.0));
		assertEquals(Kind.FIRST_PERSON, picker.step(sees, 2.5, s -> true, s -> s.kind() != Kind.SURPRISE).kind());
		// But not again and again.
		double eyes = 0;
		for (double t = 2.55; t < 62; t += TICK) {
			eyes += picker.step(sees, t, s -> s.kind() != Kind.FIRST_PERSON, s -> s.kind() != Kind.SURPRISE).kind() == Kind.FIRST_PERSON ? TICK : 0;
		}
		assertTrue(eyes < 0.25 * 60, "in the eyes for " + eyes);
	}

	private static Situation at(Point.Reason reason) {
		return RUNNING.at(new Point(reason, 30.0));
	}

	@Test
	void aHazardIsShownTogetherWithHer() {
		var picker = new ShotPicker(new Random(5));
		Shot first = picker.step(RUNNING, 0);
		assertSame(first, picker.step(at(Point.Reason.HAZARD), 2), "not right after a cut");
		Shot both = picker.step(at(Point.Reason.HAZARD), 3.1);
		assertEquals(Kind.TOGETHER, both.kind());
		assertEquals(30, both.yawOffset());
		assertTrue(both.seconds() >= 3 && both.seconds() <= 4, "long enough to read, " + both.seconds());
		assertSame(both, picker.step(RUNNING, 5.9));
	}

	@Test
	void hazardsAreNotShownAgainAndAgain() {
		var cuts = film(5, 0, 300, at(Point.Reason.HAZARD), new ShotPicker(new Random(5)));
		assertPause(cuts, Kind.TOGETHER, ShotPicker.TOGETHER_PAUSE);
		assertTrue(kinds(cuts).contains(Kind.TOGETHER));
	}

	@Test
	void whatMakesHerHesitateIsNoNewsInDanger() {
		var picker = new ShotPicker(new Random(5));
		picker.step(HUNTED, 0);
		assertNotEquals(Kind.TOGETHER, picker.step(HUNTED.at(new Point(Point.Reason.HESITATES, 30.0)), 3.1).kind());
		assertEquals(Kind.TOGETHER, picker.step(HUNTED.at(new Point(Point.Reason.HAZARD, 30.0)), 3.2).kind());
	}

	@Test
	void whereNoCameraShowsBothTheFilmGoesOn() {
		var picker = new ShotPicker(new Random(5));
		Shot first = picker.step(RUNNING, 0);
		assertSame(first, picker.step(RUNNING.at(new Point(Point.Reason.HAZARD, null)), 3.1));
		assertSame(first, picker.step(at(Point.Reason.HAZARD), 3.2, s -> s.kind() != Kind.TOGETHER));
	}

	@Test
	void aCloseCallIsNotCutInTheMiddle() {
		var picker = new ShotPicker(new Random(5));
		Shot first = picker.step(RUNNING, 0, s -> s.kind() == Kind.CHASE);
		double end = first.seconds();
		assertSame(first, picker.step(RUNNING.near(true), end + 1));
		assertSame(first, picker.step(RUNNING.near(true), end + 2.9));
		assertNotSame(first, picker.step(RUNNING.near(true), end + 3.1), "but not for ever");
	}

	@Test
	void aChaseIsLeftForADoorOrAFlyBy() {
		for (Kind kind : List.of(Kind.DOORWAY, Kind.FLY_BY)) {
			var picker = new ShotPicker(new Random(5));
			assertEquals(Kind.CHASE, picker.step(RUNNING, 0, s -> s.kind() == Kind.CHASE).kind());
			assertEquals(Kind.CHASE, picker.step(RUNNING, 6.9, s -> s.kind() == kind).kind());
			assertEquals(kind, picker.step(RUNNING, 7, s -> s.kind() == kind).kind());
		}
	}

	@Test
	void theHandIsShownWhenSheUsesSomething() {
		var picker = new ShotPicker(new Random(5));
		picker.step(STANDING, 0);
		assertEquals(Kind.HAND, picker.step(STANDING.with(Event.USES), 3.1).kind());
	}

	@Test
	void theFaceIsShownWhenSheIsHurtButNotOnTheRunFromAMob() {
		var picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 0);
		assertEquals(Kind.FACE, picker.step(new Situation(2, true, false, List.of(), false).with(Event.HURT), 3.1).kind());
		picker = new ShotPicker(new Random(5));
		picker.step(HUNTED, 0);
		assertNotEquals(Kind.FACE, picker.step(HUNTED.with(Event.HURT), 3.1).kind());
	}

	@Test
	void aLightBehindHerMakesASilhouette() {
		assertFalse(kinds(film(2, 1800, STANDING)).contains(Kind.SILHOUETTE));
		var dark = film(2, 1800, STANDING.backlit(77.0)).stream().map(Cut::shot).filter(s -> s.kind() == Kind.SILHOUETTE).toList();
		assertFalse(dark.isEmpty());
		assertEquals(77, dark.getFirst().yawOffset());
	}

	@Test
	void rareShotsStayRare() {
		var cuts = film(0, 3000, RUNNING, new ShotPicker(new Random(7)), s -> true);
		assertTrue(kinds(cuts).containsAll(Set.of(Kind.FLY_BY, Kind.DOORWAY)));
		assertPause(cuts, Kind.FLY_BY, ShotPicker.FLY_BY_PAUSE);
		assertPause(cuts, Kind.DOORWAY, ShotPicker.DOORWAY_PAUSE);
		assertPause(cuts, Kind.PASS_OVER, ShotPicker.SHOWY_PAUSE);
		assertPause(film(0, 3000, RUNNING, new ShotPicker(new Random(7)), s -> s.kind() != Kind.DOORWAY && s.kind() != Kind.FLY_BY), Kind.LOW, ShotPicker.LOW_PAUSE);
	}

	@Test
	void aCameraThatCannotFollowIsLeftButNotForHerEyes() {
		var picker = new ShotPicker(new Random(5));
		Shot chase = picker.step(RUNNING, 0, x -> x.kind() == Kind.CHASE);
		assertSame(chase, picker.step(RUNNING.lost(true), 2, x -> x.kind() == Kind.FIRST_PERSON), "it will catch up");
		assertEquals(Kind.SIDE, picker.step(RUNNING.lost(true), 2.1, x -> x.kind() == Kind.SIDE).kind());
	}

	@Test
	void theFaceOfARunnerIsNoCloseUp() {
		var picker = new ShotPicker(new Random(5));
		picker.step(RUNNING, 0);
		assertNotEquals(Kind.FACE, picker.step(new Situation(5, true, false, List.of(), false).with(Event.HURT), 3.1).kind());
	}

	@Test
	void aChaseThatGoesOnAndOnIsLeftAtOnce() {
		var picker = new ShotPicker(new Random(5));
		Shot first = picker.step(RUNNING, 0, x -> x.kind() == Kind.CHASE);
		double end = first.seconds() + 0.1;
		Shot second = picker.step(RUNNING, end, x -> x.kind() == Kind.CHASE);
		assertTrue(second != first && second.kind() == Kind.CHASE, "no cut, but another one, was " + second);
		assertEquals(Kind.FLY_BY, picker.step(RUNNING, end + 0.1, x -> x.kind() == Kind.FLY_BY).kind());
	}

	@Test
	void oneRareShotDoesNotFollowAnother() {
		var rare = Set.of(Kind.FLY_BY, Kind.DOORWAY, Kind.LOW);
		var cuts = film(0, 3000, RUNNING, new ShotPicker(new Random(7)), s -> true);
		double ended = Double.NEGATIVE_INFINITY;
		int seen = 0;
		for (int i = 0; i + 1 < cuts.size(); i++) {
			if (rare.contains(cuts.get(i).shot().kind())) {
				seen++;
				assertTrue(cuts.get(i).at() - ended >= ShotPicker.RARE_PAUSE - 0.1, "after " + (cuts.get(i).at() - ended));
				ended = cuts.get(i + 1).at();
			}
		}
		assertTrue(seen > 50, "was " + seen);
	}

	@Test
	void aRareShotIsSeenForAMomentBeforeAMobIs() {
		var picker = new ShotPicker(new Random(5));
		Shot by = picker.step(RUNNING, 0, x -> x.kind() == Kind.FLY_BY);
		assertEquals(Kind.FLY_BY, by.kind());
		assertSame(by, picker.step(RUNNING.spotting(new Surprise(30.0)), 2));
		assertEquals(Kind.SURPRISE, picker.step(RUNNING.spotting(new Surprise(30.0)), 2.6).kind());
	}
}
