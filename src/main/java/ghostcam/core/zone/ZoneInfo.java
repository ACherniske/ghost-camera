package ghostcam.core.zone;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.List;

/** The part of a zone a viewer's client needs: no owners and no viewer list. */
public record ZoneInfo(String id, String name, String dimension, List<Box3i> boxes) {
	public ZoneInfo {
		boxes = List.copyOf(boxes);
	}

	public static ZoneInfo of(Zone zone) {
		return new ZoneInfo(zone.id(), zone.name(), zone.dimension(), zone.boxes());
	}

	public boolean contains(Pos p) {
		return boxes.stream().anyMatch(b -> b.contains(p));
	}
}
