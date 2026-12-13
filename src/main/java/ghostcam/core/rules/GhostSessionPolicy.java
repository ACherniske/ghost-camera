package ghostcam.core.rules;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneRegistry;
import java.util.Optional;
import java.util.UUID;

/** Decides whether a viewer's ghost camera may be active, and in which zone. */
public final class GhostSessionPolicy {
	/** How far (blocks) the camera may drift outside its current zone before ghost view ends. */
	public static final double EXIT_MARGIN = 2.0;

	public record GhostRequest(UUID player, String cameraDimension, Pos cameraPos, String bodyDimension) {
	}

	public sealed interface Decision {
		record Grant(String zoneId) implements Decision {
		}

		record Deny(String reason) implements Decision {
		}
	}

	private GhostSessionPolicy() {
	}

	/**
	 * @param currentZoneId      the zone this viewer is already ghost-viewing, if any
	 * @param otherActiveViewers active ghost viewers other than this one
	 */
	public static Decision evaluate(GhostRequest r, Optional<String> currentZoneId, ZoneRegistry zones,
			ServerConfig cfg, int otherActiveViewers) {
		if (!cfg.enabled()) {
			return new Decision.Deny("disabled");
		}
		if (!r.cameraPos().isFinite()) {
			return new Decision.Deny("invalid position");
		}
		if (!r.cameraDimension().equals(r.bodyDimension())) {
			return new Decision.Deny("different dimension");
		}
		Optional<Zone> zone = currentZoneId.flatMap(zones::get)
				.filter(z -> z.dimension().equals(r.cameraDimension()) && withinMargin(z, r.cameraPos()))
				.or(() -> zones.zoneAt(r.cameraDimension(), r.cameraPos()));
		if (zone.isEmpty()) {
			return new Decision.Deny("outside zone");
		}
		if (!Permissions.canView(r.player(), zone.get(), cfg)) {
			return new Decision.Deny("not permitted");
		}
		if (currentZoneId.isEmpty() && otherActiveViewers >= cfg.maxGhostViewers()) {
			return new Decision.Deny("viewer limit");
		}
		return new Decision.Grant(zone.get().id());
	}

	private static boolean withinMargin(Zone z, Pos p) {
		for (Box3i b : z.boxes()) {
			if (b.containsWithMargin(p, EXIT_MARGIN)) {
				return true;
			}
		}
		return false;
	}
}
