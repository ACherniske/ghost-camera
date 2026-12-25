package ghostcam.core.camera;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.List;

/** Keeps the camera inside a zone's boxes: it slides along the edge and crosses between touching boxes. */
public final class ZoneBounds {
	/** Below one block, so a step can never jump a gap between boxes. */
	private static final double STEP = 0.5;
	/** Upper faces are exclusive, so the camera stops this far inside them. */
	private static final double INSET = 0.001;

	private ZoneBounds() {
	}

	/** Where a move from {@code from} to {@code to} ends. From outside, it enters at the point nearest to {@code to}. */
	public static Pos slide(List<Box3i> boxes, Pos from, Pos to) {
		var current = holding(boxes, from);
		if (current == null) {
			return nearest(boxes, to);
		}
		if (current.contains(to)) {
			return to;
		}
		double dx = to.x() - from.x();
		double dy = to.y() - from.y();
		double dz = to.z() - from.z();
		int steps = (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) / STEP);
		var at = from;
		for (int i = 0; i < steps; i++) {
			at = walk(boxes, at, dx / steps, dy / steps, dz / steps);
		}
		return at;
	}

	/** How far one gets from {@code from} straight towards {@code to} without leaving the zone: 0 from outside. */
	public static double reach(List<Box3i> boxes, Pos from, Pos to) {
		double dx = to.x() - from.x();
		double dy = to.y() - from.y();
		double dz = to.z() - from.z();
		double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double reached = 0;
		// Looks just past each face for a touching box.
		for (double at = 0; at < length; at = reached + INSET) {
			double part = at / length;
			var box = holding(boxes, new Pos(from.x() + dx * part, from.y() + dy * part, from.z() + dz * part));
			if (box == null) {
				return reached;
			}
			double exit = Math.min(exit(from.x(), dx, box.minX(), box.maxX()), Math.min(
					exit(from.y(), dy, box.minY(), box.maxY()), exit(from.z(), dz, box.minZ(), box.maxZ())));
			// Rounding must not keep it at the same face.
			reached = Math.max(at, exit * length);
		}
		return length;
	}

	/** Whether the straight way between two places touches the zone. */
	public static boolean crosses(List<Box3i> boxes, Pos from, Pos to) {
		return boxes.stream().anyMatch(b -> crosses(b, from, to));
	}

	private static boolean crosses(Box3i box, Pos from, Pos to) {
		double[] x = inside(from.x(), to.x() - from.x(), box.minX(), box.maxX());
		double[] y = inside(from.y(), to.y() - from.y(), box.minY(), box.maxY());
		double[] z = inside(from.z(), to.z() - from.z(), box.minZ(), box.maxZ());
		return Math.max(0, Math.max(x[0], Math.max(y[0], z[0]))) <= Math.min(1, Math.min(x[1], Math.min(y[1], z[1])));
	}

	/** The parts of the way between which a coordinate is between two sides of the box; the first is larger if it never is. */
	private static double[] inside(double from, double d, int min, int max) {
		if (d == 0) {
			boolean always = from >= min && from < max + 1;
			return new double[] {always ? 0 : 1, always ? 1 : 0};
		}
		double a = (min - from) / d;
		double b = (max + 1 - from) / d;
		return new double[] {Math.min(a, b), Math.max(a, b)};
	}

	/** The part of the way after which a coordinate leaves its side of the box. */
	private static double exit(double from, double d, int min, int max) {
		return d == 0 ? Double.POSITIVE_INFINITY : ((d > 0 ? max + 1 : min) - from) / d;
	}

	private static Pos walk(List<Box3i> boxes, Pos at, double dx, double dy, double dz) {
		var whole = new Pos(at.x() + dx, at.y() + dy, at.z() + dz);
		if (holding(boxes, whole) != null) {
			return whole;
		}
		at = enter(boxes, at, new Pos(at.x() + dx, at.y(), at.z()));
		at = enter(boxes, at, new Pos(at.x(), at.y(), at.z() + dz));
		return enter(boxes, at, new Pos(at.x(), at.y() + dy, at.z()));
	}

	/** {@code to} if it is in the zone, else the face of the current box on the way there. */
	private static Pos enter(List<Box3i> boxes, Pos at, Pos to) {
		return holding(boxes, to) != null ? to : clamp(holding(boxes, at), to);
	}

	private static Box3i holding(List<Box3i> boxes, Pos p) {
		for (var box : boxes) {
			if (box.contains(p)) {
				return box;
			}
		}
		return null;
	}

	private static Pos nearest(List<Box3i> boxes, Pos to) {
		var best = to;
		double bestDistance = Double.POSITIVE_INFINITY;
		for (var box : boxes) {
			var p = clamp(box, to);
			double dx = p.x() - to.x();
			double dy = p.y() - to.y();
			double dz = p.z() - to.z();
			double distance = dx * dx + dy * dy + dz * dz;
			if (distance < bestDistance) {
				best = p;
				bestDistance = distance;
			}
		}
		return best;
	}

	private static Pos clamp(Box3i box, Pos p) {
		return new Pos(
				Math.clamp(p.x(), box.minX(), box.maxX() + 1 - INSET),
				Math.clamp(p.y(), box.minY(), box.maxY() + 1 - INSET),
				Math.clamp(p.z(), box.minZ(), box.maxZ() + 1 - INSET));
	}
}
