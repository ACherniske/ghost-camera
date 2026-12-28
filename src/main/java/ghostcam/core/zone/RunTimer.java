package ghostcam.core.zone;

import ghostcam.core.geom.Pos;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Which part of a zone runs are timed in.
 *
 * @param everywhere the whole zone, whatever the areas are
 * @param areas the ids of the areas that a run goes through, in any order
 */
public record RunTimer(boolean everywhere, Set<String> areas) {
	public static final RunTimer OFF = new RunTimer(false, Set.of());

	public RunTimer {
		areas = Set.copyOf(areas);
	}

	/** With one area more or less, or with the whole zone if none is named. */
	RunTimer with(Optional<String> area, boolean on) {
		if (area.isEmpty()) {
			return new RunTimer(on, areas);
		}
		var now = new HashSet<>(areas);
		if (on) {
			now.add(area.get());
		} else {
			now.remove(area.get());
		}
		return new RunTimer(everywhere, now);
	}

	/** Whether a place in the zone is a part of the run. */
	boolean counts(List<Area> all, Pos p) {
		return everywhere || all.stream().anyMatch(a -> areas.contains(a.id()) && a.boxes().stream().anyMatch(b -> b.contains(p)));
	}
}
