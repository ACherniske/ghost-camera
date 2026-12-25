package ghostcam.core.director;

import ghostcam.core.director.Sequence.Size;
import ghostcam.core.director.Sequence.Step;
import ghostcam.core.director.Shot.End;
import ghostcam.core.director.Shot.Kind;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/** Decides when the automatic camera cuts, and to what. */
public final class ShotPicker {
	/** No shot is shorter, unless it is spoiled. */
	static final double SHORTEST = 2;
	/** How long a spoiled shot is kept: a pillar that passes by is no reason to cut. */
	static final double SPOILED = 0.7;
	/** The same for a ruined one: just not for a single frame. */
	static final double RUINED = 0.2;
	/** Seconds between two hunter shots. */
	static final double HUNTER_PAUSE = 25;
	/** Seconds between two first person shots: in and out of the eyes again and again, nobody knows where they are. */
	static final double EYES_PAUSE = 12;
	/** A surprise is over soon, so it need not wait as long; and it is one only if it is rare. */
	static final double SURPRISE_WAIT = 1;
	static final double SURPRISE_PAUSE = 20;
	/** Seconds between two shots that draw attention to the camera. */
	static final double SHOWY_PAUSE = 25;
	static final double CRANE_PAUSE = 30;
	/** Seconds of loose shots between two sequences. */
	private static final double LOOSE = 12;
	private static final double SURPRISE_MIN = 2.5;
	private static final double SURPRISE_MAX = 4;
	private static final double CALM_MIN = 5;
	private static final double CALM_MAX = 9;
	private static final double DANGER_MIN = 2.5;
	private static final double DANGER_MAX = 4.5;
	/** Slower than this, a target stands about; faster, a shot from the side moves along with it. */
	private static final double MOVING = 1;
	private static final double WALKING = 3;
	private static final double RUNNING = 5;
	private static final double CLOSE = 3.5;
	private static final double ORBIT_TURN = 12;
	private static final double HIGH_TURN = 5;
	private static final double TOP_TURN = 4;
	private static final double CRANE_TURN = 3;
	/** A big mob is seen from this far above its feet. */
	private static final double GROUND = 0.4;
	/** The same where grass and flowers stand. */
	private static final double ABOVE_PLANTS = 1.1;
	/** How many shots of a step are tried before it is skipped. */
	private static final int STEP_TRIES = 6;
	/** How many shots are tried before the last resort. */
	private static final int TRIES = 12;

	private record Choice(Kind kind, int camera, double weight) {
	}

	private final RandomGenerator random;
	private final boolean sequences;
	private @Nullable Shot shot;
	private double since;
	private boolean inDanger;
	private double fineAt;
	private double bearableAt;
	/** When the last shot of each kind was over. */
	private final Map<Kind, Double> ended = new EnumMap<>(Kind.class);
	/** What is left of the current sequence. */
	private final Deque<Step> steps = new ArrayDeque<>();
	private boolean stepsOfDanger;
	/** Whether the current danger has had its sequence. */
	private boolean dangerTold;
	private double side = 1;
	private double sequenceEnd = Double.NEGATIVE_INFINITY;
	private double lastSurprise = Double.NEGATIVE_INFINITY;

	public ShotPicker(RandomGenerator random) {
		this(random, true);
	}

	/** @param sequences whether shots are put together, or else each is chosen by itself */
	public ShotPicker(RandomGenerator random, boolean sequences) {
		this.random = random;
		this.sequences = sequences;
	}

	/** Forgets the current shot, as for a new target. The pauses between hunter shots and surprises go on. */
	public void reset() {
		shot = null;
		steps.clear();
		dangerTold = false;
		sequenceEnd = Double.NEGATIVE_INFINITY;
	}

	/** As the other, when every shot is good. */
	public Shot step(Situation now, double seconds) {
		return step(now, seconds, s -> true);
	}

	/** The shot to show at this time. A new object is a cut. {@code good} tells whether a shot would show the target well now. */
	public Shot step(Situation now, double seconds, Predicate<Shot> good) {
		if (!now.spoiled()) {
			fineAt = seconds;
		}
		if (!now.ruined()) {
			bearableAt = seconds;
		}
		boolean surprise = surprises(now, seconds);
		Shot entrance = surprise ? null : entrance(now, seconds, good);
		if (shot != null && !surprise && entrance == null && !over(now, seconds)) {
			return shot;
		}
		if (shot != null) {
			ended.put(shot.kind(), seconds);
		}
		shot = surprise ? surprised(now.surprise()) : entrance != null ? entrance : pick(now, seconds, good);
		if (surprise) {
			lastSurprise = seconds;
		}
		since = seconds;
		fineAt = seconds;
		bearableAt = seconds;
		inDanger = now.danger();
		return shot;
	}

	private boolean surprises(Situation now, double seconds) {
		return now.surprise() != null && seconds - lastSurprise >= SURPRISE_PAUSE
				&& (shot == null || shot.kind() != Kind.HUNTER && shot.kind() != Kind.PURSUIT && seconds - since >= SURPRISE_WAIT);
	}

