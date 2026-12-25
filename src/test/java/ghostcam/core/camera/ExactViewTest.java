package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ghostcam.core.camera.ExactView.Sample;
import ghostcam.core.geom.Pos;
import org.junit.jupiter.api.Test;

class ExactViewTest {
	private static final double EYES = 1.62;
	private static final int FRAMES = 5;
	private static final CameraPose COARSE = new CameraPose(new Pos(0, EYES, 0), 0, 0);

	private final ExactView view = new ExactView();
	private CameraPose pose = COARSE;

	private static Sample at(long tick, double x, float yaw) {
		return new Sample(tick, new Pos(x, 0, 0), EYES, yaw, 0);
	}

	private void frame(double ticks) {
		pose = view.frame(COARSE, ticks, ticks / 20);
	}

	/** One tick of frames after a sample has arrived. */
	private void tick(Sample sample) {
		view.add(sample);
		for (int i = 0; i < FRAMES; i++) {
			frame(1.0 / FRAMES);
		}
	}

	@Test
	void withoutSamplesItIsTheCoarseView() {
		frame(1);
		assertEquals(COARSE, pose);
	}

	@Test
	void evenMovementIsPlayedEvenlyAndCloseBehind() {
		for (int t = 0; t < 40; t++) {
			tick(at(t, t * 0.2, t * 3));
		}
		double before = pose.pos().x();
		float yawBefore = pose.yaw();
		for (int t = 40; t < 60; t++) {
			view.add(at(t, t * 0.2, t * 3));
			for (int i = 0; i < FRAMES; i++) {
				frame(1.0 / FRAMES);
				assertEquals(0.2 / FRAMES, pose.pos().x() - before, 1e-4);
				assertEquals(3.0 / FRAMES, pose.yaw() - yawBefore, 1e-3);
				before = pose.pos().x();
				yawBefore = pose.yaw();
			}
		}
		double behind = 59 - pose.pos().x() / 0.2;
		assertTrue(behind >= 0.5 && behind <= 3, "ticks behind: " + behind);
	}

	@Test
	void lateSamplesDoNotStopTheMovement() {
		for (int t = 0; t < 40; t++) {
			tick(at(t, t * 0.2, 0));
		}
		double before = pose.pos().x();
		// Two ticks arrive together, every other tick.
		for (int t = 40; t < 80; t += 2) {
			for (int i = 0; i < 2 * FRAMES; i++) {
				if (i == FRAMES) {
					view.add(at(t, t * 0.2, 0));
					view.add(at(t + 1, (t + 1) * 0.2, 0));
				}
				frame(1.0 / FRAMES);
				double step = pose.pos().x() - before;
				assertTrue(t < 50 || step > 0.03 && step < 0.05, "even steps, was " + step + " at " + t);
				before = pose.pos().x();
			}
		}
	}

	@Test
	void anglesAreExactAndTakeTheShortWay() {
		for (int t = 0; t < 20; t++) {
			tick(at(t, 0, 179.25f));
		}
		assertEquals(179.25, pose.yaw(), 1e-3);
		for (int t = 20; t < 40; t++) {
			tick(at(t, 0, -179.25f));
			double off = Math.abs(Math.IEEEremainder(pose.yaw() - 180, 360));
			assertTrue(off <= 0.76, "never far from 180, was " + pose.yaw());
		}
		assertEquals(0, Math.IEEEremainder(pose.yaw() + 179.25, 360), 1e-3);
	}

	@Test
	void teleportIsACut() {
		for (int t = 0; t < 20; t++) {
			tick(at(t, 0, 0));
		}
		for (int t = 20; t < 30; t++) {
			view.add(at(t, 100, 0));
			for (int i = 0; i < FRAMES; i++) {
				frame(1.0 / FRAMES);
				assertTrue(pose.pos().x() == 0 || pose.pos().x() == 100, "at one of both ends, was " + pose.pos().x());
			}
		}
		assertEquals(100, pose.pos().x());
	}

	@Test
	void sneakingLowersTheEyesSoftly() {
		for (int t = 0; t < 20; t++) {
			tick(at(t, 0, 0));
		}
		double lowest = pose.pos().y();
		double longest = 0;
		for (int t = 20; t < 60; t++) {
			view.add(new Sample(t, new Pos(0, 0, 0), 1.27, 0, 0));
			for (int i = 0; i < FRAMES; i++) {
				frame(1.0 / FRAMES);
				longest = Math.max(longest, lowest - pose.pos().y());
				lowest = pose.pos().y();
			}
		}
		assertEquals(1.27, pose.pos().y(), 1e-3);
		assertTrue(longest < 0.08, "no jump, longest step " + longest);
	}

	@Test
	void changingBetweenBothSourcesDoesNotJump() {
		frame(1);
		double yaw = pose.yaw();
		for (int t = 0; t < 20; t++) {
			view.add(at(t, 0.5, 20));
			for (int i = 0; i < FRAMES; i++) {
				frame(1.0 / FRAMES);
				assertTrue(Math.abs(pose.yaw() - yaw) < 5, "to the exact view, from " + yaw + " to " + pose.yaw());
				yaw = pose.yaw();
			}
		}
		assertEquals(20, pose.yaw(), 0.01);
		for (int i = 0; i < 40 * FRAMES; i++) {
			frame(1.0 / FRAMES);
			assertTrue(Math.abs(pose.yaw() - yaw) < 5, "back, from " + yaw + " to " + pose.yaw());
			yaw = pose.yaw();
		}
		assertEquals(0, pose.yaw(), 0.01, "no samples for two seconds");
	}

	@Test
	void afterAResetNothingOldIsShown() {
		for (int t = 0; t < 20; t++) {
			tick(at(t, 5, 90));
		}
		view.reset();
		frame(0.2);
		assertEquals(COARSE, pose);
	}

	@Test
	void afterAPauseOfTheServerItCatchesUp() {
		for (int t = 0; t < 20; t++) {
			tick(at(t, t * 0.2, 0));
		}
		for (int t = 200; t < 240; t++) {
			tick(at(t, t * 0.2, 0));
		}
		assertTrue(239 - pose.pos().x() / 0.2 < 4, "close behind again, was " + pose.pos().x() / 0.2);
	}

	@Test
	void samplesOutOfOrderAreIgnored() {
		for (int t = 0; t < 20; t++) {
			tick(at(t, 1, 0));
		}
		view.add(at(3, 50, 0));
		for (int i = 0; i < 20; i++) {
			frame(0.2);
			assertEquals(1, pose.pos().x(), 1e-9);
		}
	}

	@Test
	void anotherModeInBetweenIsACutToTheNewestView() {
		for (int t = 0; t < 20; t++) {
			tick(at(t, 0, 0));
		}
		for (int t = 20; t < 60; t++) {
			view.add(at(t, 7, 90));
			view.skip(1);
		}
		frame(0.2);
		assertEquals(7, pose.pos().x(), 1e-9);
		assertEquals(90, pose.yaw(), 1e-3);
	}

	@Test
	void samplesThatStoppedDuringAnotherModeAreNotShown() {
		for (int t = 0; t < 20; t++) {
			tick(at(t, 5, 90));
		}
		view.skip(40);
		frame(0.2);
		assertEquals(COARSE, pose);
	}
}
