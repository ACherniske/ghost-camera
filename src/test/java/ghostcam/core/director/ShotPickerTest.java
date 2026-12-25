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
import org.junit.jupiter.api.Test;

class ShotPickerTest {
	private static final double TICK = 0.05;
	private static final Situation RUNNING = new Situation(5, false, false, List.of(1, 4), false);
	private static final Situation STANDING = new Situation(0, false, false, List.of(), false);
	private static final Situation HUNTED = new Situation(5, true, true, List.of(), false);

	private record Cut(double at, Shot shot) {
	}

	private static List<Cut> film(long seed, double from, double to, Situation situation, ShotPicker picker) {
		var cuts = new ArrayList<Cut>();
		for (double t = from; t < to; t += TICK) {
			Shot shot = picker.step(situation, t);
			if (cuts.isEmpty() || cuts.getLast().shot() != shot) {
				cuts.add(new Cut(t, shot));
			}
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
		assertLengths(film(1, 600, RUNNING), 5, 9);
		assertLengths(film(1, 600, HUNTED), 2.5, 4.5);
	}

	@Test
	void everyKindThatFitsIsUsed() {
		assertEquals(EnumSet.of(Kind.CHASE, Kind.SIDE, Kind.CAMERA, Kind.FIRST_PERSON), kinds(film(2, 900, RUNNING)));
		assertEquals(EnumSet.of(Kind.CHASE, Kind.ORBIT, Kind.FIRST_PERSON, Kind.HERO), kinds(film(2, 900, STANDING)));
		assertEquals(EnumSet.of(Kind.CHASE, Kind.SIDE, Kind.FIRST_PERSON, Kind.HUNTER, Kind.PURSUIT), kinds(film(2, 900, HUNTED)));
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
		assertSame(calm, picker.step(HUNTED, 11.9));
		assertNotSame(calm, picker.step(HUNTED, 12));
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
		assertTrue(dangerPart > 0.12, "danger: " + dangerPart);
	}

	@Test
	void firstPersonDoesNotComeBackSoon() {
		var cuts = film(6, 3000, HUNTED);
		double end = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < cuts.size() - 1; i++) {
			if (cuts.get(i).shot().kind() == Kind.FIRST_PERSON) {
				assertTrue(cuts.get(i).at() - end >= 12 - 0.001, "pause of " + (cuts.get(i).at() - end));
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
		assertSame(shot, picker.step(spoiled, 1.2));
		Shot next = picker.step(spoiled, 1.35);
		assertNotSame(shot, next);
		assertNotEquals(shot.kind(), next.kind());
	}

	@Test
	void newPlaceIsShownFromAbove() {
		var arrived = new Situation(5, false, false, List.of(), false, null, false, true);
		var high = film(4, 600, arrived).stream().map(Cut::shot).filter(s -> s.kind() == Kind.HIGH).toList();
		assertTrue(high.size() > 20, "was " + high.size());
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

	@Test
	void ruinedShotIsLeftAtOnce() {
		var picker = new ShotPicker(new Random(8));
		var ruined = new Situation(5, false, false, List.of(), true, null, true, false);
		Shot shot = picker.step(RUNNING, 0);
		assertSame(shot, picker.step(ruined, 0.15));
		assertSame(shot, picker.step(RUNNING, 0.2), "fine again");
		assertSame(shot, picker.step(ruined, 0.35));
		assertNotSame(shot, picker.step(ruined, 0.4));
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
	void whenNothingIsGoodTheEyesAreAndThenACloseChase() {
		var picker = new ShotPicker(new Random(12));
		Shot first = picker.step(RUNNING, 0, s -> false);
		assertEquals(Kind.FIRST_PERSON, first.kind());
		Shot next = picker.step(RUNNING, 10, s -> false);
		assertEquals(Kind.CHASE, next.kind());
		assertEquals(0, next.yawOffset());
		assertEquals(3.5, next.distance());
		assertTrue(next.seconds() >= 5 && next.seconds() <= 9, "was " + next.seconds());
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
		assertTrue(Danger.hunts(16, 0.7, false, 0.1));
		assertFalse(Danger.hunts(16.1, 1, true, 5));
		assertFalse(Danger.hunts(5, 0.69, true, 5));
		assertFalse(Danger.hunts(5, 1, false, 0));
		assertTrue(Danger.hunts(5, 1, true, -1), "a slow attacker falls behind and is still after it");
	}
}
