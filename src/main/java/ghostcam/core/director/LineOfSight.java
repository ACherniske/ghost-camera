package ghostcam.core.director;

import ghostcam.core.geom.Pos;

/** Whether nothing blocks the view between two points (the client raycasts its own blocks). */
@FunctionalInterface
public interface LineOfSight {
	boolean clear(Pos from, Pos to);
}
