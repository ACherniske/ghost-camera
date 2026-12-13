package ghostcam.core.director;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DirectorTest {
	static final Pos TARGET = new Pos(0, 64, 0);
	static final Camera C1 = cam("c1", 10);
	static final Camera C2 = cam("c2", 20);
	static final double HOLD = 4.0;

	static Camera cam(String id, double x) {
		return new Camera(id, id, new Pos(x, 70, 0), 0f, 0f, null, CameraKind.FIXED);
	}

	/** Line of sight is clear only from the given cameras. */
	static LineOfSight clearFrom(Camera... cams) {
		Set<Pos> clear = Set.of(java.util.Arrays.stream(cams).map(Camera::pos).toArray(Pos[]::new));
		return (from, to) -> clear.contains(from);
	}

	static DirectorState showing(Camera c, double since) {
		return new DirectorState(Optional.of(c), since, false);
	}

	@Test
	void picksFirstCameraWithLineOfSight() {
		var s = Director.step(DirectorState.initial(), List.of(C1, C2), TARGET, clearFrom(C2), HOLD, 0);
		assertEquals(Optional.of(C2), s.current());
		assertEquals(0, s.since());
	}

	@Test
	void respectsHoldTime() {
		var s = Director.step(showing(C2, 0), List.of(C1, C2), TARGET, clearFrom(C1, C2), HOLD, 3);
		assertEquals(Optional.of(C2), s.current());
	}

	@Test
	void switchesAfterHold() {
		var s = Director.step(showing(C2, 0), List.of(C1, C2), TARGET, clearFrom(C1, C2), HOLD, 4.1);
		assertEquals(Optional.of(C1), s.current());
		assertEquals(4.1, s.since());
	}

	@Test
	void holdsCurrentWhenNoCandidate() {
		var before = showing(C1, 0);
		assertEquals(before, Director.step(before, List.of(C1, C2), TARGET, clearFrom(), HOLD, 10));
	}

	@Test
	void holdsCurrentWhenTargetLeavesAreas() {
		var before = showing(C1, 0);
		assertEquals(before, Director.step(before, List.of(), TARGET, clearFrom(C1, C2), HOLD, 10));
	}

	@Test
	void manualOverridePausesDirector() {
		var before = new DirectorState(Optional.of(C2), 0, true);
		assertEquals(before, Director.step(before, List.of(C1, C2), TARGET, clearFrom(C1, C2), HOLD, 100));
	}

	@Test
	void sameCameraDoesNotResetSince() {
		var before = showing(C1, 2);
		assertEquals(before, Director.step(before, List.of(C1, C2), TARGET, clearFrom(C1, C2), HOLD, 10));
	}
}
