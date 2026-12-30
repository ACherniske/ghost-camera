package ghostcam.core.zone;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The part of a zone a player's client needs.
 *
 * @param rights what only those who may edit the zone are told
 */
public record ZoneInfo(String id, String name, String dimension, List<Box3i> boxes, List<Camera> cameras, List<Area> areas, Optional<Rights> rights) {
	public record Person(UUID id, String name) {
	}

	/**
	 * @param viewers who may view it, or nothing for everyone
	 * @param broadcastGroup the voice chat group whose talk viewers may hear
	 * @param timer where runs are timed
	 */
	public record Rights(List<Person> owners, Optional<List<Person>> viewers, Optional<String> broadcastGroup, RunTimer timer) {
		public Rights {
			owners = List.copyOf(owners);
			viewers = viewers.map(List::copyOf);
		}
	}

	public ZoneInfo {
		boxes = List.copyOf(boxes);
		cameras = List.copyOf(cameras);
		areas = List.copyOf(areas);
	}

	/** One without cameras, areas and rights. */
	public ZoneInfo(String id, String name, String dimension, List<Box3i> boxes) {
		this(id, name, dimension, boxes, List.of(), List.of(), Optional.empty());
	}

	/** For who may only view it: no owners, no viewer list and no voice group. */
	public static ZoneInfo of(Zone zone) {
		return new ZoneInfo(zone.id(), zone.name(), zone.dimension(), zone.boxes(), zone.cameras(), zone.areas(), Optional.empty());
	}

	/** For who may edit it. */
	public static ZoneInfo forEditor(Zone zone, Function<UUID, String> names) {
		var viewers = zone.viewers() instanceof Access.Listed(Set<UUID> listed) ? Optional.of(people(listed, names)) : Optional.<List<Person>>empty();
		return new ZoneInfo(zone.id(), zone.name(), zone.dimension(), zone.boxes(), zone.cameras(), zone.areas(),
				Optional.of(new Rights(people(zone.owners(), names), viewers, zone.settings().broadcastGroup(), zone.settings().timer())));
	}

	private static List<Person> people(Set<UUID> ids, Function<UUID, String> names) {
		return ids.stream().map(id -> new Person(id, names.apply(id)))
				.sorted(Comparator.comparing(Person::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Person::id)).toList();
	}

	public boolean contains(Pos p) {
		return boxes.stream().anyMatch(b -> b.contains(p));
	}

	/** The cameras for something at a place: those of the areas it is in, in their order, and then the zone's others. */
	public List<Camera> camerasFor(Pos p) {
		var first = areas.stream().filter(a -> a.boxes().stream().anyMatch(b -> b.contains(p))).flatMap(a -> a.cameraIds().stream()).distinct()
				.flatMap(id -> cameras.stream().filter(c -> c.id().equals(id))).toList();
		return Stream.concat(first.stream(), cameras.stream().filter(c -> !first.contains(c))).toList();
	}
}