	private Shot surprised(Surprise surprise) {
		double length = between(SURPRISE_MIN, SURPRISE_MAX);
		return surprise.yawOffset() == null ? new Shot(Kind.HUNTER, 0, 0, 0, 0, 0, length)
				: new Shot(Kind.SURPRISE, 0, surprise.yawOffset(), Ambush.DISTANCE, Ambush.HEIGHT, 0, length);
	}

	/** A big mob is shown as soon as it comes, unless a shot of it is on already. */
	private @Nullable Shot entrance(Situation now, double seconds, Predicate<Shot> good) {
		if (now.entrance() == null || shot != null && (seconds - since < SURPRISE_WAIT || switch (shot.kind()) {
			case HUNTER, PURSUIT, SURPRISE, MONSTER -> true;
			case CHASE, SIDE, ORBIT, CAMERA, FIRST_PERSON, HERO, HIGH, TOP, CRANE, REVEAL -> false;
		})) {
			return null;
		}
		double eyes = now.entrance().eyeHeight();
		double near = 1.5 * eyes + 0.8;
		double first = random.nextBoolean() ? 1 : -1;
		for (double above : new double[] {GROUND, ABOVE_PLANTS}) {
			for (double way : new double[] {first, -first}) {
				Shot next = new Shot(Kind.MONSTER, 0, way * between(150, 168), near * 1.4, above - eyes, 0, between(SURPRISE_MIN, SURPRISE_MAX), new End(near, above - eyes));
				if (good.test(next)) {
					return next;
				}
			}
		}
		return null;
	}

	private boolean over(Situation now, double seconds) {
		double shown = seconds - since;
		if (seconds - fineAt >= SPOILED || seconds - bearableAt >= RUINED) {
			return true;
		}
		boolean newDanger = now.danger() && !inDanger;
		return shown >= (newDanger ? SHORTEST : shot.seconds());
	}

	private Shot pick(Situation now, double seconds, Predicate<Shot> good) {
		Shot planned = planned(now, seconds, good);
		if (planned != null) {
			return planned;
		}
		List<Choice> from = choices(now, seconds, List.of(Kind.values()));
		if (from.isEmpty()) {
			// There is always a chase, even twice.
			from = List.of(new Choice(Kind.CHASE, 0, 1));
		}
		for (int i = 0; i < TRIES; i++) {
			Shot next = shape(choose(from), now, null, random.nextBoolean() ? 1 : -1, length(now));
			if (good.test(next)) {
				return next;
			}
		}
		double length = length(now);
		// In a narrow passage only the middle of it is free.
		Shot straight = new Shot(Kind.CHASE, 0, 0, 4, 1.2, 0, length);
		if ((shot == null || shot.kind() != Kind.CHASE) && good.test(straight)) {
			return straight;
		}
		// The eyes are never in a wall, and right behind the target there is nearly always room.
		return shot == null || shot.kind() != Kind.FIRST_PERSON ? new Shot(Kind.FIRST_PERSON, 0, 0, 0, 0, 0, length)
				: new Shot(Kind.CHASE, 0, 0, CLOSE, 1, 0, length);
	}

	/** The next shot of a sequence, or null. A step that would look bad is skipped. */
	private @Nullable Shot planned(Situation now, double seconds, Predicate<Shot> good) {
		dangerTold &= now.danger();
		if (stepsOfDanger != now.danger()) {
			steps.clear();
		}
		if (sequences && steps.isEmpty() && (now.danger() && !dangerTold || seconds - sequenceEnd >= LOOSE)) {
			Sequence next = Sequence.of(now);
			if (next != null) {
				steps.addAll(next.steps());
				stepsOfDanger = next.danger();
				dangerTold = next.danger();
				side = random.nextBoolean() ? 1 : -1;
			}
		}
		while (!steps.isEmpty()) {
			Step step = steps.removeFirst();
			sequenceEnd = seconds + step.seconds();
			List<Choice> from = choices(now, seconds, step.kinds());
			for (int i = 0; i < STEP_TRIES && !from.isEmpty(); i++) {
				Shot next = shape(choose(from), now, step.size(), side, step.seconds());
				if (good.test(next)) {
					return next;
				}
			}
		}
		return null;
	}

	private double length(Situation now) {
		return now.danger() ? between(DANGER_MIN, DANGER_MAX) : between(CALM_MIN, CALM_MAX);
	}

	private Choice choose(List<Choice> from) {
		double at = random.nextDouble() * from.stream().mapToDouble(Choice::weight).sum();
		for (Choice c : from) {
			at -= c.weight();
			if (at < 0) {
				return c;
			}
		}
		return from.getLast();
	}

