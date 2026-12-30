package ghostcam.core.geom;

/** A point in the world, in block units. */
public record Pos(double x, double y, double z) {
	public boolean isFinite() {
		return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
	}
}
