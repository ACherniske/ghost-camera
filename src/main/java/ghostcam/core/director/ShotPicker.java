package ghostcam.core.director;

import ghostcam.core.director.Shot.Kind;
import java.util.ArrayList;
import java.util.List;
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
	/** How many shots are tried before the last resort. */
	private static final int TRIES = 12;

	private record Choice(Kind kind, int camera, double weight) {
	}

	private final RandomGenerator random;
	private @Nullable Shot shot;
	private double since;
	private boolean inDanger;
	private double fineAt;
	private double bearableAt;
	private double hunterEnd = Double.NEGATIVE_INFINITY;
	private double eyesEnd = Double.NEGATIVE_INFINITY;
	private double lastSurprise = Double.NEGATIVE_INFINITY;

	public ShotPicker(RandomGenerator random) {
		this.random = random;
	}

	/** Forgets the current shot, as for a new target. The pauses between hunter shots and surprises go on. */
	public void reset() {
		shot = null;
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
		if (shot != null && !surprise && !over(now, seconds)) {
			return shot;
		}
		if (shot != null && shot.kind() == Kind.HUNTER) {
			hunterEnd = seconds;
		}
		if (shot != null && shot.kind() == Kind.FIRST_PERSON) {
			eyesEnd = seconds;
		}
		shot = surprise ? surprised(now.surprise()) : pick(now, seconds, good);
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

	private boolean over(Situation now, double seconds) {
		double shown = seconds - since;
		if (seconds - fineAt >= SPOILED || seconds - bearableAt >= RUINED) {
			return true;
		}
		boolean newDanger = now.danger() && !inDanger;
		return shown >= (newDanger ? SHORTEST : shot.seconds());
	}

	private Shot pick(Situation now, double seconds, Predicate<Shot> good) {
		var choices = choices(now, seconds);
		var others = new ArrayList<>(choices);
		others.removeIf(c -> shot != null && c.kind() == shot.kind() && c.camera() == shot.camera());
		// A spoiled shot is not worth showing again, but there is always a chase.
		List<Choice> from = others.isEmpty() ? choices : others;
		for (int i = 0; i < TRIES; i++) {
			Shot next = shape(choose(from), length(now));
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

	private List<Choice> choices(Situation now, double seconds) {
		boolean danger = now.danger();
		var choices = new ArrayList<Choice>();
		choices.add(new Choice(Kind.CHASE, 0, 3));
		if (now.speed() > MOVING) {
			choices.add(new Choice(Kind.SIDE, 0, danger ? 1 : 2));
		}
		if (now.speed() < WALKING && !danger) {
			choices.add(new Choice(Kind.ORBIT, 0, 2));
		}
		if (!danger && now.speed() < RUNNING) {
			choices.add(new Choice(Kind.HERO, 0, 1));
		}
		if (!danger && now.newPlace()) {
			choices.add(new Choice(Kind.HIGH, 0, 6));
		}
		double shares = IntStream.rangeClosed(1, now.cameras().size()).mapToDouble(i -> 1.0 / i).sum();
		for (int i = 0; i < now.cameras().size(); i++) {
			// The second is half as likely as the first, and so on.
			choices.add(new Choice(Kind.CAMERA, now.cameras().get(i), (danger ? 1.0 : 4.0) / (i + 1) / shares));
		}
		if (seconds - eyesEnd >= EYES_PAUSE) {
			choices.add(new Choice(Kind.FIRST_PERSON, 0, danger ? 4 : 1));
		}
		if (danger && now.hunted() && now.speed() > MOVING) {
			choices.add(new Choice(Kind.PURSUIT, 0, 6));
		}
		if (danger && now.hunted() && seconds - hunterEnd >= HUNTER_PAUSE) {
			choices.add(new Choice(Kind.HUNTER, 0, 4));
		}
		return choices;
	}

	private Shot shape(Choice c, double length) {
		double side = random.nextBoolean() ? 1 : -1;
		return switch (c.kind()) {
			case CHASE -> switch (random.nextInt(3)) {
				case 0 -> new Shot(c.kind(), 0, side * between(5, 25), CLOSE, 1, 0, length);
				case 1 -> new Shot(c.kind(), 0, side * between(0, 20), 8, 3, 0, length);
				default -> new Shot(c.kind(), 0, side * between(10, 30), 4.5, 0, 0, length);
			};
			case SIDE -> new Shot(c.kind(), 0, side * between(95, 125), 4.5, 0.5, 0, length);
			case PURSUIT -> new Shot(c.kind(), 0, side * between(155, 170), 5, 0.8, 0, length);
			case ORBIT -> new Shot(c.kind(), 0, side * between(20, 160), between(4, 7), between(0.5, 2.5), side * ORBIT_TURN, length);
			case HERO -> new Shot(c.kind(), 0, side * between(135, 160), 3.2, -0.9, 0, length);
			case HIGH -> new Shot(c.kind(), 0, side * between(20, 70), between(11, 15), between(8, 11), side * HIGH_TURN, length);
			case CAMERA, FIRST_PERSON, HUNTER, SURPRISE -> new Shot(c.kind(), c.camera(), 0, 0, 0, 0, length);
		};
	}

	private double between(double min, double max) {
		return min + random.nextDouble() * (max - min);
	}
}
