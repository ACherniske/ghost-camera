package ghostcam.core.rules;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.GhostSessionPolicy.Decision;
import ghostcam.core.rules.GhostSessionPolicy.Decision.Deny;
import ghostcam.core.rules.GhostSessionPolicy.Decision.Grant;
import ghostcam.core.rules.GhostSessionPolicy.GhostRequest;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneRegistry;
import ghostcam.core.zone.ZoneSettings;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GhostSessionPolicyTest {
	static final String OW = "minecraft:overworld";
	static final UUID VIEWER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
	static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000000b");

	ZoneRegistry zones;
	final ServerConfig cfg = ServerConfig.defaults();

	@BeforeEach
	void setUp() throws Exception {
		zones = new ZoneRegistry();
		zones.put(zone("A", Box3i.of(0, 0, 0, 9, 9, 9)));
		zones.put(zone("B", Box3i.of(13, 0, 0, 22, 9, 9)));
	}

	static Zone zone(String id, Box3i box) {
		return new Zone(id, id, OW, List.of(box), Set.of(OTHER), new Access.Everyone(), List.of(), List.of(),
				ZoneSettings.defaults());
	}

	static GhostRequest at(double x, double y, double z) {
		return new GhostRequest(VIEWER, OW, new Pos(x, y, z), OW);
	}

	Decision eval(GhostRequest r, Optional<String> current, ServerConfig c, int others) {
		return GhostSessionPolicy.evaluate(r, current, zones, c, others);
	}

	@Test
	void grantsInsidePermittedZone() {
		assertEquals(new Grant("A"), eval(at(5, 5, 5), Optional.empty(), cfg, 0));
	}

	@Test
	void deniesWhenDisabled() {
		var off = new ServerConfig(false, cfg.createZones(), cfg.useGhost(), cfg.maxZoneChunks(), cfg.wholeZoneMaxChunks(), cfg.maxGhostViewers());
		assertEquals(new Deny("disabled"), eval(at(5, 5, 5), Optional.empty(), off, 0));
	}

	@Test
	void deniesNonFinitePosition() {
		assertEquals(new Deny("invalid position"), eval(at(Double.NaN, 5, 5), Optional.empty(), cfg, 0));
		assertEquals(new Deny("invalid position"), eval(at(5, Double.POSITIVE_INFINITY, 5), Optional.of("A"), cfg, 0));
	}

	@Test
	void deniesDifferentDimension() {
		var r = new GhostRequest(VIEWER, OW, new Pos(5, 5, 5), "minecraft:the_nether");
		assertEquals(new Deny("different dimension"), eval(r, Optional.empty(), cfg, 0));
	}

	@Test
	void deniesOutsideAnyZone() {
		assertEquals(new Deny("outside zone"), eval(at(50, 5, 5), Optional.empty(), cfg, 0));
	}

	@Test
	void deniesNotPermitted() {
		var onlyOther = new ServerConfig(true, cfg.createZones(), new Access.Listed(Set.of(OTHER)), cfg.maxZoneChunks(), cfg.wholeZoneMaxChunks(), cfg.maxGhostViewers());
		assertEquals(new Deny("not permitted"), eval(at(5, 5, 5), Optional.empty(), onlyOther, 0));
	}

	@Test
	void deniesNewViewerAtLimit() {
		assertEquals(new Deny("viewer limit"), eval(at(5, 5, 5), Optional.empty(), cfg, 3));
	}

	@Test
	void activeViewerNotKickedByLimit() {
		assertEquals(new Grant("A"), eval(at(5, 5, 5), Optional.of("A"), cfg, 3));
	}

	@Test
	void staysGrantedWithinExitMargin() {
		assertEquals(new Grant("A"), eval(at(11.5, 5, 5), Optional.of("A"), cfg, 0));
	}

	@Test
	void revokesBeyondExitMargin() {
		assertEquals(new Deny("outside zone"), eval(at(12.5, 5, 5), Optional.of("A"), cfg, 0));
	}

	@Test
	void switchesToAdjacentZone() {
		assertEquals(new Grant("B"), eval(at(13.5, 5, 5), Optional.of("A"), cfg, 0));
	}

	@Test
	void marginOnlyAppliesToCurrentZone() {
		assertEquals(new Deny("outside zone"), eval(at(11.5, 5, 5), Optional.empty(), cfg, 0));
	}
}
