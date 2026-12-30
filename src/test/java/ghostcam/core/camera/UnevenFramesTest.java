package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.camera.Follow.Target;
import ghostcam.core.geom.Pos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.DoubleBinaryOperator;
import org.junit.jupiter.api.Test;

/**
 * The chase of somebody on their way through narrow places, at any frame rate and also with one that changes all the
 * time or stands still for some ticks.
 */
class UnevenFramesTest {
	private static final double EYES = 1.62;
	private static final double RUN = 0.28;
	/** By then the camera has found its place behind them. */
	private static final int SETTLED = 35;
	private static final int RUNS = 32;
	private static final List<Follow.Style> CHASES = List.of(new Follow.Style(0, 4, 0.3), new Follow.Style(0, 4, 1), new Follow.Style(0, 2.8, 0.7), new Follow.Style(20, 4, 1),
			new Follow.Style(-20, 5, 1.4), new Follow.Style(25, 7, 2), new Follow.Style(-25, 8, 2), new Follow.Style(0, 8, 1));

	private interface World {
		boolean air(double x, double y, double z);
	}

	/** Feet and where they go, one for each tick. */
	private record Way(World world, List<Pos> feet) {
	}

	private static double dist(Pos a, Pos b) {
		return Math.sqrt(Math.pow(a.x() - b.x(), 2) + Math.pow(a.y() - b.y(), 2) + Math.pow(a.z() - b.z(), 2));
	}

	private static Pos between(Pos a, Pos b, double part) {
		return new Pos(a.x() + (b.x() - a.x()) * part, a.y() + (b.y() - a.y()) * part, a.z() + (b.z() - a.z()) * part);
	}

	private static double sight(World world, Pos a, Pos b) {
		double d = dist(a, b);
		int n = (int) Math.ceil(d / 0.02);
		for (int i = 1; i <= n; i++) {
			Pos at = between(a, b, (double) i / n);
			if (!world.air(at.x(), at.y(), at.z())) {
				return d * (i - 1) / n;
			}
		}
		return d;
	}

	private static boolean clear(World world, Pos a, Pos b) {
		return sight(world, a, b) >= dist(a, b) - 1e-6;
	}

	private static double trailSight(World world, Trail trail, Pos eyes) {
		double far = 0;
		for (double back = 0.5; back <= 12 && trail.reaches(back); back += 0.5) {
			Pos at = trail.back(eyes, back);
			if (!clear(world, eyes, at)) {
				break;
			}
			if (back > 2.2 && dist(at, eyes) < back * 0.6) {
				return far <= 2.2 ? 0 : far;
			}
			far = back;
		}
		return far;
	}

	/** What goes wrong first, or nothing. A tick may have no picture; the next one then makes up for it. */
	private static String film(Way way, Follow.Style chase, int[] pictures) {
		World world = way.world;
		var follow = new Follow();
		var trail = new Trail();
		follow.setStyle(chase);
		Pos last = eyes(way.feet.getFirst());
		var pose = new CameraPose(last, 0, 0);
		float yaw = 0;
		int unseen = 0;
		double waited = 0;
		for (int tick = 1; tick < way.feet.size(); tick++) {
			Pos eyes = eyes(way.feet.get(tick));
			if (Math.hypot(eyes.x() - last.x(), eyes.z() - last.z()) > 0.1) {
				double to = Math.toDegrees(Math.atan2(last.x() - eyes.x(), eyes.z() - last.z()));
				yaw += (float) Math.clamp(Math.IEEEremainder(to - yaw, 360), -25, 25);
			}
			trail.add(eyes);
			follow.setTrail(trail, 1, trailSight(world, trail, eyes), 0);
			int count = pictures[tick];
			for (int i = 1; i <= count; i++) {
				pose = follow.frame(FollowMode.CHASE, pose, new Target(between(last, eyes, (double) i / count), yaw, 0), waited + 0.05 / count, (a, b) -> sight(world, a, b));
				waited = 0;
			}
			last = eyes;
			if (count == 0) {
				waited += 0.05;
				continue;
			}
			unseen = clear(world, pose.pos(), eyes) || clear(world, pose.pos(), new Pos(eyes.x(), eyes.y() - 1, eyes.z())) ? 0 : unseen + 1;
			if (tick >= SETTLED) {
				if (follow.lost()) {
					return "lost";
				}
				if (unseen >= 13) {
					return "out of sight";
				}
				if (!world.air(pose.pos().x(), pose.pos().y(), pose.pos().z())) {
					return "in a block";
				}
			}
		}
		return "";
	}

	private static Pos eyes(Pos feet) {
		return new Pos(feet.x(), feet.y() + EYES, feet.z());
	}

	/** How many pictures each tick has. */
	private static int[] pictures(int run, int ticks, Random random) {
		if (run < 8) {
			return random.ints(ticks, run + 1, run + 2).toArray();
		}
		int[] pictures = random.ints(ticks, 1, 3 + run % 7).toArray();
		for (int tick = SETTLED; run >= 24 && tick < ticks; tick++) {
			if (random.nextInt(12) == 0) {
				int still = 1 + random.nextInt(4);
				for (int i = 0; i < still && tick < ticks; i++) {
					pictures[tick++] = 0;
				}
			}
		}
		return pictures;
	}

