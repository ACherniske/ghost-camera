package ghostcam.core.rules;

import ghostcam.core.zone.Zone;
import java.util.UUID;

public final class Permissions {
	private Permissions() {
	}

	public static boolean canCreateZone(UUID player, ServerConfig config) {
		return config.createZones().allows(player);
	}

	public static boolean canEdit(UUID player, Zone zone) {
		return zone.owners().contains(player);
	}

	public static boolean canView(UUID player, Zone zone, ServerConfig config) {
		return config.useGhost().allows(player) && zone.viewers().allows(player);
	}
}
