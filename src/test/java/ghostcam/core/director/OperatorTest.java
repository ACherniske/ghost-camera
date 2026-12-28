package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.director.Operator.Look;
import ghostcam.core.director.Operator.View;
import ghostcam.core.director.Shot.Kind;
import org.junit.jupiter.api.Test;

class OperatorTest {
	private static final double FRAME = 1 / 60.0;
	private final Operator operator = new Operator();

	private static Shot shot(Kind kind) {
		return new Shot(kind, 0, 0, 4, 1, 0, 6);
	}

	private static View view(double heading, double speed, boolean danger, double mob, double part) {
		return new View(0, 70, heading, speed, danger, mob, part);
	}

	private Look film(Shot shot, View view, double seconds, double motion) {
		Look look = Look.NONE;
		for (int i = 0; i < Math.round(seconds / FRAME); i++) {
			look = operator.frame(shot, view, FRAME, motion);
		}
		return look;
	}

	@Test
	void someonesEyesAreLeftAlone() {
		operator.jolt(1);
		assertEquals(Look.NONE, film(shot(Kind.FIRST_PERSON), view(90, 5, true, 20, 0.3), 1, 1));
		assertEquals(Look.NONE, film(shot(Kind.HUNTER), view(90, 5, true, 20, 0.3), 1, 1));
	}

	@Test
	void runnerHasRoomAhead() {
		Shot side = shot(Kind.SIDE);
		assertEquals(11.2, film(side, view(90, 5, false, Double.NaN, 0.3), 1, 0).yaw(), 0.01);
		assertEquals(-11.2, film(side, view(-90, 5, false, Double.NaN, 0.3), 9, 0).yaw(), 0.01);
		assertEquals(0, film(shot(Kind.CHASE), view(0, 5, false, Double.NaN, 0.3), 1, 0).yaw(), 0.01);
		assertEquals(0, film(shot(Kind.SIDE), view(90, 0, false, Double.NaN, 0.3), 1, 0).yaw(), 0.01);
	}

	@Test
	void aTurnIsEased() {
		Shot side = shot(Kind.SIDE);
		film(side, view(90, 5, false, Double.NaN, 0.3), 1, 0);
		double soon = film(side, view(-90, 5, false, Double.NaN, 0.3), 0.1, 0).yaw();
		assertTrue(soon > 5 && soon < 11, "was " + soon);
	}

	@Test
	void aFightShowsBoth() {
		assertEquals(10, film(shot(Kind.CHASE), view(0, 0, true, 20, 0.3), 1, 0).yaw(), 0.01);
		assertEquals(-14, film(shot(Kind.CHASE), view(0, 0, true, -50, 0.3), 1, 0).yaw(), 0.01, "but never loses her");
		assertEquals(0, film(shot(Kind.CHASE), view(0, 0, true, 100, 0.3), 1, 0).yaw(), 0.01, "too far to the side");
	}

	@Test
	void dangerChoosesTheLens() {
		assertEquals(1.12, film(shot(Kind.CHASE), view(0, 5, true, Double.NaN, 0.3), 1, 0).fovScale(), 0.001);
		assertEquals(0.88, film(shot(Kind.CHASE), view(0, 0, true, Double.NaN, 0.3), 1, 0).fovScale(), 0.001);
	}

	@Test
	void calmShotGoesInSlowly() {
		Shot orbit = shot(Kind.ORBIT);
		assertEquals(1, film(orbit, view(0, 0, false, Double.NaN, 0.3), FRAME, 0).fovScale(), 0.001);
		assertEquals(0.94, film(orbit, view(0, 0, false, Double.NaN, 0.3), 3, 0).fovScale(), 0.002);
		assertEquals(0.88, film(orbit, view(0, 0, false, Double.NaN, 0.3), 5, 0).fovScale(), 0.001);
	}

	@Test
	void farTargetIsBroughtCloser() {
		assertEquals(0.75, film(shot(Kind.CAMERA), view(0, 5.5, true, Double.NaN, 0.12), 1, 0).fovScale(), 0.001);
		assertEquals(0.5, film(shot(Kind.CAMERA), view(0, 5.5, true, Double.NaN, 0.02), 1, 0).fovScale(), 0.001);
		assertEquals(1, film(shot(Kind.CAMERA), view(0, 5.5, true, Double.NaN, 0.4), 1, 0).fovScale(), 0.001);
	}

