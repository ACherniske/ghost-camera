package ghostcam.core.camera;

import ghostcam.core.geom.Pos;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The way somebody came. A camera on it goes round the corners they went round, and up the stairs they went up,
 * where one straight behind them would be in the wall.
 */
public final class Trail {
	/** Blocks between two points that are kept. */
	private static final double STEP = 0.25;
	/** How much of the way is kept. */
	private static final double LENGTH = 24;
	/** Further than this in one step was no walk. */
	private static final double JUMP = 8;
	/** How far before and after a place the way is averaged: a camera cuts the corners. */
	private static final double SMOOTH = 1;
	private static final int PARTS = 5;
	/** With less than this over the ground they go straight up or down. */
	private static final double LEVEL = 0.05;

	/** The newest first. */
	private final Deque<Pos> points = new ArrayDeque<>();
	private double length;
	/** How far they have gone in all, up to the newest point. */
	private double gone;

	/** Where they are now. */
	public void add(Pos at) {
		if (points.isEmpty()) {
			points.addFirst(at);
			return;
		}
		double step = distance(points.getFirst(), at);
		if (step > JUMP) {
			reset();
			points.addFirst(at);
		} else if (step >= STEP) {
			points.addFirst(at);
			length += step;
			gone += step;
			while (length > LENGTH) {
				Pos last = points.removeLast();
				length -= distance(points.getLast(), last);
			}
		}
	}

	public void reset() {
		points.clear();
		length = 0;
	}

	/** Whether the way back is known for this many blocks. */
	public boolean reaches(double back) {
		return length >= back + SMOOTH;
	}

	/** How far they have gone in all up to {@code now}, for telling how much further that is than a moment ago. */
	public double gone(Pos now) {
		int skip = ahead(now);
		double all = gone;
		Pos before = null;
		int i = 0;
		for (Pos point : points) {
			if (before != null) {
				all -= distance(before, point);
			}
			before = point;
			if (i++ == skip) {
				break;
			}
		}
		return before == null ? all : all + distance(onIt(now, skip), before);
	}

	/** The place this many blocks back along the way from {@code now}, or the end of the way. */
	public Pos back(Pos now, double back) {
		double x = 0;
		double y = 0;
		double z = 0;
		for (int i = 0; i < PARTS; i++) {
			Pos at = exactly(now, Math.max(0, back - SMOOTH + 2 * SMOOTH * i / (PARTS - 1)));
			x += at.x();
			y += at.y();
			z += at.z();
		}
		return new Pos(x / PARTS, y / PARTS, z / PARTS);
	}

	private Pos exactly(Pos now, double back) {
		double left = back;
		int skip = ahead(now);
		Pos from = onIt(now, skip);
		for (Pos to : points) {
			if (skip-- > 0) {
				continue;
			}
			double step = distance(from, to);
			if (step >= left && step > 0) {
				double part = left / step;
				return new Pos(from.x() + (to.x() - from.x()) * part, from.y() + (to.y() - from.y()) * part, from.z() + (to.z() - from.z()) * part);
			}
			left -= step;
			from = to;
		}
		return from;
	}

	/** The place on the way where they are now. The height in a picture may be a little late, which is no part of the way. */
	private Pos onIt(Pos now, int skip) {
		if (points.isEmpty()) {
			return now;
		}
		Pos next = points.getFirst();
		Pos last = next;
		int i = 0;
		for (Pos point : points) {
			last = point;
			if (i++ == Math.max(skip, 1)) {
				break;
			}
			next = i <= Math.max(skip, 1) ? point : next;
		}
		double step = flat(next, last);
		double height = next.y() - last.y();
		double part = step > LEVEL ? flat(now, last) / step : height == 0 ? 1 : (now.y() - last.y()) / height;
		return new Pos(now.x(), last.y() + height * Math.clamp(part, 0, 1), now.z());
	}

	/** How many of the newest points they have not reached yet: between two ticks a picture shows them a little further back. */
	private int ahead(Pos now) {
		int count = 0;
		Pos before = null;
		for (Pos point : points) {
			if (before != null) {
				// Over the ground, as the height in a picture is a little late. Only straight up or down does the height tell.
				boolean reached = flat(before, point) > LEVEL ? flat(now, point) >= flat(before, point) : (now.y() - before.y()) * (point.y() - before.y()) <= 0;
				if (reached) {
					break;
				}
				count++;
			}
			before = point;
		}
		return count;
	}

	private static double flat(Pos a, Pos b) {
		return Math.hypot(a.x() - b.x(), a.z() - b.z());
	}

	private static double distance(Pos a, Pos b) {
		return Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
	}
}
