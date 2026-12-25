package ghostcam.client.camera;

import ghostcam.core.camera.Flight;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;

/** The player's movement keys, read as flying. */
final class CameraInput {
	private CameraInput() {
	}

	static Flight.Input read(Options options) {
		return new Flight.Input(
				axis(options.keyUp, options.keyDown),
				axis(options.keyLeft, options.keyRight),
				axis(options.keyJump, options.keyShift),
				options.keySprint.isDown());
	}

	private static double axis(KeyMapping positive, KeyMapping negative) {
		return (positive.isDown() ? 1 : 0) - (negative.isDown() ? 1 : 0);
	}
}
