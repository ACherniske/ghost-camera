package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.function.DoubleUnaryOperator;
import org.junit.jupiter.api.Test;

class HesitationTest {
	/** How often she hesitates in ten seconds in which she goes like this along z. */
	private static int times(DoubleUnaryOperator speed) {
		var hesitation = new Hesitation();
		int times = 0;
		for (int i = 0; i < 200; i++) {
			times += hesitation.tick(0, speed.applyAsDouble(i / 20.0), i / 20.0) ? 1 : 0;
		}
		return times;
	}

	@Test
	void whoStopsAllAtOnceHesitates() {
		assertEquals(1, times(t -> t < 4 ? 5 : 0));
	}

	@Test
	void whoTurnsBackHesitates() {
		assertEquals(1, times(t -> t < 4 ? 5 : -5));
	}

	@Test
	void whoGoesOnOrStandsOrOnlyPausesForAMomentDoesNot() {
		assertEquals(0, times(t -> 5));
		assertEquals(0, times(t -> 0));
		assertEquals(0, times(t -> t > 4 && t < 4.2 ? 0 : 5));
	}

	@Test
	void whoOnlyTookAStepDoesNot() {
		assertEquals(0, times(t -> t > 4 && t < 4.5 ? 4 : 0));
	}
}
