package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.camera.Follow.Sight;
import ghostcam.core.camera.Follow.Target;
import ghostcam.core.geom.Pos;
import java.util.function.DoubleFunction;
import org.junit.jupiter.api.Test;

class FollowTest {
	private static final Pos EYES = new Pos(100, 70, -40);
	private static final Target STILL = new Target(EYES, 0, 0);
	private static final Sight OPEN = FollowTest::distance;

	private Follow follow = new Follow();
	private CameraPose pose = new CameraPose(new Pos(90, 75, -40), 30, 20);

	private static double distance(Pos a, Pos b) {
		return Math.sqrt(Math.pow(a.x() - b.x(), 2) + Math.pow(a.y() - b.y(), 2) + Math.pow(a.z() - b.z(), 2));
	}

	private static void assertAt(Pos expected, Pos actual, double tolerance) {
		assertTrue(distance(expected, actual) <= tolerance, "expected " + expected + ", was " + actual);
	}

	/** Compares directions, so 181 equals -179. */
	private static void assertAngle(double expected, double actual, double tolerance) {
		assertEquals(0, Math.IEEEremainder(expected - actual, 360), tolerance, "expected " + expected + ", was " + actual);
	}

	/** The camera looks straight at this point. */
	private static void assertLooksAt(Pos point, CameraPose pose) {
		double length = distance(pose.pos(), point);
		double yaw = Math.toRadians(pose.yaw());
		double pitch = Math.toRadians(pose.pitch());
		assertAt(point, new Pos(
				pose.pos().x() - Math.sin(yaw) * Math.cos(pitch) * length,
				pose.pos().y() - Math.sin(pitch) * length,
				pose.pos().z() + Math.cos(yaw) * Math.cos(pitch) * length), 0.01);
	}

	/** Follows for {@code seconds} at {@code fps}; the target depends on the time since the start. */
	private void run(FollowMode mode, double seconds, int fps, Sight sight, DoubleFunction<Target> target) {
		int frames = (int) Math.round(seconds * fps);
		for (int i = 1; i <= frames; i++) {
			pose = follow.frame(mode, pose, target.apply(i / (double) fps), 1.0 / fps, sight);
		}
	}

	private void settle(FollowMode mode, Target target) {
		run(mode, 3, 60, OPEN, t -> target);
	}

	@Test
	void chaseSettlesBehindTheTarget() {
		settle(FollowMode.CHASE, STILL);
		assertAt(new Pos(100, 71.5, -45), pose.pos(), 0.01);
		assertLooksAt(EYES, pose);
		// Facing -x, so behind is +x.
		settle(FollowMode.CHASE, new Target(EYES, 90, -60));
		assertAt(new Pos(105, 71.5, -40), pose.pos(), 0.01);
		assertLooksAt(EYES, pose);
	}

