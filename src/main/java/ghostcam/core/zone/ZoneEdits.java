package ghostcam.core.zone;

import ghostcam.core.geom.Box3i;
import ghostcam.core.rules.Permissions;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.view.ChunkPlanner;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Validated zone edits. Each builds the changed zone first, then checks permission, id, size and
 * overlap in that order; the registry changes only when every check passes. Nothing is created or
 * grown while the config is off: a broken config file must not open what an admin restricted.
 */
public final class ZoneEdits {
	private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");

	/** Every box is walked again at each grant, so a zone may not collect them without end. */
	public static final int MAX_BOXES = 64;

	/** Every viewer is sent all of them. */
	public static final int MAX_CAMERAS = 100;
	public static final int MAX_AREAS = 50;
	public static final int MAX_NAME = 32;
	/** Owners and viewers each. */
	public static final int MAX_PLAYERS = 100;
	private static final double MIN_FOV = 30;
	private static final double MAX_FOV = 110;

	private ZoneEdits() {}

	public sealed interface Result {
		/** The edit happened; zone is the new zone (or, for remove, the zone that was removed). */
		record Ok(Zone zone) implements Result {}

		record Rejected(String reason) implements Result {}
	}

	public static Result create(ZoneRegistry r, ServerConfig cfg, UUID by, String id, String dimension, Box3i box) {
		if (!cfg.enabled()) {
			return rejected("disabled");
		}
		if (!Permissions.canCreateZone(by, cfg)) {
			return rejected("not permitted");
		}
		if (!ID.matcher(id).matches()) {
			return rejected("bad id");
		}
		if (r.get(id).isPresent()) {
			return rejected("id taken");
		}
		var zone = new Zone(id, id, dimension, List.of(box), Set.of(by), new Access.Everyone(), List.of(), List.of(),
				ZoneSettings.defaults());
		return sizeThenPut(r, cfg, zone);
	}

	public static Result addBox(ZoneRegistry r, ServerConfig cfg, UUID by, String id, Box3i box) {
		if (!cfg.enabled()) {
			return rejected("disabled");
		}
		var existing = r.get(id);
		if (existing.isEmpty()) {
			return rejected("no such zone");
		}
		Zone old = existing.get();
		if (!Permissions.canEdit(by, old)) {
			return rejected("not permitted");
		}
		if (old.boxes().size() >= MAX_BOXES) {
			return rejected("too many boxes");
		}
		var boxes = new ArrayList<>(old.boxes());
		boxes.add(box);
		var zone = new Zone(old.id(), old.name(), old.dimension(), boxes, old.owners(), old.viewers(), old.areas(),
				old.cameras(), old.settings());
		return sizeThenPut(r, cfg, zone);
	}

	public static Result remove(ZoneRegistry r, UUID by, String id) {
		var existing = r.get(id);
		if (existing.isEmpty()) {
			return rejected("no such zone");
		}
		if (!Permissions.canEdit(by, existing.get())) {
			return rejected("not permitted");
		}
		return removeAny(r, id);
	}

	/** Removes a zone whoever owns it, for server admins. */
	public static Result removeAny(ZoneRegistry r, String id) {
		var existing = r.get(id);
		if (existing.isEmpty()) {
			return rejected("no such zone");
		}
		r.remove(id);
		return new Result.Ok(existing.get());
	}

	/** A zone's or camera's id made from its name: lower case, without what an id may not have. */
	public static String idFrom(String name) {
		String id = name.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_").replaceAll("^_+|_+$", "");
		return id.isEmpty() ? "zone" : id.substring(0, Math.min(id.length(), MAX_NAME));
	}

