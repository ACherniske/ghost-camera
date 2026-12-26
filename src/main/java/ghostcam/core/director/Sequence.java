package ghostcam.core.director;

import ghostcam.core.director.Shot.Kind;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Shots that belong together: where it is, what happens, and then how it feels, each nearer than the one before.
 * The camera stays on one side of the target, so that left stays left.
 *
 * @param steps what each shot may be
 * @param danger whether it is told of a target in danger, and ends with it
 */
public record Sequence(List<Step> steps, boolean danger) {
	/** How near a shot is. */
	public enum Size {
		WIDE, MIDDLE, CLOSE
	}

	/** One shot of it: any of these kinds, in this size and for so long. */
	public record Step(List<Kind> kinds, Size size, double seconds) {
	}

	/** Slower than this, a target stands about. */
	private static final double MOVING = 1;
	private static final double WALKING = 3;

	private static final Sequence ARRIVAL = calm(List.of(Kind.HIGH, Kind.CRANE, Kind.CAMERA), List.of(Kind.CHASE, Kind.SIDE), List.of(Kind.HERO, Kind.ORBIT));
	/** Whoever runs is not circled. */
	private static final Sequence PASSING = calm(List.of(Kind.HIGH, Kind.CRANE, Kind.CAMERA), List.of(Kind.CHASE, Kind.SIDE), List.of(Kind.HERO, Kind.SIDE, Kind.CHASE));
	private static final Sequence REST = calm(List.of(Kind.REVEAL, Kind.ORBIT, Kind.CAMERA), List.of(Kind.CHASE, Kind.ORBIT), List.of(Kind.HERO));
	private static final Sequence PURSUIT = danger(List.of(Kind.CHASE, Kind.TOP, Kind.CAMERA), List.of(Kind.SIDE, Kind.PURSUIT, Kind.HUNTER), List.of(Kind.FIRST_PERSON, Kind.PURSUIT));
	private static final Sequence FIGHT = danger(List.of(Kind.CHASE, Kind.TOP, Kind.CAMERA), List.of(Kind.HUNTER, Kind.CHASE), List.of(Kind.FIRST_PERSON, Kind.CHASE));

	private static Sequence calm(List<Kind> wide, List<Kind> middle, List<Kind> close) {
		return new Sequence(List.of(new Step(wide, Size.WIDE, 7.5), new Step(middle, Size.MIDDLE, 7), new Step(close, Size.CLOSE, 6)), false);
	}

	/** Faster and faster. */
	private static Sequence danger(List<Kind> wide, List<Kind> middle, List<Kind> close) {
		return new Sequence(List.of(new Step(wide, Size.WIDE, 6), new Step(middle, Size.MIDDLE, 5), new Step(close, Size.CLOSE, 4)), true);
	}

	/** The one that fits, or null. */
	public static @Nullable Sequence of(Situation now) {
		if (now.danger()) {
			return !now.hunted() ? null : now.speed() > MOVING ? PURSUIT : FIGHT;
		}
		return now.newPlace() ? now.speed() < WALKING ? ARRIVAL : PASSING : now.speed() < WALKING ? REST : null;
	}
}
