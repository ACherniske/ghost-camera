package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AlarmTest {
	private final Alarm alarm = new Alarm();

	private double after(double seconds, boolean low) {
		double shown = 0;
		for (int i = 0; i < seconds * 20; i++) {
			shown = alarm.step(low, 0.05);
		}
		return shown;
	}

	@Test
	void aHitThatLeavesLittleFlashesAndFadesToAGlow() {
		assertEquals(0, after(2, false));
		alarm.hit();
		assertTrue(after(0.3, true) > 0.8, "a flash");
		assertTrue(after(3, true) < 0.3, "soon only a glow");
		double glow = after(60, true);
		assertTrue(glow > 0.05 && glow < 0.25, "which stays, was " + glow);
		alarm.hit();
		assertTrue(after(0.3, true) > 0.8, "each hit is seen");
		assertEquals(0, after(6, false), 0.01, "well again");
	}

	@Test
	void aHitThatLeavesEnoughIsNone() {
		alarm.hit();
		assertEquals(0, after(0.3, false), 0.01);
	}

	@Test
	void itComesSoftly() {
		alarm.hit();
		double before = 0;
		for (int i = 0; i < 40; i++) {
			double now = alarm.step(true, 0.05);
			assertTrue(Math.abs(now - before) < 0.45, "from " + before + " to " + now);
			before = now;
		}
	}
}