	/** Does what a player asks for in the editor, if they may. {@code admin} may edit zones of others. */
	public static Result apply(ZoneRegistry r, ServerConfig cfg, UUID by, boolean admin, ZoneEdit edit) {
		if (edit instanceof ZoneEdit.Delete) {
			return admin ? removeAny(r, edit.zone()) : remove(r, by, edit.zone());
		}
		if (!cfg.enabled()) {
			return rejected("disabled");
		}
		if (edit instanceof ZoneEdit.Create(String name, String dimension, Box3i box)) {
			return badName(name) ? rejected("bad name") : createNamed(r, cfg, by, name.strip(), dimension, box);
		}
		var existing = r.get(edit.zone());
		if (existing.isEmpty()) {
			return rejected("no such zone");
		}
		Zone old = existing.get();
		if (!admin && !Permissions.canEdit(by, old)) {
			return rejected("not permitted");
		}
		return switch (edit) {
			case ZoneEdit.Create c -> throw new IllegalStateException("handled above");
			case ZoneEdit.Delete d -> throw new IllegalStateException("handled above");
			case ZoneEdit.Rename(String z, String name) -> badName(name) ? rejected("bad name") : put(r, with(old).name(name.strip()));
			case ZoneEdit.AddBox(String z, Box3i box) -> {
				if (old.boxes().size() >= MAX_BOXES) {
					yield rejected("too many boxes");
				}
				yield old.boxes().contains(box) ? rejected("has that box") : sizeThenPut(r, cfg, with(old).boxes(plus(old.boxes(), box)).build());
			}
			case ZoneEdit.RemoveBox(String z, Box3i box) -> removeBox(r, old, box);
			case ZoneEdit.OpenToAll(String z, boolean open) -> {
				if (open == old.viewers() instanceof Access.Everyone) {
					yield new Result.Ok(old);
				}
				yield put(r, with(old).viewers(open ? new Access.Everyone() : new Access.Listed(old.owners())));
			}
			case ZoneEdit.AddPlayer(String z, UUID player, boolean owner) -> addPlayer(r, old, player, owner);
			case ZoneEdit.RemovePlayer(String z, UUID player, boolean owner) -> removePlayer(r, old, player, owner);
			case ZoneEdit.BroadcastGroup(String z, Optional<String> group) -> {
				if (group.filter(ZoneEdits::badName).isPresent()) {
					yield rejected("bad name");
				}
				yield put(r, with(old).settings(old.settings().withBroadcastGroup(group.map(String::strip))));
			}
			case ZoneEdit.AddCamera(String z, Camera camera) -> addCamera(r, old, camera);
			case ZoneEdit.RenameCamera(String z, String id, String name) -> {
				if (badName(name)) {
					yield rejected("bad name");
				}
				if (old.cameras().stream().noneMatch(c -> c.id().equals(id))) {
					yield rejected("no such camera");
				}
				yield put(r, with(old).cameras(old.cameras().stream()
						.map(c -> c.id().equals(id) ? new Camera(id, name.strip(), c.pos(), c.yaw(), c.pitch(), c.fov(), c.kind()) : c).toList()));
			}
			case ZoneEdit.ChangeCamera(String z, Camera camera) -> {
				if (old.cameras().stream().noneMatch(c -> c.id().equals(camera.id()))) {
					yield rejected("no such camera");
				}
				yield wrong(old, camera).orElseGet(() -> put(r, with(old).cameras(old.cameras().stream().map(c -> c.id().equals(camera.id()) ? named(camera.id(), camera) : c).toList())));
			}
			case ZoneEdit.RemoveCamera(String z, String id) -> {
				if (old.cameras().stream().noneMatch(c -> c.id().equals(id))) {
					yield rejected("no such camera");
				}
				yield put(r, with(old).cameras(old.cameras().stream().filter(c -> !c.id().equals(id)).toList())
						.areas(old.areas().stream().map(a -> new Area(a.id(), a.name(), a.boxes(),
								a.cameraIds().stream().filter(c -> !c.equals(id)).toList())).toList()));
			}
			case ZoneEdit.PutArea(String z, Area area) -> putArea(r, old, area);
			case ZoneEdit.RemoveArea(String z, String id) -> old.areas().stream().noneMatch(a -> a.id().equals(id)) ? rejected("no such area")
					// Another one may get its id.
					: put(r, with(old).areas(old.areas().stream().filter(a -> !a.id().equals(id)).toList()).settings(old.settings().withTimer(old.settings().timer().with(Optional.of(id), false))));
			case ZoneEdit.TimeRuns(String z, Optional<String> area, boolean on) -> area.isPresent() && old.areas().stream().noneMatch(a -> a.id().equals(area.get())) ? rejected("no such area")
					: put(r, with(old).settings(old.settings().withTimer(old.settings().timer().with(area, on))));
		};
	}