	/** Those of the kinds that fit now, without the one shown last. */
	private List<Choice> choices(Situation now, double seconds, List<Kind> kinds) {
		var choices = new ArrayList<Choice>();
		for (Kind kind : kinds) {
			if (kind == Kind.CAMERA) {
				double shares = IntStream.rangeClosed(1, now.cameras().size()).mapToDouble(i -> 1.0 / i).sum();
				for (int i = 0; i < now.cameras().size(); i++) {
					// The second is half as likely as the first, and so on.
					choices.add(new Choice(kind, now.cameras().get(i), (now.danger() ? 1.0 : 4.0) / (i + 1) / shares));
				}
			} else if (seconds - ended.getOrDefault(kind, Double.NEGATIVE_INFINITY) >= pause(kind)) {
				choices.add(new Choice(kind, 0, weight(kind, now)));
			}
		}
		choices.removeIf(c -> c.weight() == 0 || shot != null && c.kind() == shot.kind() && c.camera() == shot.camera());
		return choices;
	}

	/** How often a kind is chosen, or 0 if it does not fit. */
	private static double weight(Kind kind, Situation now) {
		boolean danger = now.danger();
		double speed = now.speed();
		return switch (kind) {
			case CHASE -> 3;
			case SIDE -> speed <= MOVING ? 0 : danger ? 1 : 2;
			case ORBIT -> speed < WALKING && !danger ? 2 : 0;
			case HERO -> !danger && speed < RUNNING ? 1 : 0;
			case HIGH -> !danger && now.newPlace() ? 4 : 0;
			case CRANE -> danger ? 0 : now.newPlace() ? 4 : speed < WALKING ? 1 : 0;
			case REVEAL -> !danger && speed < WALKING ? 3 : 0;
			case TOP -> danger ? now.hunted() ? 2 : 0 : 0.7;
			case FIRST_PERSON -> danger ? 4 : 1;
			case PURSUIT -> danger && now.hunted() && speed > MOVING ? 6 : 0;
			case HUNTER -> danger && now.hunted() ? 4 : 0;
			case CAMERA, SURPRISE, MONSTER -> 0;
		};
	}

	/** Seconds from one shot of a kind to the next. */
	private static double pause(Kind kind) {
		return switch (kind) {
			case HUNTER -> HUNTER_PAUSE;
			case FIRST_PERSON -> EYES_PAUSE;
			case TOP, REVEAL -> SHOWY_PAUSE;
			case CRANE -> CRANE_PAUSE;
			case CHASE, SIDE, ORBIT, CAMERA, SURPRISE, PURSUIT, HERO, HIGH, MONSTER -> 0;
		};
	}

	/**
	 * A shot of this kind.
	 *
	 * @param size how near, or null for any
	 * @param side 1 or -1: on which side of the target
	 */
	private Shot shape(Choice c, Situation now, @Nullable Size size, double side, double length) {
		boolean wide = size == Size.WIDE;
		boolean close = size == Size.CLOSE;
		return switch (c.kind()) {
			case CHASE -> switch (size == null ? random.nextInt(3) : wide ? 1 : close ? 0 : 2) {
				case 0 -> new Shot(c.kind(), 0, side * between(5, 25), CLOSE, 1, 0, length);
				case 1 -> new Shot(c.kind(), 0, side * between(0, 20), 8, 3, 0, length);
				default -> new Shot(c.kind(), 0, side * between(10, 30), 4.5, 0, 0, length);
			};
			case SIDE -> new Shot(c.kind(), 0, side * between(95, 125), close ? 3 : 4.5, close ? 0.2 : 0.5, 0, length);
			case PURSUIT -> new Shot(c.kind(), 0, side * between(155, 170), close ? 3.2 : 5, close ? 0.4 : 0.8, 0, length);
			case ORBIT -> new Shot(c.kind(), 0, side * (close ? between(120, 160) : between(20, size == null ? 160 : 100)), wide ? 7 : close ? 3 : size == Size.MIDDLE ? 4.5 : between(4, 7),
					close ? 0.3 : between(0.5, 2.5), side * ORBIT_TURN, length);
			case HERO -> new Shot(c.kind(), 0, side * between(135, 160), close ? 2.4 : 3.2, close ? -0.5 : -0.9, 0, length);
			case HIGH -> new Shot(c.kind(), 0, side * between(20, 70), between(11, 15), between(8, 11), side * HIGH_TURN, length);
			case TOP -> new Shot(c.kind(), 0, side * between(0, 60), 0.4, between(7, 10), side * TOP_TURN, length);
			case CRANE -> crane(side * between(15, 50), between(4.5, 8.5), side * CRANE_TURN, now.newPlace(), Math.max(length, 6));
			case REVEAL -> new Shot(c.kind(), 0, side, 0, 0, 0, Math.min(length, 6));
			case CAMERA, FIRST_PERSON, HUNTER, SURPRISE, MONSTER -> new Shot(c.kind(), c.camera(), 0, 0, 0, 0, length);
		};
	}

	/** Up from the target to show where it is; or, in a place not seen yet, down to the target. */
	private static Shot crane(double yaw, double height, double turn, boolean down, double length) {
		double far = height * 1.6;
		return down ? new Shot(Kind.CRANE, 0, yaw, far, height, turn, length, new End(4.5, 0.8)) : new Shot(Kind.CRANE, 0, yaw, 3.8, -0.4, turn, length, new End(far, height));
	}

	private double between(double min, double max) {
		return min + random.nextDouble() * (max - min);
	}
}
