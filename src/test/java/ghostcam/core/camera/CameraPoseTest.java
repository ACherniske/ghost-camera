package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Pos;
import org.junit.jupiter.api.Test;

class CameraPoseTest {
	@Test
	void pitchIsClamped() {
		var p = new Pos(0, 0, 0);
		assertEquals(90f, new CameraPose(p, 0, 120).pitch());
		assertEquals(-90f, new CameraPose(p, 0, -120).pitch());
		assertEquals(45f, new CameraPose(p, 0, 45).pitch());
	}
}
