package ghostcam.core.rules;

import ghostcam.core.zone.Access;

/**
 * Server-wide settings.
 *
 * @param enabled            kill switch: false turns off all ghost viewing
 * @param maxZoneChunks      hard limit on a zone's size when it is created
 * @param wholeZoneMaxChunks zones larger than this use streaming mode instead of whole-zone mode
 */
public record ServerConfig(boolean enabled, Access createZones, Access useGhost, int maxZoneChunks,
		int wholeZoneMaxChunks, int maxGhostViewers) {
	public static ServerConfig defaults() {
		return new ServerConfig(true, new Access.Everyone(), new Access.Everyone(), 16384, 4096, 3);
	}
}
