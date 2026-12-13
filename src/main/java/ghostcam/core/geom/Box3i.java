package ghostcam.core.geom;

/**
 * An axis-aligned box of whole blocks. Bounds are inclusive block coordinates,
 * so block {@code maxX} spans x in {@code [maxX, maxX + 1)}.
 */
public record Box3i(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
	public Box3i {
		if (minX > maxX || minY > maxY || minZ > maxZ) {
			throw new IllegalArgumentException("min corner must not exceed max corner");
		}
	}

	/** Box spanning two corners given in any order. */
	public static Box3i of(int x1, int y1, int z1, int x2, int y2, int z2) {
		return new Box3i(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
				Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
	}

	public boolean contains(Pos p) {
		return containsWithMargin(p, 0.0);
	}

	/** Whether {@code p} is inside this box grown by {@code margin} blocks on every side. */
	public boolean containsWithMargin(Pos p, double margin) {
		return within(p.x(), minX, maxX, margin)
				&& within(p.y(), minY, maxY, margin)
				&& within(p.z(), minZ, maxZ, margin);
	}

	public boolean intersects(Box3i o) {
		return minX <= o.maxX && o.minX <= maxX
				&& minY <= o.maxY && o.minY <= maxY
				&& minZ <= o.maxZ && o.minZ <= maxZ;
	}

	private static boolean within(double v, int min, int max, double margin) {
		return v >= min - margin && v < max + 1 + margin;
	}
}
