package ghostcam.core.director;

import ghostcam.core.geom.Pos;
import java.util.List;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/** Finds places for a camera that stands still: a corner of a room to watch it from, and somewhere to draw back to from a death. */
public final class Vantage {
	private static final int DIRECTIONS = 24;
	/** Degrees up from the eyes, the best first. */
	private static final double[] PITCHES = {22, 12, 35};
	private static final double NEAREST = 4.5;
	private static final double FARTHEST = 14;
	/** From here on, a room is seen as a room. */
	private static final double GOOD = 9;
	/** How far a camera keeps off the walls of its corner. */
	private static final double OFF_WALL = 0.6;
	/** The part of the way ahead that must be in sight. */
	private static final double ENOUGH = 0.7;
	/** How much a face is better than a back. */
	private static final double FACE = 0.35;
	private static final double SAME = 1e-6;

	private static final double[] AWAY_PITCHES = {40, 60, 25, 75};
	private static final double AWAY = 6.5;
	private static final double AWAY_LEAST = 1.2;

	/** The same for a camera near a body; the turns begin where the killer is right behind it. */
	private static final double[] NEAR = {3.5, 2.4, 1.7};
	private static final double[] NEAR_PITCHES = {25, 55};
	private static final int[] NEAR_TURNS = {35, -35, 70, -70, 0, 110, -110, 150, -150, 180};
	/** How much room a lens needs on each side, or the picture is half a wall. */
	private static final double BESIDE = 0.45;

	private Vantage() {
	}

	/**
	 * The best corner to watch from, or null.
	 *
	 * @param yaw which way the target goes
	 * @param ahead where it may be in the next seconds
	 */
	public static @Nullable Pos corner(Pos eyes, double yaw, List<Pos> ahead, Reveal.Room room) {
		Pos best = null;
		double most = 0;
		for (double pitch : PITCHES) {
			for (int i = 0; i < DIRECTIONS; i++) {
				double turn = 360.0 * i / DIRECTIONS;
				double far = room.clear(eyes, at(eyes, yaw + turn, pitch, FARTHEST + OFF_WALL)) - OFF_WALL;
				if (far < NEAREST) {
					continue;
				}
				Pos place = at(eyes, yaw + turn, pitch, far);
				if (!free(place, eyes, room)) {
					continue;
				}
				int seen = 0;
				for (Pos then : ahead) {
					seen += distance(place, then) >= NEAREST / 2 && free(place, then, room) ? 1 : 0;
				}
				double part = ahead.isEmpty() ? 1 : (double) seen / ahead.size();
				if (part < ENOUGH) {
					continue;
				}
				// 180 is before the target.
				double score = part + Math.min(far, GOOD) / GOOD + FACE * (1 - Math.cos(Math.toRadians(turn))) / 2;
				if (score > most + SAME) {
					most = score;
					best = place;
				}
			}
		}
		return best;
	}

	/**
	 * A place near a body to see it from, best from the side of whoever killed it, or null.
	 *
	 * @param good whether nobody is in the way there and the like
	 */
	public static @Nullable Pos near(Pos body, Pos killer, Reveal.Room room, Predicate<Pos> good) {
		double from = Math.toDegrees(Math.atan2(body.x() - killer.x(), killer.z() - body.z()));
		for (double far : NEAR) {
			for (double pitch : NEAR_PITCHES) {
				for (int turn : NEAR_TURNS) {
					Pos place = at(body, from + turn, pitch, far);
					if (free(body, place, room) && offWalls(place, room) && good.test(place)) {
						return place;
					}
				}
			}
		}
		return null;
	}

	/** Where the camera ends that draws back from the body, on a free way from where it is, or null if there is no room. */
	public static @Nullable Pos away(Pos body, Pos camera, Reveal.Room room) {
		double from = Math.toDegrees(Math.atan2(camera.x() - body.x(), body.z() - camera.z()));
		double now = distance(camera, body);
		Pos best = null;
		double most = AWAY_LEAST;
		for (double pitch : AWAY_PITCHES) {
			for (int i = 0; i < DIRECTIONS; i++) {
				double turn = 360.0 * i / DIRECTIONS;
				double off = Math.abs(Math.IEEEremainder(turn, 360));
				double far = Math.min(Math.max(AWAY, now + 1.5), room.clear(body, at(body, from + turn, pitch, Math.max(AWAY, now + 1.5) + OFF_WALL)) - OFF_WALL);
				Pos place = at(body, from + turn, pitch, far);
				// Further away and no big turn.
				double score = far - now - off / 90;
				if (far > now && score > most && free(place, body, room) && free(camera, place, room) && offWalls(place, room)) {
					most = score;
					best = place;
				}
			}
		}
		return best;
	}

	private static Pos at(Pos eyes, double yaw, double pitch, double far) {
		double turn = Math.toRadians(yaw);
		double up = Math.toRadians(pitch);
		return new Pos(eyes.x() + Math.sin(turn) * Math.cos(up) * far, eyes.y() + Math.sin(up) * far, eyes.z() - Math.cos(turn) * Math.cos(up) * far);
	}

	private static boolean offWalls(Pos place, Reveal.Room room) {
		return free(place, new Pos(place.x() + BESIDE, place.y(), place.z()), room) && free(place, new Pos(place.x() - BESIDE, place.y(), place.z()), room)
				&& free(place, new Pos(place.x(), place.y(), place.z() + BESIDE), room) && free(place, new Pos(place.x(), place.y(), place.z() - BESIDE), room);
	}

	private static boolean free(Pos from, Pos to, Reveal.Room room) {
		return room.clear(from, to) >= distance(from, to) - SAME;
	}

	private static double distance(Pos a, Pos b) {
		return Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
	}
}
