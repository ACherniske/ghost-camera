package ghostcam.core.zone;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** A region where ghost viewing is set up, with its cameras and director areas. */
public record Zone(String id, String name, String dimension, List<Box3i> boxes, Set<UUID> owners,
		Access viewers, List<Area> areas, List<Camera> cameras, ZoneSettings settings) {
	public Zone {
		if (boxes.isEmpty()) {
			throw new IllegalArgumentException("zone needs at least one box");
		}
		boxes = List.copyOf(boxes);
		owners = Set.copyOf(owners);
		areas = List.copyOf(areas);
		cameras = List.copyOf(cameras);
		Set<String> cameraIds = cameras.stream().map(Camera::id).collect(Collectors.toSet());
		if (cameraIds.size() != cameras.size()) {
			throw new IllegalArgumentException("zone " + id + " has duplicate camera ids");
		}
		if (areas.stream().map(Area::id).distinct().count() != areas.size()) {
			throw new IllegalArgumentException("zone " + id + " has duplicate area ids");
		}
		for (Area area : areas) {
			for (String camId : area.cameraIds()) {
				if (!cameraIds.contains(camId)) {
					throw new IllegalArgumentException("area " + area.id() + " uses unknown camera " + camId);
				}
			}
		}
	}

	public boolean contains(Pos p) {
		return boxes.stream().anyMatch(b -> b.contains(p));
	}

	/** Whether runs are timed at a place in the zone. */
	public boolean timed(Pos p) {
		return settings.timer().counts(areas, p);
	}

	/** The area's cameras, in the area's priority order. */
	public List<Camera> camerasFor(Area area) {
		Map<String, Camera> byId = cameras.stream().collect(Collectors.toMap(Camera::id, Function.identity()));
		return area.cameraIds().stream().map(byId::get).toList();
	}
}
