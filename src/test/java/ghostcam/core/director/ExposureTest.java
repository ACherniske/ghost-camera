package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExposureTest {
	private final Exposure exposure = new Exposure();

	private double after(int ticks, int light, double strength) {
		for (int i = 0; i < ticks; i++) {
			exposure.tick(light, strength);
		}
		return exposure.lift();
	}

	@Test
	void theDarkIsLiftedAndTheLightIsNot() {
		double dark = after(200, 0, 1);
		double dim = after(200, 5, 1);
		assertTrue(dark > dim && dim > 0, dark + " and " + dim);
		assertEquals(0, after(200, 14, 1), 1e-4);
		assertEquals(0, after(200, 15, 1), 1e-4);
	}

	@Test
	void itIsAsStrongAsItIsSet() {
		double full = after(200, 0, 1);
		assertEquals(full / 2, after(200, 0, 0.5), 1e-4);
		assertEquals(0, after(200, 0, 0), 1e-4);
	}

	@Test
	void itNeverFlickers() {
		double most = 0;
		double before = 0;
		for (int i = 0; i < 100; i++) {
			double now = after(1, i % 10 < 5 ? 0 : 15, 1);
			most = Math.max(most, Math.abs(now - before));
			before = now;
		}
		assertTrue(most < 0.021, "a step of " + most);
	}
}
