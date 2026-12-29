package ghostcam.core.director;

import ghostcam.core.geom.Pos;
import org.jspecify.annotations.Nullable;

/** Finds places for cameras that stand still near the target: beside its way, in the room it comes into, and by its hand. */
public final class Places {
	/** In how many seconds the target passes the camera, how far beside its way that is, and how far below its eyes. */
	private static final double[] PASSES = {1.6, 1.3, 2};
	private static final double[] BESIDE = {2.4, 1.9, 1.5};
	private static final double[] LOW = {-0.6, -0.3};
	private static final double NEAREST = 4.5;
	private static final double FARTHEST = 11;
	/** How far it must be in sight after that, and for how many seconds: too short a picture only confuses. */
	private static final double AFTER = 3.5;
	private static final double STAYS = 1.4;

	/** She may turn off by these degrees, and after so many seconds on that way she must still be seen. */
	private static final double[] TURNS = {40, -40, 75, -75};
	private static final double TURNED = 0.9;
	/** At how many places on its way it is looked for walls. */
	private static final int LOOKS = 6;

	/** How far to each side a door is open at most, and the room behind it at least. */
	private static final double DOOR = 1.65;
	private static final double ROOM = 2.7;
	/** Seconds until it comes through, at least and at most. */
	private static final double SOON = 0.3;
	private static final double WAITS = 1.9;
	/** How far behind the door the camera is, and how far beside the way. */
	private static final double[] BEHIND = {5, 4, 3.2};
	private static final double[] ASIDE = {2.2, 1.4};

	private static final double[] BY_HAND = {2.3, 1.8};
	private static final double[] ABOVE_HAND = {0.7, 1.1, 0.4};
	/** How far below the eyes the knees are: what hides them fills the lower half of a low picture. */
	public static final double KNEES = 1.1;
	/** How far below the eyes the shoulder is. */
	private static final double SHOULDER = 0.35;

	private static final double STEP = 0.5;
	private static final double FLOOR = 2.7;
	private static final double LENS = 0.35;
	private static final double SAME = 1e-6;

	private Places() {
	}

	/**
	 * Low beside the way, where the target comes by in a moment, or null.
	 *
	 * @param yaw which way it goes
	 * @param speed its blocks a second
	 * @param side 1 or -1: which side is tried first
	 */
	public static @Nullable Pos flyBy(Pos eyes, double yaw, double speed, double side, Reveal.Room room) {
		for (double seconds : PASSES) {
			double ahead = Math.clamp(speed * seconds, NEAREST, FARTHEST);
			Pos past = way(eyes, yaw, ahead + Math.max(AFTER, speed * STAYS), 0, 0);
			if (!free(eyes, past, room) || !floor(way(eyes, yaw, ahead / 2, 0, 0), room) || !floor(way(eyes, yaw, ahead, 0, 0), room)) {
				continue;
			}
			for (double beside : BESIDE) {
				for (double way : new double[] {side, -side}) {
					for (double low : LOW) {
						Pos at = way(eyes, yaw, ahead, way * beside, low);
						if (free(eyes, at, room) && free(at, way(eyes, yaw, ahead, 0, 0), room) && free(at, past, room) && lens(at, room)
								&& free(at, way(eyes, yaw, ahead / 2, 0, -KNEES), room) && free(at, way(eyes, yaw, ahead, 0, -KNEES), room) && free(at, way(past, yaw, 0, 0, -KNEES), room) && seesTurns(at, eyes, yaw, speed, room)) {
							return at;
						}
					}
				}
			}
		}
		return null;
	}

