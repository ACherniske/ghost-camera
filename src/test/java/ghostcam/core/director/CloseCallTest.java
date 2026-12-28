package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CloseCallTest {
	private final CloseCall call = new CloseCall();

	@Test
	void aJumpOverLavaIsOneWhenSheLands() {
		assertFalse(call.tick(true, false, 5));
		assertFalse(call.tick(false, true, 6));
		assertTrue(call.over(), "in the middle of it");
		assertTrue(call.tick(true, false, 5));
		assertFalse(call.over());
		assertFalse(call.tick(true, false, 5), "only once");
	}

	@Test
	void aJumpOverTheFloorIsNone() {
		call.tick(true, false, 5);
		call.tick(false, false, 6);
		assertFalse(call.tick(true, false, 5));
	}

	@Test
	void whoFallsInHasNotMadeIt() {
		call.tick(true, false, 5);
		call.tick(false, true, 6);
		call.tick(false, true, 2);
		assertFalse(call.tick(true, false, -4));
	}
}
