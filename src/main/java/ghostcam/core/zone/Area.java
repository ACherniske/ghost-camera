package ghostcam.core.zone;

import ghostcam.core.geom.Box3i;
import java.util.List;

/** A sub-region of a zone with its cameras in priority order, used by the director. */
public record Area(String id, String name, List<Box3i> boxes, List<String> cameraIds) {
	public Area {
		boxes = List.copyOf(boxes);
		cameraIds = List.copyOf(cameraIds);
	}
}
