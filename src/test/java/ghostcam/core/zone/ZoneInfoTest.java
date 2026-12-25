package ghostcam.core.zone;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.List;
import org.junit.jupiter.api.Test;

class ZoneInfoTest {
	@Test
	void containsPointsOfEveryBox() {
		var zone = new ZoneInfo("a", "A", "minecraft:overworld", List.of(new Box3i(0, 0, 0, 9, 9, 9), new Box3i(20, 0, 0, 29, 9, 9)));
		assertTrue(zone.contains(new Pos(9.9, 5, 5)));
		assertTrue(zone.contains(new Pos(20, 5, 5)));
		assertFalse(zone.contains(new Pos(15, 5, 5)));
	}
}
