package ghostcam.core.director;

import ghostcam.core.geom.Pos;
import org.jspecify.annotations.Nullable;

/** Finds a place where a camera can slide out from behind something, so that the target comes into sight. */
public final class Reveal {
	/** What is between two places. */
	public interface Room {
		/** How far one gets from {@code from} towards {@code to}: their distance if nothing is in the way. */
		double clear(Pos from, Pos to);
	}

	/** The way of the camera, straight from where the target is hidden to where it is in sight. */
	public record Track(Pos from, Pos to) {
		/** Where the camera is after this part of the time, from 0 to 1. It leaves at full speed and comes to rest. */
		public Pos at(double part) {
			double left = 1 - Math.clamp(part, 0, 1);
			double done = 1 - left * left;
			return new Pos(from.x() + (to.x() - from.x()) * done, from.y() + (to.y() - from.y()) * done, from.z() + (to.z() - from.z()) * done);
		}
	}

	/** Degrees round from behind the target, the best first. Never from behind: after a chase that would be a jump. */
	private static final double[] ANGLES = {150, 120, 180, 90};
	private static final double[] DISTANCES = {5.5, 4.5, 7};
	/** A little below the eyes. */
	private static final double HEIGHT = -0.2;
	/** How far to each side a place is looked for, and in which steps. */
	private static final double STEP = 0.2;
	private static final int STEPS = 14;
	/** How many steps the camera starts behind the edge, at least and at most, and how many past it it ends. */
	private static final int LEAST_HIDDEN = 2;
	private static final int HIDDEN = 3;
	private static final int SEEN = 7;
	/** How far the shoulders are from the middle of a player. */
	private static final double SHOULDER = 0.4;
	/** How far away what hides the target may be: further, it is part of the scene and not of the camera's way. */
	private static final double NEAR = 3;
	private static final double LENS = 0.4;
	private static final double SAME = 1e-6;

	private Reveal() {
	}

	/**
	 * The best such way round a target that looks in the direction {@code yaw}, or null.
	 *
	 * @param side 1 or -1: which side of the target is tried first
	 */
	public static @Nullable Track find(Pos eyes, double yaw, double side, Room room) {
		for (double angle : ANGLES) {
			for (double way : new double[] {side, -side}) {
				for (double distance : DISTANCES) {
					Track track = at(eyes, Math.toRadians(yaw + way * angle), distance, room);
					if (track != null) {
						return track;
					}
				}
			}
		}
		return null;
	}

	private static @Nullable Track at(Pos eyes, double yaw, double distance, Room room) {
		double x = Math.sin(yaw);
		double z = -Math.cos(yaw);
		var line = new Pos[2 * STEPS + 1];
		var seen = new boolean[line.length];
		for (int i = 0; i < line.length; i++) {
			double beside = (i - STEPS) * STEP;
			line[i] = new Pos(eyes.x() + x * distance - z * beside, eyes.y() + HEIGHT, eyes.z() + z * distance + x * beside);
			seen[i] = free(eyes, line[i], room);
		}
		for (int i = 0; i < line.length; i++) {
			for (int out : new int[] {1, -1}) {
				int before = i - out;
				int end = i + out * (SEEN - 1);
				if (before < 0 || before >= line.length || end < 0 || end >= line.length || !seen[i] || seen[before]) {
					continue;
				}
				boolean stays = true;
				for (int j = i; j != end + out; j += out) {
					stays &= seen[j];
				}
				// No further behind the edge than it takes, but not in sight at once either.
				for (int back = LEAST_HIDDEN; stays && back <= HIDDEN; back++) {
					int start = i - out * back;
					if (start < 0 || start >= line.length || seen[start]) {
						break;
					}
					if (hides(line[start], eyes, x, z, room) && roomAlong(line[start], line[end], x, z, room)) {
						return new Track(line[start], line[end]);
					}
				}
			}
		}
		return null;
	}

	/** Whether something near the camera hides all of the target. */
	private static boolean hides(Pos camera, Pos eyes, double x, double z, Room room) {
		for (double off : new double[] {0, SHOULDER, -SHOULDER}) {
			double clear = room.clear(camera, new Pos(eyes.x() - z * off, eyes.y(), eyes.z() + x * off));
			if (clear < LENS || clear > NEAR) {
				return false;
			}
		}
		return true;
	}

	/** Whether the lens keeps off everything on its way: before it, behind it and at both ends. */
	private static boolean roomAlong(Pos from, Pos to, double x, double z, Room room) {
		double length = distance(from, to);
		double ax = (to.x() - from.x()) / length * LENS;
		double az = (to.z() - from.z()) / length * LENS;
		for (double off : new double[] {0, LENS, -LENS}) {
			if (!free(new Pos(from.x() - ax + x * off, from.y(), from.z() - az + z * off), new Pos(to.x() + ax + x * off, to.y(), to.z() + az + z * off), room)) {
				return false;
			}
		}
		return true;
	}

	private static boolean free(Pos from, Pos to, Room room) {
		return room.clear(from, to) >= distance(from, to) - SAME;
	}

	private static double distance(Pos a, Pos b) {
		return Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
	}
}
