package ghostcam.core.rules;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneSettings;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PermissionsTest {
	static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
	static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

	static Zone zone(Access viewers) {
		return new Zone("z", "z", "minecraft:overworld", List.of(Box3i.of(0, 0, 0, 9, 9, 9)), Set.of(A), viewers,
				List.of(), List.of(), ZoneSettings.defaults());
	}

	static ServerConfig config(Access useGhost) {
		var d = ServerConfig.defaults();
		return new ServerConfig(d.enabled(), d.createZones(), useGhost, d.maxZoneChunks(), d.wholeZoneMaxChunks(), d.maxGhostViewers());
	}

	@Test
	void defaultsMatchSpec() {
		var d = ServerConfig.defaults();
		assertTrue(d.enabled());
		assertEquals(new Access.Everyone(), d.createZones());
		assertEquals(new Access.Everyone(), d.useGhost());
		assertEquals(16384, d.maxZoneChunks());
		assertEquals(4096, d.wholeZoneMaxChunks());
		assertEquals(3, d.maxGhostViewers());
	}

	@Test
	void ownerCanEditNonOwnerCannot() {
		var z = zone(new Access.Everyone());
		assertTrue(Permissions.canEdit(A, z));
		assertFalse(Permissions.canEdit(B, z));
	}

	@Test
	void canViewNeedsBothConfigAndZone() {
		var onlyA = new Access.Listed(Set.of(A));
		assertFalse(Permissions.canView(B, zone(new Access.Everyone()), config(onlyA)));
		assertTrue(Permissions.canView(A, zone(new Access.Everyone()), config(onlyA)));
		assertFalse(Permissions.canView(B, zone(onlyA), config(new Access.Everyone())));
		assertTrue(Permissions.canView(A, zone(onlyA), config(new Access.Everyone())));
	}

	@Test
	void canCreateZoneFollowsConfig() {
		var d = ServerConfig.defaults();
		var onlyA = new ServerConfig(true, new Access.Listed(Set.of(A)), d.useGhost(), d.maxZoneChunks(), d.wholeZoneMaxChunks(), d.maxGhostViewers());
		assertTrue(Permissions.canCreateZone(B, d));
		assertTrue(Permissions.canCreateZone(A, onlyA));
		assertFalse(Permissions.canCreateZone(B, onlyA));
	}
}