	private static Result createNamed(ZoneRegistry r, ServerConfig cfg, UUID by, String name, String dimension, Box3i box) {
		var made = create(r, cfg, by, freeId(name, r.all().stream().map(Zone::id).toList()), dimension, box);
		return made instanceof Result.Ok(Zone zone) ? put(r, with(zone).name(name)) : made;
	}

	private static Result removeBox(ZoneRegistry r, Zone old, Box3i box) {
		if (!old.boxes().contains(box)) {
			return rejected("no such box");
		}
		if (old.boxes().size() == 1) {
			return rejected("last box");
		}
		var boxes = old.boxes().stream().filter(b -> !b.equals(box)).toList();
		if (old.cameras().stream().anyMatch(c -> boxes.stream().noneMatch(b -> b.contains(c.pos())))) {
			return rejected("cameras in it");
		}
		return put(r, with(old).boxes(boxes));
	}

	private static Result addPlayer(ZoneRegistry r, Zone old, UUID player, boolean owner) {
		Set<UUID> now = owner ? old.owners() : old.viewers() instanceof Access.Listed(Set<UUID> players) ? players : null;
		if (now == null) {
			return rejected("open to all");
		}
		if (!now.contains(player) && now.size() >= MAX_PLAYERS) {
			return rejected("too many players");
		}
		var players = new HashSet<>(now);
		players.add(player);
		if (!owner) {
			return put(r, with(old).viewers(new Access.Listed(players)));
		}
		// An owner who could not view the zone could not edit it either.
		var viewers = old.viewers() instanceof Access.Listed(Set<UUID> listed) ? new Access.Listed(union(listed, player)) : old.viewers();
		return put(r, with(old).owners(players).viewers(viewers));
	}

	private static Result removePlayer(ZoneRegistry r, Zone old, UUID player, boolean owner) {
		if (owner) {
			if (!old.owners().contains(player)) {
				return rejected("no such player");
			}
			return old.owners().size() == 1 ? rejected("last owner") : put(r, with(old).owners(without(old.owners(), player)));
		}
		if (!(old.viewers() instanceof Access.Listed(Set<UUID> listed)) || !listed.contains(player)) {
			return rejected("no such player");
		}
		return old.owners().contains(player) ? rejected("is owner") : put(r, with(old).viewers(new Access.Listed(without(listed, player))));
	}

	private static Result addCamera(ZoneRegistry r, Zone old, Camera camera) {
		if (old.cameras().size() >= MAX_CAMERAS) {
			return rejected("too many cameras");
		}
		return wrong(old, camera).orElseGet(() -> put(r, with(old).cameras(plus(old.cameras(), named(freeId(camera.name(), old.cameras().stream().map(Camera::id).toList()), camera)))));
	}

	private static Camera named(String id, Camera c) {
		return new Camera(id, c.name().strip(), c.pos(), c.yaw(), c.pitch(), c.fov(), c.kind());
	}

	/** Why a zone cannot have this camera. */
	private static Optional<Result> wrong(Zone zone, Camera camera) {
		if (badName(camera.name())) {
			return Optional.of(rejected("bad name"));
		}
		boolean finite = Double.isFinite(camera.pos().x()) && Double.isFinite(camera.pos().y()) && Double.isFinite(camera.pos().z())
				&& Float.isFinite(camera.yaw()) && Float.isFinite(camera.pitch());
		if (!finite || Math.abs(camera.pitch()) > 90 || camera.fov() != null && !(camera.fov() >= MIN_FOV && camera.fov() <= MAX_FOV)) {
			return Optional.of(rejected("bad camera"));
		}
		return zone.contains(camera.pos()) ? Optional.empty() : Optional.of(rejected("outside the zone"));
	}

