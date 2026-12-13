package ghostcam.core.zone;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ZoneRegistryTest {
	static final String OVERWORLD = "minecraft:overworld";

	static Zone zone(String id, String dim, Box3i box) {
		return new Zone(id, id, dim, List.of(box), Set.of(UUID.randomUUID()), new Access.Everyone(),
				List.of(), List.of(), ZoneSettings.defaults());
	}

	@Test
	void putThenZoneAtFindsIt() throws Exception {
		var r = new ZoneRegistry();
		r.put(zone("a", OVERWORLD, Box3i.of(0, 0, 0, 9, 9, 9)));
		assertEquals("a", r.zoneAt(OVERWORLD, new Pos(5, 5, 5)).orElseThrow().id());
		assertTrue(r.zoneAt(OVERWORLD, new Pos(50, 5, 5)).isEmpty());
	}

	@Test
	void zoneAtRespectsDimension() throws Exception {
		var r = new ZoneRegistry();
		r.put(zone("a", OVERWORLD, Box3i.of(0, 0, 0, 9, 9, 9)));
		assertTrue(r.zoneAt("minecraft:the_nether", new Pos(5, 5, 5)).isEmpty());
	}

	@Test
	void rejectsOverlapWithOtherZone() throws Exception {
		var r = new ZoneRegistry();
		r.put(zone("a", OVERWORLD, Box3i.of(0, 0, 0, 9, 9, 9)));
		assertThrows(ZoneOverlapException.class, () -> r.put(zone("b", OVERWORLD, Box3i.of(9, 9, 9, 20, 20, 20))));
		assertTrue(r.get("b").isEmpty());
	}

	@Test
	void allowsOverlapAcrossDimensions() throws Exception {
		var r = new ZoneRegistry();
		r.put(zone("a", OVERWORLD, Box3i.of(0, 0, 0, 9, 9, 9)));
		r.put(zone("b", "minecraft:the_nether", Box3i.of(0, 0, 0, 9, 9, 9)));
		assertEquals(2, r.all().size());
	}

	@Test
	void putSameIdReplaces() throws Exception {
		var r = new ZoneRegistry();
		r.put(zone("a", OVERWORLD, Box3i.of(0, 0, 0, 9, 9, 9)));
		r.put(zone("a", OVERWORLD, Box3i.of(0, 0, 0, 3, 3, 3)));
		assertEquals(1, r.all().size());
		assertTrue(r.zoneAt(OVERWORLD, new Pos(8, 8, 8)).isEmpty());
	}

	@Test
	void removeDeletes() throws Exception {
		var r = new ZoneRegistry();
		r.put(zone("a", OVERWORLD, Box3i.of(0, 0, 0, 9, 9, 9)));
		r.remove("a");
		assertTrue(r.get("a").isEmpty());
		assertTrue(r.zoneAt(OVERWORLD, new Pos(5, 5, 5)).isEmpty());
	}
}
