package ghostcam.core.view;

import ghostcam.core.geom.ChunkXZ;
import java.util.Set;

/**
 * Which chunks a ghost viewer keeps for a zone.
 *
 * @param resident chunks sent up front and kept
 * @param center   centre of the smallest square covering {@code resident}
 * @param radius   Chebyshev radius of that square, in chunks
 */
public record ChunkPlan(ViewMode mode, Set<ChunkXZ> resident, ChunkXZ center, int radius) {
	public ChunkPlan {
		resident = Set.copyOf(resident);
	}
}