	private static Result putArea(ZoneRegistry r, Zone old, Area area) {
		if (badName(area.name())) {
			return rejected("bad name");
		}
		if (area.boxes().isEmpty() || area.boxes().size() > MAX_BOXES) {
			return rejected("bad boxes");
		}
		if (area.boxes().stream().anyMatch(a -> old.boxes().stream().noneMatch(a::intersects))) {
			return rejected("outside the zone");
		}
		var known = old.cameras().stream().map(Camera::id).collect(Collectors.toSet());
		if (!known.containsAll(area.cameraIds()) || Set.copyOf(area.cameraIds()).size() != area.cameraIds().size()) {
			return rejected("no such camera");
		}
		var areas = new ArrayList<>(old.areas());
		for (int i = 0; i < areas.size(); i++) {
			if (areas.get(i).id().equals(area.id())) {
				areas.set(i, new Area(area.id(), area.name().strip(), area.boxes(), area.cameraIds()));
				return put(r, with(old).areas(areas));
			}
		}
		if (areas.size() >= MAX_AREAS) {
			return rejected("too many areas");
		}
		areas.add(new Area(freeId(area.name(), areas.stream().map(Area::id).toList()), area.name().strip(), area.boxes(), area.cameraIds()));
		return put(r, with(old).areas(areas));
	}

	private static boolean badName(String name) {
		String clean = name.strip();
		return clean.isEmpty() || clean.length() > MAX_NAME || clean.chars().anyMatch(c -> Character.isISOControl(c) || c == '\u00a7');
	}

	private static String freeId(String name, List<String> taken) {
		String base = idFrom(name);
		String id = base;
		for (int n = 2; taken.contains(id); n++) {
			String end = "_" + n;
			id = base.substring(0, Math.min(base.length(), MAX_NAME - end.length())) + end;
		}
		return id;
	}

	private static <T> List<T> plus(List<T> list, T one) {
		var all = new ArrayList<>(list);
		all.add(one);
		return all;
	}

	private static Set<UUID> union(Set<UUID> players, UUID one) {
		var all = new HashSet<>(players);
		all.add(one);
		return all;
	}

	private static Set<UUID> without(Set<UUID> players, UUID one) {
		var rest = new HashSet<>(players);
		rest.remove(one);
		return rest;
	}

	private static Changed with(Zone zone) {
		return new Changed(zone);
	}

	/** A zone with some of its parts replaced. */
	private static final class Changed {
		private final Zone old;
		private String name;
		private List<Box3i> boxes;
		private Set<UUID> owners;
		private Access viewers;
		private List<Area> areas;
		private List<Camera> cameras;
		private ZoneSettings settings;

		Changed(Zone zone) {
			old = zone;
			name = zone.name();
			boxes = zone.boxes();
			owners = zone.owners();
			viewers = zone.viewers();
			areas = zone.areas();
			cameras = zone.cameras();
			settings = zone.settings();
		}

		Changed name(String now) {
			name = now;
			return this;
		}

		Changed boxes(List<Box3i> now) {
			boxes = now;
			return this;
		}

		Changed owners(Set<UUID> now) {
			owners = now;
			return this;
		}

		Changed viewers(Access now) {
			viewers = now;
			return this;
		}

		Changed areas(List<Area> now) {
			areas = now;
			return this;
		}

		Changed cameras(List<Camera> now) {
			cameras = now;
			return this;
		}

		Changed settings(ZoneSettings now) {
			settings = now;
			return this;
		}

		Zone build() {
			return new Zone(old.id(), name, old.dimension(), boxes, owners, viewers, areas, cameras, settings);
		}
	}

	private static Result put(ZoneRegistry r, Changed changed) {
		return put(r, changed.build());
	}

	private static Result sizeThenPut(ZoneRegistry r, ServerConfig cfg, Zone zone) {
		if (ChunkPlanner.coveringSquareChunks(zone.boxes()) > cfg.maxZoneChunks()) {
			return rejected("too large");
		}
		return put(r, zone);
	}

	private static Result put(ZoneRegistry r, Zone zone) {
		try {
			r.put(zone);
		} catch (ZoneOverlapException e) {
			return rejected("overlaps " + e.otherZoneId());
		}
		return new Result.Ok(zone);
	}

	private static Result rejected(String reason) {
		return new Result.Rejected(reason);
	}
}
