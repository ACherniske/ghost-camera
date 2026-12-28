package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.director.Hazards.Block;
import ghostcam.core.director.Hazards.Kind;
import ghostcam.core.geom.Pos;
import org.junit.jupiter.api.Test;

/** She stands on a floor whose top is at 0 and goes to z+ (yaw 0). */
class HazardsTest {
	private static final Pos FEET = new Pos(0.5, 0, 0.5);

	private static Block floor(int y) {
		return y < 0 ? Block.SOLID : Block.FREE;
	}

	@Test
	void aPlainFloorIsNone() {
		assertNull(Hazards.ahead(FEET, 0, 8, (x, y, z) -> floor(y)));
	}

	@Test
	void lavaInTheFloorAheadIsOne() {
		var found = Hazards.ahead(FEET, 0, 8, (x, y, z) -> y == -1 && z >= 5 ? Block.LAVA : floor(y));
		assertNotNull(found);
		assertEquals(Kind.LAVA, found.kind());
		assertEquals(5, found.at().z(), 0.6);
		assertEquals(4.5, found.distance(), 0.6);
	}

	@Test
	void whatIsBehindHerOrFarAwayIsNone() {
		assertNull(Hazards.ahead(FEET, 180, 8, (x, y, z) -> y == -1 && z >= 5 ? Block.LAVA : floor(y)));
		assertNull(Hazards.ahead(FEET, 0, 4, (x, y, z) -> y == -1 && z >= 6 ? Block.LAVA : floor(y)));
	}

	@Test
	void fireAndSpikesRightBesideTheWayAreOnes() {
		assertEquals(Kind.FIRE, Hazards.ahead(FEET, 0, 8, (x, y, z) -> x == 1 && y == 0 && z == 4 ? Block.FIRE : floor(y)).kind());
		assertEquals(Kind.SPIKES, Hazards.ahead(FEET, 0, 8, (x, y, z) -> x == -1 && y == 0 && z == 4 ? Block.SPIKES : floor(y)).kind());
		assertNull(Hazards.ahead(FEET, 0, 8, (x, y, z) -> x == 3 && y == 0 && z == 4 ? Block.FIRE : floor(y)), "that is far beside it");
	}

	@Test
	void aWallHidesWhatIsBehindIt() {
		assertNull(Hazards.ahead(FEET, 0, 8, (x, y, z) -> z == 3 ? Block.SOLID : y == -1 && z >= 5 ? Block.LAVA : floor(y)));
	}

	@Test
	void aDeepHoleIsADropAndStairsAreNot() {
		var hole = Hazards.ahead(FEET, 0, 8, (x, y, z) -> z >= 4 && y > -9 ? Block.FREE : floor(y));
		assertNotNull(hole);
		assertEquals(Kind.DROP, hole.kind());
		assertNull(Hazards.ahead(FEET, 0, 8, (x, y, z) -> y < -Math.max(0, z) ? Block.SOLID : Block.FREE), "stairs down");
		assertNull(Hazards.ahead(FEET, 0, 8, (x, y, z) -> z >= 4 && y > -4 ? Block.FREE : floor(y)), "one jumps down three blocks");
	}

	@Test
	void theWayGoesUpAStepToo() {
		assertEquals(Kind.MAGMA, Hazards.ahead(FEET, 0, 8, (x, y, z) -> z >= 3 ? y == 0 && z == 6 ? Block.MAGMA : y <= 0 ? Block.SOLID : Block.FREE : floor(y)).kind());
	}

	@Test
	void sheIsOverLavaOrAHole() {
		Hazards.Ground ground = (x, y, z) -> z >= 2 && z < 5 ? y == -2 ? Block.LAVA : y < -2 ? Block.SOLID : Block.FREE : floor(y);
		assertTrue(Hazards.over(new Pos(0.5, 1, 3.5), ground));
		assertFalse(Hazards.over(new Pos(0.5, 1, 0.5), ground));
		assertTrue(Hazards.over(new Pos(0.5, 1, 3.5), (x, y, z) -> z >= 2 && y > -9 ? Block.FREE : floor(y)));
	}
}
