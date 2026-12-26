package ghostcam.core.director;

import ghostcam.core.geom.Pos;
import java.util.List;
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
				if (far > now && score > most && free(place, body, room) && free(camera, place, room)) {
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

	private static boolean free(Pos from, Pos to, Reveal.Room room) {
		return room.clear(from, to) >= distance(from, to) - SAME;
	}

	private static double distance(Pos a, Pos b) {
		return Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
	}
}