	@Test
	void aMovingCameraIsLeftToItsMove() {
		for (Kind kind : new Kind[] {Kind.CRANE, Kind.REVEAL, Kind.MONSTER}) {
			assertEquals(1, film(shot(kind), view(0, 0, false, Double.NaN, 0.3), 5, 0).fovScale(), 0.001, "no zoom in " + kind);
		}
		assertEquals(0, film(shot(Kind.TOP), view(90, 5, true, 20, 0.3), 1, 0).yaw(), 1e-9, "from above a turn would roll the picture");
		assertEquals(0, film(shot(Kind.MONSTER), view(90, 5, true, 20, 0.3), 1, 0).yaw(), 1e-9, "it is not about her");
	}

	@Test
	void theHandBreathesALittle() {
		double most = 0;
		double before = 0;
		double fastest = 0;
		Shot chase = shot(Kind.CHASE);
		for (int i = 0; i < 1200; i++) {
			double yaw = operator.frame(chase, view(0, 5, false, Double.NaN, 0.3), FRAME, 1).yaw();
			most = Math.max(most, Math.abs(yaw));
			fastest = i == 0 ? 0 : Math.max(fastest, Math.abs(yaw - before));
			before = yaw;
		}
		assertTrue(most > 0.3 && most < 0.7, "was " + most);
		assertTrue(fastest < 0.02, "a frame moved it by " + fastest);
	}

	@Test
	void aJoltShakesAndIsSoonOver() {
		Shot chase = shot(Kind.CHASE);
		View still = view(0, 0, true, Double.NaN, 0.3);
		film(chase, still, 1, 1);
		operator.jolt(1);
		double most = 0;
		for (int i = 0; i < 15; i++) {
			most = Math.max(most, Math.abs(operator.frame(chase, still, FRAME, 1).pitch()));
		}
		assertTrue(most > 1 && most < 3, "was " + most);
		film(chase, still, 1, 1);
		assertTrue(Math.abs(operator.frame(chase, still, FRAME, 1).pitch()) < 0.4);
	}

	@Test
	void aTripodDoesNotShake() {
		operator.jolt(1);
		Look look = film(shot(Kind.CHASE), view(0, 0, true, Double.NaN, 0.3), 0.1, 0);
		assertEquals(0, look.yaw(), 1e-9);
		assertEquals(0, look.pitch(), 1e-9);
	}

	@Test
	void aDeathIsHeldAndGoneInOn() {
		Look last = film(shot(Kind.SIDE), view(90, 5, true, Double.NaN, 0.3), 1, 1);
		Look now = operator.hold(FRAME);
		assertEquals(last.yaw(), now.yaw(), 1e-9);
		assertEquals(last.fovScale(), now.fovScale(), 0.001);
		for (int i = 0; i < 300; i++) {
			now = operator.hold(FRAME);
		}
		assertEquals(last.yaw(), now.yaw(), 1e-9);
		assertEquals(last.fovScale() * 0.75, now.fovScale(), 0.001);
	}

	@Test
	void aCutStartsAfresh() {
		film(shot(Kind.SIDE), view(90, 5, true, Double.NaN, 0.3), 3, 0);
		Look look = operator.frame(shot(Kind.ORBIT), view(0, 0, false, Double.NaN, 0.3), FRAME, 0);
		assertEquals(0, look.yaw(), 1e-9);
		assertEquals(1, look.fovScale(), 1e-9);
	}

	@Test
	void aCloseUpHasALongLensAndLooksAtWhatItIsOf() {
		var operator = new Operator();
		var look = operator.frame(new Shot(Kind.HAND, 0, 1, 0, 0, 0, 3), new Operator.View(0, 70, 0, 0, false, Double.NaN, 0.5, 12, 20), 0.05, 0);
		assertEquals(12, look.yaw(), 1e-9);
		assertEquals(20, look.pitch(), 1e-9);
		assertTrue(look.fovScale() < 0.8, "was " + look.fovScale());
	}
}
