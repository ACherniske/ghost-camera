package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.camera.Flight.Input;
import ghostcam.core.geom.Pos;
import org.junit.jupiter.api.Test;

class FlightTest {
	private static final Input NONE = new Input(0, 0, 0, false);
	private static final Input FORWARD = new Input(1, 0, 0, false);

	private final Flight flight = new Flight();

	/** Flies one second from the origin in {@code steps} equal frames. */
	private Pos fly(Input in, float yaw, float pitch, int steps) {
		var pos = new Pos(0, 0, 0);
		for (int i = 0; i < steps; i++) {
			pos = flight.step(new CameraPose(pos, yaw, pitch), in, 1.0 / steps);
		}
		return pos;
	}

	/** Distance covered in the next second, once at full speed. */
	private double speedOf(Input in) {
		fly(in, 0, 0, 60);
		var p = fly(in, 0, 0, 60);
		return Math.sqrt(p.x() * p.x() + p.y() * p.y() + p.z() * p.z());
	}

	@Test
	void reachesFullSpeed() {
		fly(FORWARD, 0, 0, 60);
		var next = flight.step(new CameraPose(new Pos(0, 0, 0), 0, 0), FORWARD, 0.01);
		assertEquals(10, next.z() / 0.01, 0.1);
	}

	@Test
	void frameRateDoesNotChangeDistance() {
		double slow = fly(FORWARD, 0, 0, 20).z();
		flight.stop();
		double smooth = fly(FORWARD, 0, 0, 240).z();
		assertTrue(smooth > 8, "covered " + smooth);
		assertEquals(smooth, slow, smooth * 0.02);
	}

	@Test
	void everyAxisEasesAlike() {
		double forward = fly(FORWARD, 0, 0, 60).z();
		flight.stop();
		assertEquals(forward, fly(new Input(0, 1, 0, false), 0, 0, 60).x(), 1e-9);
		flight.stop();
		assertEquals(forward, fly(new Input(0, 0, 1, false), 0, 0, 60).y(), 1e-9);
	}

	@Test
	void lookingDownStillFliesLevel() {
		var p = fly(FORWARD, 0, 90, 60);
		assertEquals(0, p.y(), 1e-9);
		assertTrue(p.z() > 8, "covered " + p.z());
	}

	@Test
	void directionsFollowYaw() {
		var west = fly(FORWARD, 90, 0, 60);
		assertTrue(west.x() < -8, "forward at yaw 90 is -x, was " + west);
		assertEquals(0, west.z(), 1e-9);
		flight.stop();
		var left = fly(new Input(0, 1, 0, false), 0, 0, 60);
		assertTrue(left.x() > 8, "left at yaw 0 is +x, was " + left);
		flight.stop();
		assertTrue(fly(new Input(0, 0, 1, false), 0, 0, 60).y() > 8);
	}

	@Test
	void diagonalIsNotFaster() {
		assertEquals(10, speedOf(new Input(1, 1, 1, false)), 0.1);
	}

	@Test
	void fastIsThreeTimesTheSpeed() {
		assertEquals(30, speedOf(new Input(1, 0, 0, true)), 0.3);
	}

	@Test
	void speedStaysInLimits() {
		assertEquals(10, flight.speed());
		flight.changeSpeed(1);
		assertEquals(12, flight.speed(), 1e-9);
		flight.changeSpeed(100);
		assertEquals(100, flight.speed());
		flight.changeSpeed(-100);
		assertEquals(1, flight.speed());
	}

	@Test
	void newStartSpeedCountsAtOnce() {
		flight.setStartSpeed(20);
		assertEquals(20, flight.speed());
		flight.changeSpeed(1);
		// Another setting was changed, not this one.
		flight.setStartSpeed(20);
		assertEquals(24, flight.speed(), 1e-9);
		flight.setStartSpeed(5);
		assertEquals(5, flight.speed());
	}

	@Test
	void smoothingSetsHowSoftlyItStarts() {
		double normal = fly(FORWARD, 0, 0, 60).z();
		flight.stop();
		flight.setSmoothing(2);
		// The distance lost while speeding up.
		assertEquals(2 * (10 - normal), 10 - fly(FORWARD, 0, 0, 60).z(), 0.02);
	}

	@Test
	void withoutSmoothingItMovesAtOnce() {
		flight.setSmoothing(0);
		assertEquals(new Pos(0, 0, 0), flight.step(new CameraPose(new Pos(0, 0, 0), 0, 0), FORWARD, 0));
		assertEquals(10, fly(FORWARD, 0, 0, 60).z(), 1e-9);
		assertEquals(new Pos(0, 0, 0), fly(NONE, 0, 0, 60));
	}

	@Test
	void stopClearsVelocity() {
		fly(FORWARD, 0, 0, 60);
		assertTrue(fly(NONE, 0, 0, 60).z() > 0.5, "coasts to a halt without stop()");
		fly(new Input(1, 1, 1, false), 0, 0, 60);
		flight.stop();
		assertEquals(new Pos(0, 0, 0), fly(NONE, 0, 0, 60));
	}
}
