package ghostcam.core.zone;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** All zones on the server. Zones in the same dimension never overlap. */
public final class ZoneRegistry {
	private final Map<String, Zone> zones = new LinkedHashMap<>();

	/** Adds or replaces (same id) a zone. */
	public void put(Zone zone) throws ZoneOverlapException {
		for (Zone other : zones.values()) {
			if (!other.id().equals(zone.id()) && other.dimension().equals(zone.dimension()) && overlaps(zone, other)) {
				throw new ZoneOverlapException(zone.id(), other.id());
			}
		}
		zones.put(zone.id(), zone);
	}

	public Optional<Zone> get(String id) {
		return Optional.ofNullable(zones.get(id));
	}

	public void remove(String id) {
		zones.remove(id);
	}

	public List<Zone> all() {
		return List.copyOf(zones.values());
	}

	public Optional<Zone> zoneAt(String dimension, Pos p) {
		return zones.values().stream()
				.filter(z -> z.dimension().equals(dimension) && z.contains(p))
				.findFirst();
	}

	private static boolean overlaps(Zone a, Zone b) {
		for (Box3i x : a.boxes()) {
			for (Box3i y : b.boxes()) {
				if (x.intersects(y)) {
					return true;
				}
			}
		}
		return false;
	}
}
