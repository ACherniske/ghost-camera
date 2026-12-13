package ghostcam.core.director;

import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Camera;
import java.util.List;
import java.util.Optional;

/** Picks which saved camera to show while following a target. */
public final class Director {
	private Director() {
	}

	/**
	 * @param areaCameras the cameras of the area the target is in, in priority order (empty if in no area)
	 */
	public static DirectorState step(DirectorState s, List<Camera> areaCameras, Pos target, LineOfSight los,
			double holdSeconds, double nowSeconds) {
		if (s.manualOverride()) {
			return s;
		}
		if (s.current().isPresent() && nowSeconds - s.since() < holdSeconds) {
			return s;
		}
		Optional<Camera> candidate = areaCameras.stream().filter(c -> los.clear(c.pos(), target)).findFirst();
		if (candidate.isEmpty() || candidate.equals(s.current())) {
			return s;
		}
		return new DirectorState(candidate, nowSeconds, false);
	}
}