	private static void filmed(Way way) {
		var random = new Random(1);
		Map<String, Integer> wrong = new TreeMap<>();
		for (Follow.Style chase : CHASES) {
			for (int run = 0; run < RUNS; run++) {
				String what = film(way, chase, pictures(run, way.feet.size(), random));
				if (!what.isEmpty()) {
					wrong.merge(what + (run < 8 ? "" : run < 24 ? ", uneven" : ", standing still") + " " + chase, 1, Integer::sum);
				}
			}
		}
		assertEquals(Map.of(), wrong);
	}

	/** Along the corners at a run; the height is that of the ground. */
	private static Way run(World world, DoubleBinaryOperator ground, double... corners) {
		var feet = new ArrayList<Pos>();
		for (int i = 0; i + 3 < corners.length; i += 2) {
			double x = corners[i + 2] - corners[i];
			double z = corners[i + 3] - corners[i + 1];
			double length = Math.hypot(x, z);
			for (double gone = 0; gone < length; gone += RUN) {
				double atX = corners[i] + x * gone / length;
				double atZ = corners[i + 1] + z * gone / length;
				feet.add(new Pos(atX, ground.applyAsDouble(atX, atZ), atZ));
			}
		}
		return new Way(world, feet);
	}

	/** Half a block at a time, as Minecraft's stairs have it. */
	private static double step(double z, double from, double steps) {
		return Math.floor(Math.clamp(z - from, 0, steps) * 2) / 2;
	}

	/** A corridor three wide and three high, with a shaft one wide and 24 deep in its floor. */
	@Test
	void downAShaft() {
		var feet = new ArrayList<Pos>();
		double z = 7;
		double y = 24;
		for (double fall = 0; y > 0; ) {
			feet.add(new Pos(0, y, z));
			fall += z < 20.5 ? 0 : 0.08;
			y = Math.max(0, y - fall);
			z = Math.min(20.5, z + 0.2);
		}
		filmed(new Way((x, h, w) -> Math.abs(x) < 1.5 && h > 24 && h < 27 && w > 5 && w < 24 || Math.abs(x) < 0.5 && w > 20 && w < 21 && h > 0 && h <= 24.0001, feet));
	}

	@Test
	void upTheStairs() {
		filmed(run((x, y, z) -> Math.abs(x) < 1.5 && z > 0 && z < 60 && y > step(z, 20, 12) && y < step(z, 20, 12) + 3.5, (x, z) -> step(z, 20, 12), 0, 2, 0, 50));
	}

	@Test
	void downTheStairs() {
		filmed(run((x, y, z) -> Math.abs(x) < 1.5 && z > 0 && z < 60 && y > -step(z, 20, 12) && y < 3.5 - step(z, 20, 12), (x, z) -> -step(z, 20, 12), 0, 2, 0, 50));
	}

	/** To the left and to the right again, three wide. */
	@Test
	void roundCorners() {
		World world = (x, y, z) -> y > 0 && y < 3 && (Math.abs(x) < 1.5 && z > 0 && z < 21.5 || z > 18.5 && z < 21.5 && x > -1.5 && x < 13.5 || x > 10.5 && x < 13.5 && z > 18.5 && z < 50);
		filmed(run(world, (x, z) -> 0, 0, 2, 0, 20, 12, 20, 12, 45));
	}

	/** Rooms seven wide and four high; the doors between them are one wide and two high. */
	@Test
	void throughDoorways() {
		World world = (x, y, z) -> y > 0 && z > 0 && z < 63 && (Math.abs(x) < 3.5 && y < 4 && z % 8 < 7 || Math.abs(x) < 0.5 && y < 2);
		filmed(run(world, (x, z) -> 0, 0, 2, 0, 60));
	}

	/** One wide and two high, as somebody digs it. */
	@Test
	void throughATunnel() {
		World world = (x, y, z) -> y > 0 && y < 2 && (Math.abs(x) < 0.5 && z > 0 && z < 20.5 || z > 19.5 && z < 20.5 && x > -0.5 && x < 12.5 || x > 11.5 && x < 12.5 && z > 19.5 && z < 50);
		filmed(run(world, (x, z) -> 0, 0, 2, 0, 20, 12, 20, 12, 45));
	}

	/** On wings in a circle, 25 blocks a second. Now and then two pictures come at almost the same moment, though they show her at different places. */
	@Test
	void picturesAtTheSameMomentDoNotHurlItAway() {
		var random = new Random(1);
		double most = 0;
		for (Follow.Style chase : CHASES) {
			for (int run = 0; run < RUNS; run++) {
				var follow = new Follow();
				follow.setStyle(chase);
				var pose = new CameraPose(new Pos(0, 0, 0), 0, 0);
				double round = 0;
				for (int picture = 0; picture < 2000; picture++) {
					round += 25.0 / 20 / 80;
					double seconds = random.nextInt(20) == 0 ? 1e-5 : 1.0 / 80;
					Pos eyes = new Pos(20 * Math.sin(round), 40 + 5 * Math.sin(round * 1.2), 20 * Math.cos(round));
					pose = follow.frame(FollowMode.CHASE, pose, new Target(eyes, (float) Math.toDegrees(-round) - 90, 0), seconds, UnevenFramesTest::dist);
					most = Math.max(most, dist(pose.pos(), eyes) - Math.hypot(chase.distance(), chase.height()));
				}
			}
		}
		assertTrue(most < 6, "it falls back by " + most);
	}
}
