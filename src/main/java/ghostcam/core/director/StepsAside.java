package ghostcam.core.director;

import ghostcam.core.geom.Pos;

/** Has a camera that stands beside the way get out of it when the target turns towards it, and rise when the target jumps or climbs. */
public final class StepsAside {
	/** How far beside the way of the target it stays, and how far below its eyes at most. */
	private static final double CLEAR = 1.5;
	private static final double BELOW = 0.9;
	/** It looks so many blocks ahead of the target. */
	private static final double SOON = 6;
	private static final double WALKS = 1;
	private static final double LEARNS = 0.08;
	private static final double EASE = 0.14;
	/** How near a wall it goes. */
	private static final double WALL = 0.35;

	private Pos eyes;
	private double x;
	private double z;
	/** To which side of the way it goes: -1 or 1, or 0 as long as it stands well. */
	private int side;

	public void reset() {
		eyes = null;
		x = z = 0;
		side = 0;
	}

	/** Where the camera is {@code seconds} after it was at {@code at}. */
	public Pos frame(Pos at, Pos eyes, double seconds, Reveal.Room room) {
		if (this.eyes == null || seconds <= 0) {
			this.eyes = eyes;
			return at;
		}
		double learns = 1 - Math.exp(-seconds / LEARNS);
		x += ((eyes.x() - this.eyes.x()) / seconds - x) * learns;
		z += ((eyes.z() - this.eyes.z()) / seconds - z) * learns;
		this.eyes = eyes;
		double speed = Math.hypot(x, z);
		if (speed < WALKS) {
			return at;
		}
		double ahead = ((at.x() - eyes.x()) * x + (at.z() - eyes.z()) * z) / speed;
		double beside = ((at.x() - eyes.x()) * -z + (at.z() - eyes.z()) * x) / speed;
		if (ahead < -CLEAR || ahead > SOON) {
			return at;
		}
		if (side == 0 && Math.abs(beside) < CLEAR) {
			// Past the way of the target only while that is still far enough off.
			side = beside < 0 ? -1 : 1;
			double other = -side * CLEAR - beside;
			if (ahead > 2 * CLEAR && !fits(at, -z / speed * (side * CLEAR - beside), x / speed * (side * CLEAR - beside), eyes, room) && fits(at, -z / speed * other, x / speed * other, eyes, room)) {
				side = -side;
			}
		}
		double aside = side * Math.max(0, CLEAR - side * beside);
		double up = Math.max(0, eyes.y() - BELOW - at.y());
		double part = 1 - Math.exp(-seconds / EASE);
		Pos to = go(at, -z / speed * aside, 0, x / speed * aside, part, room);
		to = go(to, 0, up, 0, part, room);
		// Better in the way than behind something.
		return sees(at, eyes, room) && !sees(to, eyes, room) ? at : to;
	}

	private static boolean fits(Pos at, double x, double z, Pos eyes, Reveal.Room room) {
		Pos to = go(at, x, 0, z, 1, room);
		return to != at && sees(to, eyes, room);
	}

	private static boolean sees(Pos at, Pos eyes, Reveal.Room room) {
		double far = Math.hypot(Math.hypot(at.x() - eyes.x(), at.y() - eyes.y()), at.z() - eyes.z());
		return room.clear(eyes, at) >= far - 1e-3;
	}

	/** This part of the way, or none if that ends right before a wall. */
	private static Pos go(Pos at, double x, double y, double z, double part, Reveal.Room room) {
		double far = Math.sqrt(x * x + y * y + z * z) * part;
		if (far < 1e-4) {
			return at;
		}
		double beyond = part * (far + WALL) / far;
		Pos past = new Pos(at.x() + x * beyond, at.y() + y * beyond, at.z() + z * beyond);
		return room.clear(at, past) < far + WALL - 1e-6 ? at : new Pos(at.x() + x * part, at.y() + y * part, at.z() + z * part);
	}
}