	/** Whether the camera still sees somebody who soon turns off, where there is a way. */
	private static boolean seesTurns(Pos at, Pos eyes, double yaw, double speed, Reveal.Room room) {
		for (double turn : TURNS) {
			Pos then = way(eyes, yaw + turn, speed * TURNED, 0, 0);
			if (free(eyes, then, room) && !free(at, then, room)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether walls leave a camera that goes along with the target this much room all the way.
	 *
	 * @param way where it is in the end if it goes straight on
	 * @param turns the degrees by which it may turn off, where no wall is in its way
	 */
	public static boolean keepsRoom(Pos eyes, Pos at, Pos way, double[] turns, double least, Reveal.Room room) {
		for (double turn : turns) {
			double x = Math.cos(Math.toRadians(turn));
			double z = Math.sin(Math.toRadians(turn));
			Pos end = plus(eyes, new Pos(way.x() * x - way.z() * z, way.y(), way.x() * z + way.z() * x));
			if (turn != 0 && !free(eyes, end, room)) {
				continue;
			}
			for (int i = 1; i <= LOOKS; i++) {
				double part = (double) i / LOOKS;
				Pos off = new Pos((way.x() * x - way.z() * z) * part, way.y() * part, (way.x() * z + way.z() * x) * part);
				Pos then = plus(eyes, off);
				if (!free(eyes, then, room)) {
					break;
				}
				if (room.clear(then, plus(at, off)) < least) {
					return false;
				}
			}
		}
		return true;
	}

	/** In the room behind the door that the target comes to in a moment, or null; the parameters are those of {@link #flyBy}. */
	public static @Nullable Pos doorway(Pos eyes, double yaw, double speed, double side, Reveal.Room room) {
		for (double far = Math.ceil(speed * SOON / STEP) * STEP; far <= speed * WAITS; far += STEP) {
			Pos door = way(eyes, yaw, far, 0, 0);
			if (!free(eyes, door, room)) {
				return null;
			}
			Pos inside = way(eyes, yaw, far + 1.5, 0, 0);
			if (!narrow(door, yaw, room) || !free(door, inside, room) || !wide(inside, yaw, room)) {
				continue;
			}
			for (double behind : BEHIND) {
				for (double aside : ASIDE) {
					for (double way : new double[] {side, -side}) {
						Pos at = way(eyes, yaw, far + behind, way * aside, 0.1);
						if (free(at, door, room) && free(at, way(eyes, yaw, far - 0.5, 0, 0), room) && free(at, way(eyes, yaw, far + 2.5, 0, 0), room) && lens(at, room)) {
							return at;
						}
					}
				}
			}
		}
		return null;
	}

	/** Near the hand of a target that reaches for something at {@code hand}, or null. */
	public static @Nullable Pos hand(Pos eyes, Pos hand, double side, Reveal.Room room) {
		double yaw = Math.toDegrees(Math.atan2(eyes.x() - hand.x(), hand.z() - eyes.z()));
		Pos shoulder = new Pos(eyes.x(), eyes.y() - SHOULDER, eyes.z());
		for (double far : BY_HAND) {
			for (double way : new double[] {side, -side}) {
				for (double above : ABOVE_HAND) {
					// A little on her side of it, as there is a wall behind most chests.
					Pos at = way(hand, yaw, -far * 0.3, way * far * 0.95, above);
					if (free(at, hand, room) && free(at, shoulder, room) && lens(at, room)) {
						return at;
					}
				}
			}
		}
		return null;
	}

	private static Pos plus(Pos a, Pos b) {
		return new Pos(a.x() + b.x(), a.y() + b.y(), a.z() + b.z());
	}

	private static boolean narrow(Pos at, double yaw, Reveal.Room room) {
		return room.clear(at, way(at, yaw, 0, 4, 0)) <= DOOR && room.clear(at, way(at, yaw, 0, -4, 0)) <= DOOR;
	}

	private static boolean wide(Pos at, double yaw, Reveal.Room room) {
		return room.clear(at, way(at, yaw, 0, 4, 0)) >= ROOM && room.clear(at, way(at, yaw, 0, -4, 0)) >= ROOM;
	}

	/** So far ahead of a place, beside the way there, and above it. */
	private static Pos way(Pos from, double yaw, double ahead, double beside, double above) {
		double x = -Math.sin(Math.toRadians(yaw));
		double z = Math.cos(Math.toRadians(yaw));
		return new Pos(from.x() + x * ahead - z * beside, from.y() + above, from.z() + z * ahead + x * beside);
	}

	/** Whether one stands there with one's eyes at this height, or a step lower. */
	private static boolean floor(Pos eyes, Reveal.Room room) {
		return !free(eyes, new Pos(eyes.x(), eyes.y() - FLOOR, eyes.z()), room);
	}

	/** Whether nothing touches the lens. */
	private static boolean lens(Pos at, Reveal.Room room) {
		for (double[] off : new double[][] {{LENS, 0, 0}, {-LENS, 0, 0}, {0, 0, LENS}, {0, 0, -LENS}, {0, LENS, 0}, {0, -LENS, 0}}) {
			if (!free(at, new Pos(at.x() + off[0], at.y() + off[1], at.z() + off[2]), room)) {
				return false;
			}
		}
		return true;
	}

	private static boolean free(Pos from, Pos to, Reveal.Room room) {
		return room.clear(from, to) >= Math.hypot(Math.hypot(from.x() - to.x(), from.y() - to.y()), from.z() - to.z()) - SAME;
	}
}
