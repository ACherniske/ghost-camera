package ghostcam.core.camera;

import ghostcam.core.geom.Pos;
import java.util.ArrayDeque;
import org.jspecify.annotations.Nullable;

/**
 * Plays back the exact view of a target, which the server sends once per tick, evenly and a little behind the newest
 * one, so that uneven arrival does not show. Without it, the coarse view that Minecraft's own data gives is used.
 */
public final class ExactView {
	/** How many ticks behind the newest sample to play. */
	private static final double DELAY = 2;
	/** How far the playback may drift from that before its speed changes, and by how much it then does. */
	private static final double DRIFT = 1;
	private static final double CORRECTION = 0.1;
	/** Further off than this, the playback jumps. */
	private static final double LOST = 10;
	/** Samples kept while first person is not shown. */
	private static final int LEFT_KEEPS = 4;
	/** Ticks without a sample after which the coarse view takes over. */
	private static final double STALE = 10;
	/** A target that moves further than this between two samples was teleported. */
	private static final double JUMP = 8;
	/** Seconds in which the eyes of a sneaking target cover about 63% of the way: Minecraft halves the rest every tick. */
	private static final double SNEAK_EASE = 0.07;
	/** Seconds in which a change between both views is about 63% done. */
	private static final double BLEND = 0.08;

	/** What the server knows at the end of a tick. */
	public record Sample(long tick, Pos feet, double eyeHeight, float yaw, float pitch) {
	}

	private final ArrayDeque<Sample> samples = new ArrayDeque<>();
	/** The tick being shown. */
	private double now;
	private double sinceSample;
	private double eyeHeight;
	private boolean exact;

	/** The last frame, or null after a reset; and how far it still was from its source. */
	private @Nullable CameraPose last;
	private Pos offset = new Pos(0, 0, 0);
	private double yawOffset;
	private double pitchOffset;

	public void add(Sample sample) {
		if (!samples.isEmpty() && sample.tick() <= samples.getLast().tick()) {
			return;
		}
		if (samples.isEmpty()) {
			now = sample.tick() - DELAY;
			eyeHeight = sample.eyeHeight();
		}
		samples.add(sample);
		sinceSample = 0;
	}

	/** Forgets the target, so the next frame is a cut. */
	public void reset() {
		samples.clear();
		last = null;
	}

	/** Another mode is shown for this many game ticks. Samples keep coming in, and the next frame is a cut. */
	public void skip(double ticks) {
		age(ticks);
		while (samples.size() > LEFT_KEEPS) {
			samples.removeFirst();
		}
		last = null;
	}

	/** The view this many game ticks and seconds after the last frame. */
	public CameraPose frame(CameraPose coarse, double ticks, double seconds) {
		age(ticks);
		boolean wasExact = exact;
		if (last == null) {
			offset = new Pos(0, 0, 0);
			yawOffset = 0;
			pitchOffset = 0;
			if (!samples.isEmpty()) {
				now = samples.getLast().tick() - DELAY;
				eyeHeight = samples.getLast().eyeHeight();
			}
		}
		exact = !samples.isEmpty();
		CameraPose source = exact ? play(ticks, seconds) : coarse;
		if (last != null && exact != wasExact) {
			Pos a = last.pos();
			Pos b = source.pos();
			offset = new Pos(a.x() - b.x(), a.y() - b.y(), a.z() - b.z());
			yawOffset = Math.IEEEremainder(last.yaw() - source.yaw(), 360);
			pitchOffset = last.pitch() - source.pitch();
		}
		double left = Math.exp(-seconds / BLEND);
		offset = new Pos(offset.x() * left, offset.y() * left, offset.z() * left);
		yawOffset *= left;
		pitchOffset *= left;
		Pos pos = source.pos();
		last = new CameraPose(new Pos(pos.x() + offset.x(), pos.y() + offset.y(), pos.z() + offset.z()),
				(float) (source.yaw() + yawOffset), (float) (source.pitch() + pitchOffset));
		return last;
	}

	private void age(double ticks) {
		sinceSample += ticks;
		if (sinceSample > STALE) {
			samples.clear();
		}
	}

	private CameraPose play(double ticks, double seconds) {
		double newest = samples.getLast().tick();
		double behind = newest - DELAY - now;
		if (Math.abs(behind) > LOST) {
			now = newest - DELAY;
		} else {
			double speed = Math.abs(behind) <= DRIFT ? 1 : 1 + Math.copySign(CORRECTION, behind);
			now = Math.min(now + ticks * speed, newest);
		}
		Sample from = samples.getFirst();
		Sample to = from;
		for (Sample s : samples) {
			to = s;
			if (s.tick() > now) {
				break;
			}
			from = s;
		}
		while (samples.getFirst() != from) {
			samples.removeFirst();
		}
		double part = to == from ? 0 : Math.clamp((now - from.tick()) / (to.tick() - from.tick()), 0, 1);
		Pos a = from.feet();
		Pos b = to.feet();
		if (Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z()) > JUMP) {
			part = 0;
		}
		eyeHeight = from.eyeHeight() + (eyeHeight - from.eyeHeight()) * Math.exp(-seconds / SNEAK_EASE);
		return new CameraPose(new Pos(mix(a.x(), b.x(), part), mix(a.y(), b.y(), part) + eyeHeight, mix(a.z(), b.z(), part)),
				(float) (from.yaw() + Math.IEEEremainder(to.yaw() - from.yaw(), 360) * part), (float) mix(from.pitch(), to.pitch(), part));
	}

	private static double mix(double a, double b, double part) {
		return a + (b - a) * part;
	}
}