	@Test
	void chaseTrailsAMovingTargetSmoothly() {
		settle(FollowMode.CHASE, STILL);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> new Target(new Pos(100, 70, -40 + 6 * t), 0, 0));
		// 6 blocks a second, 0.15 seconds behind.
		assertAt(new Pos(100, 71.5, -45 + 12 - 0.9), pose.pos(), 0.01);
	}

	@Test
	void newStartDistanceCountsAtOnce() {
		follow.setStartDistance(10);
		settle(FollowMode.ORBIT, STILL);
		assertEquals(10, distance(EYES, pose.pos()), 0.01);
		follow.zoom(1);
		// Another setting was changed, not this one.
		follow.setStartDistance(10);
		settle(FollowMode.ORBIT, STILL);
		assertEquals(10 / 1.2, distance(EYES, pose.pos()), 0.01);
	}

	@Test
	void smoothingSetsHowFarTheCameraTrails() {
		follow.setSmoothing(2);
		settle(FollowMode.CHASE, STILL);
		run(FollowMode.CHASE, 3, 60, OPEN, t -> new Target(new Pos(100, 70, -40 + 6 * t), 0, 0));
		// 6 blocks a second, 0.3 seconds behind.
		assertAt(new Pos(100, 71.5, -45 + 18 - 1.8), pose.pos(), 0.01);
	}

	@Test
	void withoutSmoothingTheCameraKeepsUp() {
		follow.setSmoothing(0);
		settle(FollowMode.CHASE, STILL);
		pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(100, 70, -38), 90, 0), 0.01, OPEN);
		assertAt(new Pos(105, 71.5, -38), pose.pos(), 0.01);
	}

	@Test
	void turningTargetIsSwungAround() {
		settle(FollowMode.CHASE, STILL);
		for (int i = 0; i < 60; i++) {
			run(FollowMode.CHASE, 1 / 60.0, 60, OPEN, t -> new Target(EYES, 179, 0));
			assertEquals(Math.hypot(5, 1.5), distance(EYES, pose.pos()), 0.01);
			assertLooksAt(EYES, pose);
		}
		assertAngle(179, pose.yaw(), 0.1);
	}

	@Test
	void orbitKeepsItsAngleWhenTheTargetTurns() {
		settle(FollowMode.ORBIT, STILL);
		assertAngle(30, pose.yaw(), 0.01);
		assertEquals(20, pose.pitch(), 0.01);
		assertEquals(5, distance(EYES, pose.pos()), 0.01);
		assertLooksAt(EYES, pose);
		var before = pose;
		settle(FollowMode.ORBIT, new Target(EYES, 120, 45));
		assertAt(before.pos(), pose.pos(), 0.001);
	}

	@Test
	void orbitTurnsWithTheMouse() {
		settle(FollowMode.ORBIT, STILL);
		follow.orbit(60, 25);
		settle(FollowMode.ORBIT, STILL);
		assertAngle(90, pose.yaw(), 0.01);
		assertEquals(45, pose.pitch(), 0.01);
		assertLooksAt(EYES, pose);
		// Past straight down is not stored up: the way back starts at once.
		follow.orbit(0, 500);
		follow.orbit(0, -30);
		settle(FollowMode.ORBIT, STILL);
		assertEquals(60, pose.pitch(), 0.01);
	}

	@Test
	void lookAtOnlyTurns() {
		var start = pose.pos();
		settle(FollowMode.LOOK_AT, STILL);
		run(FollowMode.LOOK_AT, 2, 60, OPEN, t -> new Target(new Pos(100, 70, -40 + 3 * Math.min(t, 1)), 0, 0));
		assertEquals(start, pose.pos());
		assertLooksAt(new Pos(100, 70, -37), pose);
	}

	@Test
	void firstPersonIsAtTheEyes() {
		settle(FollowMode.CHASE, STILL);
		var target = new Target(EYES, 50, -30);
		pose = follow.frame(FollowMode.FIRST_PERSON, pose, target, 0.01, OPEN);
		assertEquals(new CameraPose(EYES, 50, -30), pose, "entering is a cut");
		var moved = new Pos(101, 70, -40);
		pose = follow.frame(FollowMode.FIRST_PERSON, pose, new Target(moved, 80, -30), 0.01, OPEN);
		assertEquals(moved, pose.pos());
		assertTrue(pose.yaw() > 50 && pose.yaw() < 60, "the head is smoothed, was " + pose.yaw());
	}

	@Test
	void styleMovesTheChase() {
		follow.setStyle(new Follow.Style(90, 4, 0));
		settle(FollowMode.CHASE, STILL);
		double yaw = Math.toRadians(STILL.yaw() + 90);
		assertAt(new Pos(EYES.x() + Math.sin(yaw) * 4, EYES.y(), EYES.z() - Math.cos(yaw) * 4), pose.pos(), 0.01);
		assertAngle(STILL.yaw() + 90, pose.yaw(), 0.01);
		follow.setStyle(null);
		settle(FollowMode.CHASE, STILL);
		assertAngle(STILL.yaw(), pose.yaw(), 0.01);
		assertEquals(Math.hypot(5, 1.5), Math.sqrt(Math.pow(pose.pos().x() - EYES.x(), 2) + Math.pow(pose.pos().y() - EYES.y(), 2) + Math.pow(pose.pos().z() - EYES.z(), 2)), 0.01);
	}

	/** The setting is for camera moves. */
	@Test
	void smoothingDoesNotChangeFirstPerson() {
		var turned = new double[2];
		for (int i = 0; i < 2; i++) {
			follow.reset();
			follow.setSmoothing(3 * i);
			settle(FollowMode.FIRST_PERSON, new Target(EYES, 0, 0));
			pose = follow.frame(FollowMode.FIRST_PERSON, pose, new Target(EYES, 10, 0), 0.02, OPEN);
			turned[i] = pose.yaw();
		}
		assertEquals(turned[0], turned[1], 1e-6);
		assertTrue(turned[0] > 1 && turned[0] < 5, "a little softened, was " + turned[0]);
	}

	@Test
	void rotationTakesTheShortWay() {
		settle(FollowMode.FIRST_PERSON, new Target(EYES, 179, 0));
		for (int i = 0; i < 60; i++) {
			run(FollowMode.FIRST_PERSON, 1 / 60.0, 60, OPEN, t -> new Target(EYES, -179, 0));
			assertAngle(180, pose.yaw(), 1.01);
		}
		assertAngle(-179, pose.yaw(), 0.01);
	}

	@Test
	void frameRateDoesNotChangeTheResult() {
		for (var mode : new FollowMode[] {FollowMode.CHASE, FollowMode.ORBIT, FollowMode.FIRST_PERSON}) {
			var results = new CameraPose[2];
			for (int i = 0; i < 2; i++) {
				follow.reset();
				pose = new CameraPose(EYES, 0, 0);
				settle(mode, STILL);
				run(mode, 0.5, i == 0 ? 20 : 240, OPEN,
						t -> new Target(new Pos(100 + 6 * t, 70, -40), (float) (200 * t), 0));
				results[i] = pose;
			}
			assertTrue(results[1].pos().x() > 101, "moved to " + results[1]);
			assertAt(results[1].pos(), results[0].pos(), 0.01);
			assertAngle(results[1].yaw(), results[0].yaw(), 0.05);
		}
	}

	@Test
	void bigJumpIsACut() {
		settle(FollowMode.CHASE, STILL);
		pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(107.9, 70, -40), 0, 0), 0.01, OPEN);
		assertTrue(pose.pos().x() < 102, "under 8 blocks glides, was " + pose);
		settle(FollowMode.CHASE, STILL);
		pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(108.1, 70, -40), 90, 0), 0.01, OPEN);
		assertAt(new Pos(113.1, 71.5, -40), pose.pos(), 0.001);
		assertAngle(90, pose.yaw(), 0.001);
	}

	@Test
	void newTargetIsACut() {
		settle(FollowMode.CHASE, STILL);
		follow.reset();
		pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(103, 70, -40), 90, 0), 0.01, OPEN);
		assertAt(new Pos(108, 71.5, -40), pose.pos(), 0.001);
	}

	@Test
	void changingModeGlides() {
		settle(FollowMode.LOOK_AT, STILL);
		for (var mode : new FollowMode[] {FollowMode.CHASE, FollowMode.ORBIT, FollowMode.LOOK_AT, FollowMode.ORBIT}) {
			var before = pose;
			pose = follow.frame(mode, pose, STILL, 0.001, OPEN);
			assertAt(before.pos(), pose.pos(), 0.2);
			assertAngle(before.yaw(), pose.yaw(), 2);
			settle(mode, STILL);
		}
		settle(FollowMode.FIRST_PERSON, STILL);
		pose = follow.frame(FollowMode.CHASE, pose, STILL, 0.001, OPEN);
		assertAt(EYES, pose.pos(), 0.2);
	}

	@Test
	void targetThatWalkedDuringLookAtIsNotChasedFromItsOldPlace() {
		settle(FollowMode.CHASE, STILL);
		run(FollowMode.LOOK_AT, 3, 60, OPEN, t -> new Target(new Pos(100 + 6 * t, 70, -40), 0, 0));
		var before = pose;
		pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(118, 70, -40), 0, 0), 0.001, OPEN);
		assertAt(before.pos(), pose.pos(), 0.5);
	}

	@Test
	void newOrbitTargetIsSeenFromTheAngleOfTheCamera() {
		settle(FollowMode.ORBIT, STILL);
		follow.reset();
		pose = follow.frame(FollowMode.ORBIT, new CameraPose(new Pos(0, 0, 0), -70, 10), STILL, 0.01, OPEN);
		assertAngle(-70, pose.yaw(), 0.001);
		assertEquals(10, pose.pitch(), 0.001);
		assertLooksAt(EYES, pose);
	}

	@Test
	void wallBringsTheCameraCloser() {
		settle(FollowMode.CHASE, STILL);
		Sight wall = (from, to) -> {
			assertEquals(EYES, from);
			return Math.min(2, distance(from, to));
		};
		run(FollowMode.CHASE, 1 / 60.0, 60, wall, t -> STILL);
		assertEquals(1.7, distance(EYES, pose.pos()), 0.001);
		assertLooksAt(EYES, pose);
		run(FollowMode.CHASE, 1 / 60.0, 60, OPEN, t -> STILL);
		assertTrue(distance(EYES, pose.pos()) < 2.5, "glides back out, was " + pose);
		settle(FollowMode.CHASE, STILL);
		settle(FollowMode.CHASE, STILL);
		assertAt(new Pos(100, 71.5, -45), pose.pos(), 0.01);
	}

	@Test
	void wallJustBehindTheCameraKeepsItsGap() {
		double wanted = Math.hypot(5, 1.5);
		run(FollowMode.CHASE, 1, 60, (from, to) -> Math.min(wanted + 0.1, distance(from, to)), t -> STILL);
		assertEquals(wanted - 0.2, distance(EYES, pose.pos()), 0.001);
	}

	@Test
	void wallAtTheEyesDoesNotPushTheCameraInFront() {
		run(FollowMode.CHASE, 1, 60, (from, to) -> 0.1, t -> STILL);
		assertAt(EYES, pose.pos(), 0.001);
	}

	@Test
	void zoomStaysInLimits() {
		settle(FollowMode.ORBIT, STILL);
		follow.zoom(1);
		settle(FollowMode.ORBIT, STILL);
		assertEquals(5 / 1.2, distance(EYES, pose.pos()), 0.01);
		follow.zoom(100);
		settle(FollowMode.ORBIT, STILL);
		assertEquals(2, distance(EYES, pose.pos()), 0.01);
		follow.zoom(-100);
		settle(FollowMode.ORBIT, STILL);
		assertEquals(32, distance(EYES, pose.pos()), 0.01);
	}

	@Test
	void lookingAtItsOwnPositionIsFinite() {
		pose = new CameraPose(EYES, 30, 20);
		settle(FollowMode.LOOK_AT, STILL);
		assertEquals(new CameraPose(EYES, 30, 20), pose);
	}

	@Test
	void frameWithoutTimeIsFinite() {
		settle(FollowMode.FIRST_PERSON, STILL);
		pose = follow.frame(FollowMode.CHASE, pose, STILL, 0, OPEN);
		assertEquals(EYES, pose.pos());
		settle(FollowMode.CHASE, STILL);
		var before = pose;
		pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(101, 70, -40), 40, 0), 0, OPEN);
		assertAt(before.pos(), pose.pos(), 0.001);
		settle(FollowMode.CHASE, STILL);
		assertAt(before.pos(), pose.pos(), 0.01);
	}

	/** Beside a rough wall the way is free for a moment again and again. */
	@Test
	void roughWallDoesNotShakeTheCamera() {
		settle(FollowMode.CHASE, STILL);
		int[] frame = {0};
		Sight rough = (from, to) -> Math.min(frame[0] / 6 % 2 == 0 ? 2.6 : 4.4, distance(from, to));
		double before = 0;
		int turns = 0;
		double way = 0;
		for (; frame[0] < 240; frame[0]++) {
			double was = distance(EYES, pose.pos());
			pose = follow.frame(FollowMode.CHASE, pose, STILL, 1 / 60.0, rough);
			double step = distance(EYES, pose.pos()) - was;
			if (frame[0] > 30) {
				turns += step * before < -1e-9 ? 1 : 0;
				way += Math.abs(step);
			}
			before = step;
		}
		assertTrue(turns <= 1 && way < 0.3, turns + " turns on " + way + " blocks");
	}

	/** What comes near the camera's side brings it in before it is in the way. */
	@Test
	void cameraComesInBeforeAWallIsInItsWay() {
		settle(FollowMode.CHASE, STILL);
		// Something a little beside the line to the camera, but not on it.
		Sight beside = (from, to) -> Math.abs(to.x() - 100) > 0.1 ? Math.min(3, distance(from, to)) : distance(from, to);
		double full = distance(EYES, pose.pos());
		double before = full;
		for (int i = 0; i < 60; i++) {
			run(FollowMode.CHASE, 1 / 60.0, 60, beside, t -> STILL);
			double now = distance(EYES, pose.pos());
			assertTrue(before - now < 0.3, "no jump, was " + (before - now));
			before = now;
		}
		assertTrue(before < full - 1.5, "comes in, was " + before + " of " + full);
	}

	@Test
	void trailLeadsTheCameraRoundTheCorner() {
		var trail = new Trail();
		for (double z = -60; z <= -46; z += 0.2) {
			trail.add(new Pos(94, 70, z));
		}
		for (double x = 94; x <= 100; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		var target = new Target(new Pos(100, 70, -46), -90, 0);
		follow.setStyle(new Follow.Style(0, 8, 0.5));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> target);
		assertAt(new Pos(94.1, 70.5, -48), pose.pos(), 0.4);
		assertLooksAt(target.eyes(), pose);
		follow.setTrail(trail, 0, 32, 0);
		run(FollowMode.CHASE, 3, 60, OPEN, t -> target);
		assertAt(new Pos(92, 70.5, -46), pose.pos(), 0.1);
		assertLooksAt(target.eyes(), pose);
	}

	@Test
	void chaseStandsStillWhileTheWayIsLostAndGlidesOn() {
		var trail = new Trail();
		for (double x = 88; x <= 100; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		var target = new Target(new Pos(100, 70, -46), -90, 0);
		follow.setStyle(new Follow.Style(0, 5, 0.5));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> target);
		Pos before = pose.pos();
		// She turns round, and there is a wall right behind her.
		var turned = new Target(target.eyes(), 90, 0);
		Follow.Sight wall = (from, to) -> to.x() > 100.2 ? 0.2 : Math.hypot(Math.hypot(from.x() - to.x(), from.y() - to.y()), from.z() - to.z());
		follow.setTrail(trail, 0.5, 0, 0);
		run(FollowMode.CHASE, 1, 60, wall, t -> turned);
		assertAt(before, pose.pos(), 1e-6);
		assertLooksAt(target.eyes(), pose);
		// The way is there again.
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 1.0 / 60, 60, wall, t -> turned);
		assertAt(before, pose.pos(), 0.3);
	}

	@Test
	void chaseDoesNotStandStillBehindAWall() {
		var trail = new Trail();
		for (double x = 88; x <= 100; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		var target = new Target(new Pos(100, 70, -46), -90, 0);
		follow.setStyle(new Follow.Style(0, 5, 0.5));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> target);
		Follow.Sight wall = (from, to) -> to.x() < 97 ? 3 : Math.hypot(Math.hypot(from.x() - to.x(), from.y() - to.y()), from.z() - to.z());
		follow.setTrail(trail, 1, 0, 0);
		run(FollowMode.CHASE, 1, 60, wall, t -> target);
		assertTrue(pose.pos().x() > 96.9, "in sight again, was " + pose.pos());
	}

	@Test
	void chaseUpAStairIsLiftedAsFarAsItMay() {
		var trail = new Trail();
		for (double i = 0; i <= 12; i += 0.2) {
			trail.add(new Pos(88 + i, 58 + i, -46));
		}
		var target = new Target(new Pos(100, 70, -46), -90, 0);
		follow.setStyle(new Follow.Style(0, 4, 0.3));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 3, 60, OPEN, t -> target);
		double low = pose.pos().y();
		follow.setTrail(trail, 1, 32, 2);
		run(FollowMode.CHASE, 1.0 / 60, 60, OPEN, t -> target);
		assertEquals(low, pose.pos().y(), 0.1, "not at once");
		run(FollowMode.CHASE, 6, 60, OPEN, t -> target);
		assertEquals(low + 2, pose.pos().y(), 0.05);
		assertLooksAt(target.eyes(), pose);
	}

	/** Along x, then straight down, as in a shaft. */
	private static Target falling(double seconds) {
		double down = seconds < 1 ? 0 : Math.min(30, 14 * (seconds - 1)) * (seconds - 1);
		return new Target(new Pos(95 + 5 * Math.min(1, seconds), 70 - down, -46), -90, 0);
	}

	private static double offCentre(CameraPose pose, Pos point) {
		double x = point.x() - pose.pos().x();
		double y = point.y() - pose.pos().y();
		double z = point.z() - pose.pos().z();
		double yaw = Math.toRadians(pose.yaw());
		double pitch = Math.toRadians(pose.pitch());
		double cos = (-Math.sin(yaw) * Math.cos(pitch) * x - Math.sin(pitch) * y + Math.cos(yaw) * Math.cos(pitch) * z) / Math.hypot(Math.hypot(x, y), z);
		return Math.toDegrees(Math.acos(Math.clamp(cos, -1, 1)));
	}

	@Test
	void chaseLooksDownAfterSomebodyWhoFalls() {
		var trail = new Trail();
		for (double x = 85; x <= 95; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		follow.setStyle(new Follow.Style(0, 3.5, 0.3));
		run(FollowMode.CHASE, 1.0 / 60, 60, OPEN, t -> falling(0));
		float yaw = pose.yaw();
		for (int i = 0; i < 150; i++) {
			Target target = falling(i / 60.0);
			trail.add(target.eyes());
			follow.setTrail(trail, 1, 32, 0);
			pose = follow.frame(FollowMode.CHASE, pose, target, 1.0 / 60, OPEN);
			assertTrue(offCentre(pose, target.eyes()) < 30, "in the picture after " + i + ", was " + offCentre(pose, target.eyes()));
			assertAngle(yaw, pose.yaw(), 10);
		}
	}

	@Test
	void chaseRightAboveSomebodyLooksDown() {
		var trail = new Trail();
		for (double y = 80; y >= 70; y -= 0.2) {
			trail.add(new Pos(100, y, -46));
		}
		var target = new Target(new Pos(100, 70, -46), -90, 0);
		follow.setStyle(new Follow.Style(0, 4, 0.3));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 1, 60, OPEN, t -> target);
		assertEquals(90, pose.pitch(), 1);
	}

	@Test
	void chaseLooksAfterAHighJumpFromNear() {
		Follow.Sight wall = (from, to) -> Math.min(1.8, distance(from, to));
		follow.setStyle(new Follow.Style(0, 4, 0.3));
		run(FollowMode.CHASE, 1, 60, wall, t -> STILL);
		Pos head = new Pos(100, 71.25, -40);
		pose = follow.frame(FollowMode.CHASE, pose, new Target(EYES, 0, 0, head), 1.0 / 60, wall);
		assertTrue(offCentre(pose, head) < 26, "was " + offCentre(pose, head));
	}

	@Test
	void chaseDoesNotJumpIntoAHeadThatIsInABlock() {
		follow.setStyle(new Follow.Style(0, 4, 0.3));
		run(FollowMode.CHASE, 1, 60, OPEN, t -> STILL);
		double before = distance(EYES, pose.pos());
		run(FollowMode.CHASE, 0.3, 60, (from, to) -> 0, t -> STILL);
		assertEquals(before, distance(EYES, pose.pos()), 0.1);
		// The same with a door that closes right behind it.
		run(FollowMode.CHASE, 0.1, 60, OPEN, t -> STILL);
		run(FollowMode.CHASE, 0.3, 60, (from, to) -> 0.25, t -> STILL);
		assertEquals(before, distance(EYES, pose.pos()), 0.1);
		run(FollowMode.CHASE, 1, 60, (from, to) -> 0, t -> STILL);
		assertAt(EYES, pose.pos(), 0.01);
	}

	@Test
	void chaseGoesDownToTheTrailWhereALintelHidesTheTarget() {
		var trail = new Trail();
		for (double x = 88; x <= 100; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		var target = new Target(new Pos(100, 70, -46), -90, 0);
		follow.setStyle(new Follow.Style(0, 4, 0.8));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> target);
		// From above, nothing but the lintel is to be seen.
		Follow.Sight lintel = (from, to) -> to.y() - from.y() > 0.05 ? 0.4 : distance(from, to);
		run(FollowMode.CHASE, 0.2, 60, lintel, t -> target);
		assertTrue(distance(target.eyes(), pose.pos()) > 2.5, "still on the trail, was " + pose.pos());
	}

	@Test
	void chaseWaitsAMomentWhereTargetAndTrailAreHidden() {
		var trail = new Trail();
		for (double x = 88; x <= 100; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		var target = new Target(new Pos(100, 70, -46), -90, 0);
		follow.setStyle(new Follow.Style(0, 4, 0.8));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> target);
		Pos before = pose.pos();
		// She falls through a trapdoor that shuts again.
		Follow.Sight shut = (from, to) -> from.y() < 69.9 && to.y() > from.y() ? Math.min(0.8, distance(from, to)) : distance(from, to);
		follow.setTrail(trail, 0.85, 0.4, 0);
		run(FollowMode.CHASE, 0.5, 60, shut, t -> new Target(new Pos(100, 69.5 - 5 * t, -46), -90, 0));
		assertAt(before, pose.pos(), 0.01);
		for (double y = 69.8; y >= 65; y -= 0.2) {
			trail.add(new Pos(100, y, -46));
		}
		var below = new Target(new Pos(100, 65, -46), -90, 0);
		follow.setTrail(trail, 0.7, 3, 0);
		Follow.Sight shaft = (from, to) -> to.y() > 69.5 || Math.abs(to.x() - 100) > 0.4 ? Math.min(0.8, distance(from, to)) : distance(from, to);
		run(FollowMode.CHASE, 0.4, 60, shaft, t -> below);
		assertTrue(pose.pos().y() < 69 && distance(below.eyes(), pose.pos()) > 1.5, "with her again, was " + pose.pos());
	}

	@Test
	void chaseTakesToTheTrailWhereItsOwnPlaceIsHidden() {
		var trail = new Trail();
		for (double x = 88; x <= 100; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		var target = new Target(new Pos(100, 70, -46), -90, 0);
		follow.setStyle(new Follow.Style(30, 4, 0.5));
		follow.setTrail(trail, 0.6, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> target);
		// Only the way she came is free.
		Follow.Sight narrow = (from, to) -> Math.abs(to.z() + 46) > 0.3 ? 0.5 : distance(from, to);
		run(FollowMode.CHASE, 0.2, 60, narrow, t -> target);
		assertTrue(distance(target.eyes(), pose.pos()) > 2.5, "on the trail, was " + pose.pos());
	}

	/** A hop over the edge of a block: the way gets longer all at once, but the camera does not lurch after them. */
	@Test
	void chaseDoesNotLurchWhereTheTargetHopsDownABlock() {
		var trail = new Trail();
		var level = new Level();
		follow.setStyle(new Follow.Style(0, 4, 0.8));
		follow.setTrail(trail, 1, 32, 0);
		double y = 70;
		double up = 0;
		double most = 0;
		double x = 88;
		for (int tick = 0; tick < 120; tick++) {
			up = tick == 60 ? 0.42 : tick < 60 || y <= 69 ? 0 : (up - 0.08) * 0.98;
			y = tick < 60 ? 70 : Math.max(69, y + up);
			trail.add(new Pos(x + 0.28, level.tick(y, up == 0 || y <= 69), -46));
			for (int frame = 1; frame <= 3; frame++) {
				double shown = level.frame(1 / 60.0, frame / 3f);
				Pos before = pose.pos();
				var target = new Target(new Pos(x + 0.28 * frame / 3, shown, -46), -90, 0);
				pose = follow.frame(FollowMode.CHASE, pose, target, 1 / 60.0, OPEN);
				if (tick > 50) {
					most = Math.max(most, distance(before, pose.pos()));
				}
			}
			x += 0.28;
		}
		assertTrue(most < 0.28 / 3 * 1.5, "a step of " + most);
	}

	/** Up steep stairs the trail is far below, and the camera is soon as high above it as it was told. */
	@Test
	void chaseIsSoonHighEnoughOnTheWayUp() {
		var trail = new Trail();
		for (double x = 88; x <= 100; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		var target = new Target(new Pos(100, 70, -46), -90, 0);
		follow.setStyle(new Follow.Style(0, 4, 0.2));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> target);
		assertEquals(70.2, pose.pos().y(), 0.05);
		follow.setTrail(trail, 1, 32, 1.5);
		run(FollowMode.CHASE, 0.5, 60, OPEN, t -> target);
		assertTrue(pose.pos().y() > 71.3, "up there, was " + pose.pos().y());
		// It has no hurry on the way down: that would only be unrest.
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 0.5, 60, OPEN, t -> target);
		assertTrue(pose.pos().y() > 70.7, "slowly down, was " + pose.pos().y());
	}

	@Test
	void chaseThatStandsDoesNotLookUpFromBelow() {
		var trail = new Trail();
		for (double x = 88; x <= 100; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		follow.setStyle(new Follow.Style(0, 3, 0.2));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> new Target(new Pos(100, 70, -46), -90, 0));
		var higher = new Target(new Pos(99, 71, -46), 90, 0);
		follow.setTrail(trail, 1, 0, 0);
		Pos before = pose.pos();
		run(FollowMode.CHASE, 2, 60, OPEN, t -> higher);
		assertTrue(pose.pos().y() > 70.9 && pose.pos().y() < 71.3, "as high as the eyes, was " + pose.pos().y());
		assertEquals(before.x(), pose.pos().x(), 0.01);
	}

	@Test
	void chaseThatStandsStaysUnderACeiling() {
		var trail = new Trail();
		for (double x = 88; x <= 100; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		follow.setStyle(new Follow.Style(0, 3, 0.2));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> new Target(new Pos(100, 70, -46), -90, 0));
		follow.setTrail(trail, 1, 0, 0);
		// Above the camera there is a ceiling at 70.6.
		Follow.Sight low = (from, to) -> to.y() > 70.6 && Math.abs(from.x() - to.x()) < 0.01 ? Math.max(0, 70.6 - from.y()) : distance(from, to);
		run(FollowMode.CHASE, 2, 60, low, t -> new Target(new Pos(99, 71, -46), 90, 0));
		assertTrue(pose.pos().y() < 70.6 - 0.1, "under it, was " + pose.pos().y());
	}

	/** Along x with a chase right behind; what is behind the target then is up to the test. */
	private Trail chased() {
		var trail = new Trail();
		for (double x = 88; x <= 100; x += 0.2) {
			trail.add(new Pos(x, 70, -46));
		}
		follow.setStyle(new Follow.Style(0, 3, 0.2));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> new Target(new Pos(100, 70, -46), -90, 0));
		return trail;
	}

	@Test
	void chaseThatStandsBacksOffFromWhoComesAtIt() {
		follow.setTrail(chased(), 1, 0, 0);
		double[] least = {9};
		run(FollowMode.CHASE, 2, 60, OPEN, t -> {
			least[0] = Math.min(least[0], distance(pose.pos(), new Pos(100 - 1.4 * t, 70, -46)));
			return new Target(new Pos(100 - 1.4 * t, 70, -46), 90, 0);
		});
		assertTrue(least[0] > 1.5, "was as near as " + least[0]);
	}

	@Test
	void chaseThatStandsBacksOffNoFurtherThanAWall() {
		follow.setTrail(chased(), 1, 0, 0);
		Follow.Sight wall = (from, to) -> to.x() >= 96.6 ? distance(from, to) : distance(from, to) * Math.max(0, from.x() - 96.6) / (from.x() - to.x());
		run(FollowMode.CHASE, 2, 60, wall, t -> new Target(new Pos(100 - 1.2 * t, 70, -46), 90, 0));
		assertTrue(pose.pos().x() > 96.6, "before the wall, was " + pose.pos());
	}

	/** Its own place and the trail are both free, so the way from one to the other is no hop. */
	@Test
	void chaseGlidesWhereItsWaySuddenlyIsAnother() {
		chased();
		var other = new Trail();
		for (double z = -40; z >= -46; z -= 0.2) {
			other.add(new Pos(100, 70, z));
		}
		follow.setTrail(other, 1, 32, 0);
		double most = 0;
		for (int i = 0; i < 300; i++) {
			Pos before = pose.pos();
			pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(100, 70, -46), -90, 0), 1 / 60.0, OPEN);
			most = Math.max(most, distance(before, pose.pos()));
			assertTrue(distance(pose.pos(), new Pos(100, 70, -46)) > 2.2, "round her and not through her, was " + pose.pos());
		}
		assertTrue(most < 0.35, "a step of " + most);
		assertAt(new Pos(100, 70.2, -43), pose.pos(), 0.1);
	}

	/** A camera beside a runner comes in before the corner of a wall is in its way. */
	@Test
	void chaseFromBelowTiltsUpNoMoreThanItMust() {
		var trail = new Trail();
		for (double y = 65; y <= 70; y += 0.2) {
			trail.add(new Pos(100 + (y - 65) * 0.3, y, -46));
		}
		var target = new Target(new Pos(101.5, 70, -46), -90, 0);
		follow.setStyle(new Follow.Style(0, 3, 0.2));
		follow.setTrail(trail, 1, 32, 0);
		run(FollowMode.CHASE, 2, 60, OPEN, t -> target);
		double up = Math.toDegrees(Math.atan2(target.head().y() - pose.pos().y(), Math.hypot(target.head().x() - pose.pos().x(), target.head().z() - pose.pos().z())));
		assertTrue(up > 45, "it is far below, by " + up);
		assertTrue(-pose.pitch() < up - 20, "looks up by " + -pose.pitch() + " of " + up);
		assertTrue(offCentre(pose, target.head()) < 24.5, "still in the picture");
	}

	@Test
	void chaseDoesNotFlashIntoTheHeadBeforeACut() {
		follow.setStyle(new Follow.Style(0, 5, 0.5));
		run(FollowMode.CHASE, 2, 60, OPEN, t -> STILL);
		Pos before = pose.pos();
		// She has got off a ride round a corner: a wall is right behind her. The director cuts within a few frames.
		Follow.Sight wall = (from, to) -> Math.min(0.8, distance(from, to));
		run(FollowMode.CHASE, 0.1, 60, wall, t -> STILL);
		assertAt(before, pose.pos(), 0.01);
		run(FollowMode.CHASE, 0.5, 60, wall, t -> STILL);
		assertTrue(distance(pose.pos(), EYES) < 0.9, "without a cut it goes there, was " + pose.pos());
	}

	/** Falls down a shaft right where a chase stands: the floor hides them until the camera is above it. */
	private double fallsDownAShaft(boolean lid) {
		Trail trail = chased();
		Follow.Sight floor = (from, to) -> {
			if (lid && Math.min(from.x(), to.x()) < 98 && Math.max(from.x(), to.x()) > 98) {
				return distance(from, to) * (98 - from.x()) / (to.x() - from.x());
			}
			if ((from.y() - 69) * (to.y() - 69) >= 0) {
				return distance(from, to);
			}
			double part = (69 - from.y()) / (to.y() - from.y());
			return Math.abs(from.x() + (to.x() - from.x()) * part - 100) < 0.6 ? distance(from, to) : distance(from, to) * part;
		};
		double most = 0;
		for (int i = 0; i < 120; i++) {
			Pos eyes = new Pos(100, Math.max(66, 70 - 20 * Math.pow(i / 60.0, 2)), -46);
			trail.add(eyes);
			follow.setTrail(trail, 1, eyes.y() > 66 ? 0 : 3.6, 0);
			Pos before = pose.pos();
			pose = follow.frame(FollowMode.CHASE, pose, new Target(eyes, -90, 0), 1 / 60.0, floor);
			most = Math.max(most, distance(before, pose.pos()));
		}
		assertTrue(Math.abs(pose.pos().x() - 100) < 0.6, "it got above her, was " + pose.pos());
		return most;
	}

	@Test
	void chaseThatLostItsTargetFliesAfterThem() {
		double most = fallsDownAShaft(false);
		assertTrue(most < 0.6, "a step of " + most);
	}

	@Test
	void chaseDoesNotFlyThroughAWall() {
		assertTrue(fallsDownAShaft(true) > 1.5);
	}

	/** A beam right above the line from the camera to her head hides nothing: the camera goes a little lower, and not into her neck. */
	@Test
	void chaseDoesNotRushInBecauseOfABeamBesideItsView() {
		Trail trail = chased();
		follow.setStyle(new Follow.Style(0, 3.5, 0.7));
		run(FollowMode.CHASE, 3, 60, OPEN, t -> new Target(new Pos(100, 70, -46), -90, 0));
		Follow.Sight beam = (from, to) -> {
			for (int i = 0; i <= 200; i++) {
				double part = i / 200.0;
				double x = from.x() + (to.x() - from.x()) * part;
				if (x > 99.2 && x < 99.4 && from.y() + (to.y() - from.y()) * part > 70.19) {
					return distance(from, to) * part;
				}
			}
			return distance(from, to);
		};
		double least = 9;
		for (int i = 0; i < 90; i++) {
			pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(100, 70, -46), -90, 0), 1 / 60.0, beam);
			least = Math.min(least, distance(pose.pos(), new Pos(100, 70, -46)));
		}
		assertTrue(trail.reaches(4) && least > 2.5, "comes as near as " + least);
	}

	/** A cart goes over the edge of a deep shaft at full speed: the chase goes over the edge after it, and neither stays with the empty rails nor is lost. */
	@Test
	void chaseGoesDownADeepShaftAfterACart() {
		Trail trail = chased();
		Follow.Sight floor = (from, to) -> {
			// The shaft is from x = 105.5 to 106.5 in a floor of thick stone.
			for (int i = 0; i <= 200; i++) {
				double part = i / 200.0;
				double x = from.x() + (to.x() - from.x()) * part;
				double y = from.y() + (to.y() - from.y()) * part;
				if ((y < 69 || x > 106.5) && !(x > 105.5 && x < 106.5)) {
					return distance(from, to) * part;
				}
			}
			return distance(from, to);
		};
		double hidden = 0;
		double least = 9;
		double most = 0;
		for (int i = 1; i <= 120; i++) {
			double t = i / 60.0;
			double falls = Math.max(0, t - 0.75);
			Pos eyes = new Pos(Math.min(106, 100 + 8 * t), 70 - Math.min(10 * falls * falls, 12 * falls), -46);
			trail.add(eyes);
			double seen = 0;
			while (seen < 9 && floor.clearDistance(eyes, trail.back(eyes, seen + 0.4)) >= distance(eyes, trail.back(eyes, seen + 0.4)) - 1e-6) {
				seen += 0.4;
			}
			follow.setTrail(trail, 1, seen, 0);
			Pos before = pose.pos();
			pose = follow.frame(FollowMode.CHASE, pose, new Target(eyes, -90, 0), 1 / 60.0, floor);
			assertFalse(follow.lost(), "lost at " + t);
			most = Math.max(most, distance(before, pose.pos()));
			least = Math.min(least, distance(pose.pos(), eyes));
			hidden += offCentre(pose, eyes) > 30 || floor.clearDistance(pose.pos(), eyes) < distance(pose.pos(), eyes) - 0.01 ? 1 : 0;
		}
		assertTrue(least > 1.2, "not into the head, was as near as " + least);
		assertTrue(hidden < 18, "she is not seen for " + hidden + " frames");
		assertTrue(most < 0.6, "a step of " + most);
	}

	@Test
	void cameraBesideARunnerComesInBeforeTheCorner() {
		follow.setStyle(new Follow.Style(90, 4, 0.5));
		double[] most = {0};
		// From x = 110 on there is a wall 1.5 blocks beside the way.
		Follow.Sight corner = (from, to) -> {
			double side = Math.abs(to.z() + 46);
			return to.x() < 110 || side <= 1.5 ? distance(from, to) : distance(from, to) * 1.5 / side;
		};
		Pos[] before = {null};
		run(FollowMode.CHASE, 4, 60, corner, t -> {
			if (before[0] != null && t > 0.5) {
				most[0] = Math.max(most[0], distance(before[0], pose.pos()));
			}
			before[0] = pose.pos();
			return new Target(new Pos(100 + 5 * t, 70, -46), -90, 0);
		});
		assertTrue(most[0] < 0.45, "a step of " + most[0]);
	}

	/** Nothing moves off at full speed: from one frame to the next its step hardly changes. */
	@Test
	void chaseSetsOffSoftly() {
		chased();
		var other = new Trail();
		for (double z = -34; z >= -46; z -= 0.2) {
			other.add(new Pos(100, 70, z));
		}
		follow.setTrail(other, 1, 32, 0);
		double most = 0;
		double step = 0;
		for (int i = 0; i < 180; i++) {
			Pos before = pose.pos();
			pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(100, 70, -46), -90, 0), 1 / 60.0, OPEN);
			most = Math.max(most, Math.abs(distance(before, pose.pos()) - step));
			step = distance(before, pose.pos());
		}
		assertTrue(most < 0.02, "its step changes by " + most);
	}

	/** She runs past a chase that stands. It turns after her and follows, but does not whip round. */
	@Test
	void chaseThatStoodGoesAfterWhoRunsPast() {
		Trail trail = chased();
		follow.setTrail(trail, 1, 0, 0);
		double most = 0;
		double step = 0;
		for (int i = 1; i <= 150; i++) {
			var eyes = new Pos(100 - 5.6 * i / 60, 70, -44.8);
			trail.add(eyes);
			follow.setTrail(trail, 1, eyes.x() > 98.4 ? 0 : 32, 0);
			Pos before = pose.pos();
			float yaw = pose.yaw();
			pose = follow.frame(FollowMode.CHASE, pose, new Target(eyes, 90, 0), 1 / 60.0, OPEN);
			if (eyes.x() < 98.4) {
				most = Math.max(most, Math.abs(Math.IEEEremainder(pose.yaw() - yaw, 360)));
				step = Math.max(step, distance(before, pose.pos()));
			}
		}
		assertTrue(most < 7, "turns by " + most + " in a frame");
		assertTrue(step < 0.3, "a step of " + step);
		assertTrue(pose.pos().x() > 100 - 5.6 * 2.5 + 1, "behind her again, was " + pose.pos());
	}

	/** She turns round and runs back past a chase between walls, which often leave it no way round her: it says so, and does not go right through her head. */
	@Test
	void chaseDoesNotGoThroughWhoRunsBackPastIt() {
		var random = new java.util.Random(1);
		int bad = 0;
		String first = "";
		for (int go = 0; go < 3000; go++) {
			follow = new Follow();
			pose = new CameraPose(new Pos(97, 70.2, -46), -90, 0);
			Trail trail = chased();
			double beside = random.nextDouble() * 2.4 - 1.2;
			double left = -46 + Math.max(beside, 0) + 0.35 + random.nextDouble() * 1.5;
			double right = -46 + Math.min(beside, 0) - 0.35 - random.nextDouble() * 1.5;
			double hides = 95 + random.nextDouble() * 5;
			double part = random.nextInt(3) / 2.0;
			follow.setStyle(new Follow.Style(random.nextInt(3) * 20 - 20, 3.6, 0.2));
			Follow.Sight corridor = (from, to) -> {
				double free = 1;
				if (to.z() > left && from.z() < left) {
					free = (left - from.z()) / (to.z() - from.z());
				} else if (to.z() < right && from.z() > right) {
					free = (from.z() - right) / (from.z() - to.z());
				}
				return distance(from, to) * free;
			};
			boolean lost = false;
			for (int i = 1; i <= 90 && !lost; i++) {
				var eyes = new Pos(100 - 6.5 * i / 60, 70, -46 + beside * Math.min(1, i / 15.0));
				trail.add(eyes);
				follow.setTrail(trail, part, eyes.x() > hides ? 0 : 32, 0);
				double was = distance(pose.pos(), eyes);
				pose = follow.frame(FollowMode.CHASE, pose, new Target(eyes, (float) (-90 + 180 * Math.min(1, i / 10.0)), 0), 1 / 60.0, corridor);
				lost = follow.lost();
				double near = distance(pose.pos(), eyes);
				if (!lost && near < 0.6 && was - near > 0.05) {
					bad++;
					if (first.isEmpty()) {
						first = "as near as " + near + " from " + was + " in frame " + i + " beside " + beside + " walls " + left + " " + right + " hides " + hides + " part " + part;
					}
					break;
				}
			}
		}
		// It was every seventh time.
		assertTrue(bad < 5, bad + " times, first " + first);
	}

	/** Where a wall is in the way it does not turn up on the other side: the director is to cut. */
	@Test
	void chaseThatCannotFollowIsLost() {
		assertFalse(follow.lost());
		Trail trail = chased();
		// She goes through a door that shuts behind her.
		Follow.Sight door = (from, to) -> (from.x() - 102) * (to.x() - 102) >= 0 ? distance(from, to) : distance(from, to) * (102 - from.x()) / (to.x() - from.x());
		boolean lost = false;
		for (int i = 1; i <= 120; i++) {
			var eyes = new Pos(100 + 5.6 * i / 60, 70, -46);
			trail.add(eyes);
			follow.setTrail(trail, 1, eyes.x() < 102 ? 3 : eyes.x() - 102.3, 0);
			Pos before = pose.pos();
			pose = follow.frame(FollowMode.CHASE, pose, new Target(eyes, -90, 0), 1 / 60.0, door);
			assertTrue(lost || distance(before, pose.pos()) < 0.5, "it says so before it hops, was " + pose.pos());
			lost |= follow.lost();
		}
		assertTrue(lost);
		assertFalse(follow.lost());
		assertTrue(pose.pos().x() > 102, "without a cut it goes there, was " + pose.pos());
	}

	/** Somebody runs along right under the camera: the picture turns after them, but not in a moment. */
	@Test
	void chaseDoesNotSpinOverAHead() {
		Trail trail = chased();
		follow.setTrail(trail, 1, 0, 0);
		run(FollowMode.CHASE, 1, 60, OPEN, t -> new Target(new Pos(100 - 0.5 * t, 70 - 5 * t, -46), 90, 0));
		run(FollowMode.CHASE, 1, 60, OPEN, t -> new Target(new Pos(99.5, 65, -46), 90, 0));
		double most = 0;
		for (int i = 1; i <= 90; i++) {
			float yaw = pose.yaw();
			pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(99.5 - 5.6 * i / 60, 65, -45.95), 90, 0), 1 / 60.0, OPEN);
			most = Math.max(most, Math.abs(Math.IEEEremainder(pose.yaw() - yaw, 360)));
		}
		assertAngle(90, pose.yaw(), 5);
		assertTrue(most < 16, "turns by " + most + " in a frame");
	}

	/** She steps off a ledge, and her level is not known to have changed yet: it nods after her head, but does not start with a jerk where that would leave the picture. */
	@Test
	void chaseNodsSoftly() {
		chased();
		double was = pose.pitch();
		double step = 0;
		double most = 0;
		for (int i = 1; i <= 27; i++) {
			var head = new Pos(100, 70 - 10 * Math.pow(i / 60.0, 2), -46);
			pose = follow.frame(FollowMode.CHASE, pose, new Target(new Pos(100, 70, -46), -90, 0, head), 1 / 60.0, OPEN);
			assertTrue(offCentre(pose, head) < 24.5);
			most = Math.max(most, Math.abs(pose.pitch() - was - step));
			step = pose.pitch() - was;
			was = pose.pitch();
		}
		assertTrue(step > 0.5, "it does look after her");
		assertTrue(most < 0.4, "jerks by " + most);
	}

	/** A cart goes down a track with a drop of two blocks after every few level ones: the picture does not nod at each of them. */
	@Test
	void chaseRidesOutShortDrops() {
		Trail trail = chased();
		double least = 90;
		double most = -90;
		for (int i = 1; i <= 300; i++) {
			double way = 8 * i / 60.0;
			Pos eyes = new Pos(100 + way, 70 - 2 * (Math.floor(way / 4) + Math.clamp((way % 4 - 2) / 2, 0, 1)), -46);
			trail.add(eyes);
			follow.setTrail(trail, 1, 9, 0);
			pose = follow.frame(FollowMode.CHASE, pose, new Target(eyes, -90, 0), 1 / 60.0, OPEN);
			assertTrue(offCentre(pose, eyes) < 24.5, "in the picture");
			if (i > 90) {
				least = Math.min(least, pose.pitch());
				most = Math.max(most, pose.pitch());
			}
		}
		assertTrue(most - least < 8, "nods by " + (most - least));
	}

	/** The end of a long slope: the picture comes up again softly, and then looks at her as before. */
	@Test
	void chaseLevelsOutSoftly() {
		Trail trail = chased();
		double fastest = 0;
		double off = 0;
		for (int i = 1; i <= 300; i++) {
			double way = 8 * i / 60.0;
			Pos eyes = new Pos(100 + way, 70 - Math.min(way, 16), -46);
			trail.add(eyes);
			follow.setTrail(trail, 1, 9, 0);
			float before = pose.pitch();
			pose = follow.frame(FollowMode.CHASE, pose, new Target(eyes, -90, 0), 1 / 60.0, OPEN);
			fastest = Math.max(fastest, Math.abs(pose.pitch() - before) * 60);
			off = Math.max(off, offCentre(pose, eyes));
		}
		assertTrue(off < 28, "in the picture, was " + off);
		assertTrue(fastest < 120, "turns at " + fastest);
		assertTrue(offCentre(pose, new Pos(140, 54, -46)) < 3, "was " + offCentre(pose, new Pos(140, 54, -46)));
	}

	/** She jumps, and the camera is this near. The steepest look up, and how much higher the camera went. */
	private double[] jump(double near) {
		double wall = EYES.z() - near - 0.3;
		Follow.Sight sight = (from, to) -> to.z() >= wall ? distance(from, to) : distance(from, to) * (from.z() - wall) / (from.z() - to.z());
		follow.setStyle(new Follow.Style(0, 4, 0.2));
		run(FollowMode.CHASE, 2, 60, sight, t -> STILL);
		double low = pose.pos().y();
		double steepest = 0;
		double highest = 0;
		for (int i = 0; i <= 60; i++) {
			double part = Math.min(1, i / 36.0);
			Pos head = new Pos(EYES.x(), EYES.y() + 1.25 * 4 * part * (1 - part), EYES.z());
			double before = pose.pos().y();
			pose = follow.frame(FollowMode.CHASE, pose, new Target(EYES, 0, 0, head), 1.0 / 60, sight);
			steepest = Math.max(steepest, -pose.pitch());
			highest = Math.max(highest, pose.pos().y() - low);
			assertTrue(Math.abs(pose.pos().y() - before) < 0.16, "no hop");
		}
		assertEquals(low, pose.pos().y(), 0.02, "down again");
		return new double[] {steepest, highest};
	}

	@Test
	void chaseRightBehindHerJumpsWithHer() {
		double[] near = jump(0.8);
		assertTrue(near[0] < 15, "looks up by " + near[0]);
	}

	@Test
	void chaseWithRoomStaysLevelInAJump() {
		assertEquals(0, jump(3.5)[1], 0.01);
	}
}
