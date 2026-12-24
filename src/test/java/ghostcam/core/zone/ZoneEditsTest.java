package ghostcam.core.zone;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.rules.ServerConfig;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ZoneEditsTest {
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
	private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
	private static final String OW = "minecraft:overworld";
	private static final Box3i SMALL = Box3i.of(0, 0, 0, 15, 80, 15);

	private final ZoneRegistry registry = new ZoneRegistry();

	private static ServerConfig cfg(Access createZones, int maxZoneChunks) {
		var d = ServerConfig.defaults();
		return new ServerConfig(d.enabled(), createZones, d.useGhost(), maxZoneChunks, d.wholeZoneMaxChunks(), d.maxGhostViewers());
	}

	private static final ServerConfig CFG = ServerConfig.defaults();

	private static String rejection(ZoneEdits.Result r) {
		return assertInstanceOf(ZoneEdits.Result.Rejected.class, r).reason();
	}

	private Zone created(String id, Box3i box) {
		return assertInstanceOf(ZoneEdits.Result.Ok.class, ZoneEdits.create(registry, CFG, A, id, OW, box)).zone();
	}

	@Test
	void createAddsZoneOwnedByCreator() {
		Zone z = created("do3", SMALL);
		assertEquals(new Zone("do3", "do3", OW, List.of(SMALL), Set.of(A), new Access.Everyone(), List.of(), List.of(),
				ZoneSettings.defaults()), z);
		assertEquals(z, registry.get("do3").orElseThrow());
	}

	@Test
	void createRejectsWhenConfigForbids() {
		var r = ZoneEdits.create(registry, cfg(new Access.Listed(Set.of()), 16384), A, "do3", OW, SMALL);
		assertEquals("not permitted", rejection(r));
		assertTrue(registry.all().isEmpty());
	}

	@Test
	void createRejectsBadId() {
		for (String id : List.of("Bad Id", "", "a".repeat(33))) {
			assertEquals("bad id", rejection(ZoneEdits.create(registry, CFG, A, id, OW, SMALL)), id);
		}
		assertTrue(registry.all().isEmpty());
	}

	@Test
	void createRejectsTakenId() {
		created("a", SMALL);
		assertEquals("id taken", rejection(ZoneEdits.create(registry, CFG, B, "a", OW, Box3i.of(500, 0, 500, 510, 10, 510))));
	}

	@Test
	void createRejectsOverlap() {
		created("a", SMALL);
		assertEquals("overlaps a", rejection(ZoneEdits.create(registry, CFG, B, "b", OW, Box3i.of(10, 10, 10, 30, 30, 30))));
		assertEquals(List.of("a"), registry.all().stream().map(Zone::id).toList());
	}

	@Test
	void createRejectsTooLarge() {
		var r = ZoneEdits.create(registry, cfg(new Access.Everyone(), 100), A, "big", OW, Box3i.of(0, 0, 0, 159, 80, 159));
		assertEquals("too large", rejection(r));
		assertTrue(registry.all().isEmpty());
	}

	@Test
	void addBoxRejectsNonOwner() {
		created("a", SMALL);
		assertEquals("not permitted", rejection(ZoneEdits.addBox(registry, CFG, B, "a", Box3i.of(16, 0, 0, 31, 80, 15))));
		assertEquals(List.of(SMALL), registry.get("a").orElseThrow().boxes());
	}

	/** Every box costs time at each grant, even one that adds nothing. */
	@Test
	void addBoxRejectsMoreThan64Boxes() {
		created("a", SMALL);
		for (int i = 2; i <= 64; i++) {
			assertInstanceOf(ZoneEdits.Result.Ok.class, ZoneEdits.addBox(registry, CFG, A, "a", SMALL), "box " + i);
		}
		assertEquals("too many boxes", rejection(ZoneEdits.addBox(registry, CFG, A, "a", SMALL)));
		assertEquals(64, registry.get("a").orElseThrow().boxes().size());
	}

	@Test
	void addBoxRejectsWhenNewShapeTooLarge() {
		var small = cfg(new Access.Everyone(), 100);
		assertInstanceOf(ZoneEdits.Result.Ok.class, ZoneEdits.create(registry, small, A, "a", OW, SMALL));
		var r = ZoneEdits.addBox(registry, small, A, "a", Box3i.of(1000, 0, 1000, 1015, 80, 1015));
		assertEquals("too large", rejection(r));
		assertEquals(List.of(SMALL), registry.get("a").orElseThrow().boxes());
	}

	/** Also what a broken config file gives: it must not open zone creation an admin had restricted. */
	@Test
	void createAndAddBoxRejectedWhileDisabled() {
		created("a", SMALL);
		var d = ServerConfig.defaults();
		var off = new ServerConfig(false, d.createZones(), d.useGhost(), d.maxZoneChunks(), d.wholeZoneMaxChunks(), d.maxGhostViewers());
		assertEquals("disabled", rejection(ZoneEdits.create(registry, off, A, "b", OW, Box3i.of(500, 0, 500, 510, 10, 510))));
		assertEquals("disabled", rejection(ZoneEdits.addBox(registry, off, A, "a", Box3i.of(16, 0, 0, 31, 80, 15))));
		assertEquals(List.of(SMALL), registry.get("a").orElseThrow().boxes());
		assertEquals(1, registry.all().size());
	}

	@Test
	void removeAnyNeedsNoOwner() {
		Zone z = created("a", SMALL);
		assertEquals("no such zone", rejection(ZoneEdits.removeAny(registry, "b")));
		assertEquals(z, assertInstanceOf(ZoneEdits.Result.Ok.class, ZoneEdits.removeAny(registry, "a")).zone());
		assertTrue(registry.all().isEmpty());
	}

	@Test
	void removeRejectsNonOwner() {
		created("a", SMALL);
		assertEquals("not permitted", rejection(ZoneEdits.remove(registry, B, "a")));
		assertTrue(registry.get("a").isPresent());
	}

	@Test
	void removeReturnsRemovedZone() {
		Zone z = created("a", SMALL);
		assertEquals(z, assertInstanceOf(ZoneEdits.Result.Ok.class, ZoneEdits.remove(registry, A, "a")).zone());
		assertTrue(registry.get("a").isEmpty());
		assertEquals("no such zone", rejection(ZoneEdits.remove(registry, A, "a")));
	}

	@Test
	void addBoxRejectsUnknownZone() {
		assertEquals("no such zone", rejection(ZoneEdits.addBox(registry, CFG, A, "nope", SMALL)));
	}

	@Test
	void addBoxRejectsOverlapAndKeepsZone() {
		created("a", SMALL);
		created("b", Box3i.of(100, 0, 0, 115, 80, 15));
		assertEquals("overlaps b", rejection(ZoneEdits.addBox(registry, CFG, A, "a", Box3i.of(16, 0, 0, 105, 80, 15))));
		assertEquals(List.of(SMALL), registry.get("a").orElseThrow().boxes());
	}
}
