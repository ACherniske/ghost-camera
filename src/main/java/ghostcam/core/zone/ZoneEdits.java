package ghostcam.core.zone;

import ghostcam.core.geom.Box3i;
import ghostcam.core.rules.Permissions;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.view.ChunkPlanner;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Validated zone edits. Each builds the changed zone first, then checks permission, id, size and
 * overlap in that order; the registry changes only when every check passes. Nothing is created or
 * grown while the config is off: a broken config file must not open what an admin restricted.
 */
public final class ZoneEdits {
	private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");

	/** Every box is walked again at each grant, so a zone may not collect them without end. */
	public static final int MAX_BOXES = 64;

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

	private static Result sizeThenPut(ZoneRegistry r, ServerConfig cfg, Zone zone) {
		if (ChunkPlanner.coveringSquareChunks(zone.boxes()) > cfg.maxZoneChunks()) {
			return rejected("too large");
		}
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
