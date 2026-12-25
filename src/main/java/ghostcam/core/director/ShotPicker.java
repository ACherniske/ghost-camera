package ghostcam.core.director;

import ghostcam.core.director.Shot.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/** Decides when the automatic camera cuts, and to what. */
public final class ShotPicker {
	/** No shot is shorter, unless it is spoiled. */
	static final double SHORTEST = 2;
	/** How long a spoiled shot is kept: a pillar that passes by is no reason to cut. */
	static final double SPOILED = 0.7;
	/** Seconds between two hunter shots. */
	static final double HUNTER_PAUSE = 25;
	private static final double CALM_MIN = 5;
	private static final double CALM_MAX = 9;
	private static final double DANGER_MIN = 2.5;
	private static final double DANGER_MAX = 4.5;
	/** Slower than this, a target stands about; faster, a shot from the side moves along with it. */
	private static final double MOVING = 1;
	private static final double WALKING = 3;
	private static final double ORBIT_TURN = 12;

	private record Choice(Kind kind, int camera, double weight) {
	}

	private final RandomGenerator random;
	private @Nullable Shot shot;
	private double since;
	private boolean inDanger;
	private double fineAt;
	private double hunterEnd = Double.NEGATIVE_INFINITY;

	public ShotPicker(RandomGenerator random) {
		this.random = random;
	}

	/** Forgets the current shot, as for a new target. The pause between hunter shots goes on. */
	public void reset() {
		shot = null;
	}

	/** The shot to show at this time. A new object is a cut. */
	public Shot step(Situation now, double seconds) {
		if (!now.spoiled()) {
			fineAt = seconds;
		}
		if (shot != null && !over(now, seconds)) {
			return shot;
		}
		if (shot != null && shot.kind() == Kind.HUNTER) {
			hunterEnd = seconds;
		}
		shot = pick(now, seconds);
		since = seconds;
		fineAt = seconds;
		inDanger = now.danger();
		return shot;
	}

	private boolean over(Situation now, double seconds) {
		double shown = seconds - since;
		if (seconds - fineAt >= SPOILED) {
			return true;
		}
		boolean newDanger = now.danger() && !inDanger;
		return shown >= (newDanger ? SHORTEST : shot.seconds());
	}

	private Shot pick(Situation now, double seconds) {
		var choices = choices(now, seconds);
		var others = new ArrayList<>(choices);
		others.removeIf(c -> shot != null && c.kind() == shot.kind() && c.camera() == shot.camera());
		// A spoiled shot is not worth showing again, but there is always a chase.
		List<Choice> from = others.isEmpty() ? choices : others;
		double at = random.nextDouble() * from.stream().mapToDouble(Choice::weight).sum();
		Choice chosen = from.getLast();
		for (Choice c : from) {
			at -= c.weight();
			if (at < 0) {
				chosen = c;
				break;
			}
		}
		double length = now.danger() ? between(DANGER_MIN, DANGER_MAX) : between(CALM_MIN, CALM_MAX);
		return shape(chosen, length);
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
		double shares = IntStream.rangeClosed(1, now.cameras().size()).mapToDouble(i -> 1.0 / i).sum();
		for (int i = 0; i < now.cameras().size(); i++) {
			// The second is half as likely as the first, and so on.
			choices.add(new Choice(Kind.CAMERA, now.cameras().get(i), (danger ? 1.0 : 4.0) / (i + 1) / shares));
		}
		choices.add(new Choice(Kind.FIRST_PERSON, 0, danger ? 4 : 1));
		if (danger && now.hunted() && seconds - hunterEnd >= HUNTER_PAUSE) {
			choices.add(new Choice(Kind.HUNTER, 0, 4));
		}
		return choices;
	}

	private Shot shape(Choice c, double length) {
		double side = random.nextBoolean() ? 1 : -1;
		return switch (c.kind()) {
			case CHASE -> switch (random.nextInt(3)) {
				case 0 -> new Shot(c.kind(), 0, side * between(5, 25), 3.5, 1, 0, length);
				case 1 -> new Shot(c.kind(), 0, side * between(0, 20), 8, 3, 0, length);
				default -> new Shot(c.kind(), 0, side * between(10, 30), 4.5, 0, 0, length);
			};
			case SIDE -> new Shot(c.kind(), 0, side * between(95, 125), 4.5, 0.5, 0, length);
			case ORBIT -> new Shot(c.kind(), 0, side * between(20, 160), between(4, 7), between(0.5, 2.5), side * ORBIT_TURN, length);
			case CAMERA, FIRST_PERSON, HUNTER -> new Shot(c.kind(), c.camera(), 0, 0, 0, 0, length);
		};
	}

	private double between(double min, double max) {
		return min + random.nextDouble() * (max - min);
	}
}
