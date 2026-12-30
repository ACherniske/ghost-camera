package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.director.Reveal.Track;
import ghostcam.core.geom.Pos;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class RevealTest {
	private static final Pos EYES = new Pos(0.5, 65.6, 0.5);

	/** A box from the ground up. */
	private record Pillar(double x0, double z0, double x1, double z1) {
		boolean contains(double x, double z) {
			return x >= x0 && x <= x1 && z >= z0 && z <= z1;
		}
	}

	private static Reveal.Room room(List<Pillar> pillars) {
		return (from, to) -> {
			double length = Math.hypot(Math.hypot(to.x() - from.x(), to.y() - from.y()), to.z() - from.z());
			int steps = (int) Math.ceil(length / 0.02);
			for (int i = 0; i <= steps; i++) {
				double t = (double) i / steps;
				double x = from.x() + (to.x() - from.x()) * t;
				double z = from.z() + (to.z() - from.z()) * t;
				if (pillars.stream().anyMatch(p -> p.contains(x, z))) {
					return length * t;
				}
			}
			return length;
		};
	}

	private static double distance(Pos a, Pos b) {
		return Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
	}

	private static void assertReveals(Track track, Reveal.Room room) {
		assertNotNull(track);
		double hidden = room.clear(track.from(), EYES);
		assertTrue(hidden < distance(track.from(), EYES) - 0.1, "hidden at first");
		assertTrue(hidden < 3.5, "by something near the lens, was " + hidden);
		double x = (EYES.z() - track.from().z()) / distance(track.from(), EYES);
		double z = (track.from().x() - EYES.x()) / distance(track.from(), EYES);
		for (double side : new double[] {-0.3, 0.3}) {
			Pos shoulder = new Pos(EYES.x() + x * side, EYES.y(), EYES.z() + z * side);
			assertTrue(room.clear(track.from(), shoulder) < distance(track.from(), shoulder) - 0.1, "all of her is hidden at first");
		}
		assertEquals(distance(track.to(), EYES), room.clear(track.to(), EYES), 1e-6, "in sight at last");
		double seenAt = 1;
		for (double part = 0; part <= 1; part += 0.01) {
			Pos at = track.at(part);
			boolean seen = room.clear(at, EYES) >= distance(at, EYES) - 1e-6;
			assertTrue(seen || seenAt == 1, "never hidden again");
			seenAt = seen ? Math.min(seenAt, part) : seenAt;
			for (double[] off : new double[][] {{0.2, 0}, {-0.2, 0}, {0, 0.2}, {0, -0.2}}) {
				Pos beside = new Pos(at.x() + off[0], at.y(), at.z() + off[1]);
				assertTrue(room.clear(at, beside) >= 0.199, "the lens keeps off the wall at " + part);
			}
		}
		assertTrue(seenAt > 0.03 && seenAt < 0.35, "in sight soon, was " + seenAt);
	}

	@Test
	void aPillarHidesHerFirst() {
		var room = room(List.of(new Pillar(4, 0, 5, 1)));
		assertReveals(Reveal.find(EYES, 0, 1, room), room);
		assertReveals(Reveal.find(EYES, 0, -1, room), room);
	}

	@Test
	void aCornerDoesToo() {
		// She is in a passage, the camera in another one that crosses it.
		var room = room(List.of(new Pillar(-12, -9, -1, 5), new Pillar(2, -9, 12, 5), new Pillar(-12, 9, 12, 10)));
		assertReveals(Reveal.find(EYES, 0, 1, room), room);
	}

	@Test
	void anOpenFieldHasNone() {
		assertNull(Reveal.find(EYES, 0, 1, room(List.of())));
	}

	@Test
	void aBoxRoundHerHasNone() {
		var walls = List.of(new Pillar(-2, -2, 3, -1), new Pillar(-2, 2, 3, 3), new Pillar(-2, -2, -1, 3), new Pillar(2, -2, 3, 3));
		assertNull(Reveal.find(EYES, 0, 1, room(walls)));
	}

	@Test
	void sheIsSeenFromBeforeIfThatIsPossible() {
		// She looks south; there is a pillar before her and one behind.
		var room = room(List.of(new Pillar(0, 5, 1, 6), new Pillar(0, -5, 1, -4)));
		assertTrue(Reveal.find(EYES, 0, 1, room).to().z() > 1);
	}

	@Test
	void anyForestIsSafe() {
		var random = new Random(7);
		int found = 0;
		for (int i = 0; i < 1500; i++) {
			var trees = new java.util.ArrayList<Pillar>();
			for (int j = 0; j < 14; j++) {
				int x = random.nextInt(-9, 10);
				int z = random.nextInt(-9, 10);
				if (Math.abs(x) > 1 || Math.abs(z) > 1) {
					trees.add(new Pillar(x, z, x + 1, z + 1));
				}
			}
			var room = room(trees);
			Track track = Reveal.find(EYES, random.nextDouble() * 360, 1, room);
			if (track != null) {
				found++;
				assertReveals(track, room);
			}
		}
		assertTrue(found > 1000, "found " + found + " of 1500");
	}
}
