package ghostcam.core.director;

import ghostcam.core.director.Sequence.Size;
import ghostcam.core.director.Sequence.Step;
import ghostcam.core.director.Shot.End;
import ghostcam.core.director.Shot.Kind;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/** Decides when the automatic camera cuts, and to what. */
public final class ShotPicker {
	/** No shot is shorter, unless it is spoiled. */
	static final double SHORTEST = 3;
	/** How long a spoiled shot is kept: a pillar that passes by is no reason to cut. */
	static final double SPOILED = 1;
	/** The same for one that has only just begun: a cut after a cut is worse. */
	static final double SPOILED_EARLY = 1.6;
	/** The number of the camera in a room that nobody placed. It is no more than a change, so it has a pause and is less likely. */
	public static final int ROOM_CAMERA = 1000;
	static final double ROOM_CAMERA_PAUSE = 25;
	/** A calm shot is on for this long before a room or stairs end it with a cut. */
	static final double SETTLED = 5;
	/** The same before one from beside the way does. */
	static final double SETTLED_CHASE = 7;
	/** Seconds until the viewer is shown again what the target sees. */
	static final double SPOTTED_PAUSE = 10;
	/** Seconds until something else is tried again where only the eyes have room. */
	static final double RETRY = 1;
	/** Seconds between two hunter shots. */
	static final double HUNTER_PAUSE = 25;
	/** Seconds between two first person shots: in and out of the eyes again and again, nobody knows where they are. */
	static final double EYES_PAUSE = 55;
	/** How much of the last {@link #EYES_WINDOW} seconds may be first person, unless nothing else has room, and how long one is that must be. */
	static final double EYES_SHARE = 0.12;
	static final double EYES_WINDOW = 60;
	private static final double EYES_MUST = 3.5;
	/** And no such shot is longer: from outside one sees more. */
	private static final double EYES_MOST = 5;
	/** For so long the eyes wait for a shot that lasts. */
	static final double EYES_WAIT = 4.5;
	/** Blocks a second up or down that are stairs, how long a shot of them stays after them, and at most. */
	static final double STAIRS = 1;
	/** A shot that is ruined within this many seconds has failed. */
	private static final double FAILS = 1.5;
	/** For so many seconds after such a failure somebody on the move is only followed: in a winding place the next one would fail too. */
	static final double WARY = 20;
	static final double STAIRS_PAST = 1.5;
	private static final double STAIRS_MOST = 14;
	/** A surprise is over soon, so it need not wait as long; and it is one only if it is rare. */
	static final double SURPRISE_WAIT = 1;
	/** But no picture is shorter than this only because another one would be good too. A chase that goes on is still the same picture. */
	static final double PICTURE = 2;
	/** The same for what the target has seen itself, after a shot that needs time to be understood. */
	private static final double RARE_WAIT = 2.5;
	static final double SURPRISE_PAUSE = 20;
	/** Seconds in the eyes after which the mob's are a change. */
	static final double LONG_IN_THE_EYES = 8;
	/** Seconds between two shots that draw attention to the camera. */
	static final double SHOWY_PAUSE = 45;
	static final double CRANE_PAUSE = 30;
	/** Seconds until the target is shown together with something again, and how long that is at least. */
	static final double TOGETHER_PAUSE = 14;
	static final double HESITATES_PAUSE = 25;
	private static final double TOGETHER_MIN = 3;
	/** Seconds between two shots of each of these kinds. */
	static final double FLY_BY_PAUSE = 24;
	static final double DOORWAY_PAUSE = 20;
	static final double LOW_PAUSE = 25;
	static final double CLOSE_UP_PAUSE = 20;
	/** Seconds from any of the three from places beside the way to the next: too many of them, and nobody follows her any more. */
	static final double RARE_PAUSE = 14;
	private static final List<Kind> RARE = List.of(Kind.DOORWAY, Kind.FLY_BY, Kind.LOW);
	private static final double CLOSE_UP = 3.2;
	/** For so long a shot goes on past its end while something may happen at any moment. */
	private static final double WAITS_FOR_IT = 3;
	/** Seconds of loose shots between two sequences. */
	private static final double LOOSE = 12;
	private static final double SURPRISE_MIN = 2.5;
	private static final double SURPRISE_MAX = 4;
	private static final double CALM_MIN = 8;
	private static final double CALM_MAX = 12;
	private static final double DANGER_MIN = 4;
	private static final double DANGER_MAX = 7;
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
	/** How many shots of each kind are tried before the last resort. */
	private static final int TRIES = 4;
	/** How many to get out of the eyes. */
	private static final int OUT_TRIES = 12;

	private record Choice(Kind kind, int camera, double weight) {
	}

	private final RandomGenerator random;
	private final boolean sequences;
	private @Nullable Shot shot;
	private double since;
	/** Until when no shot from beside is tried. */
	private double wary = Double.NEGATIVE_INFINITY;
	/** How many shots in a row were ruined as soon as they began. */
	private int failed;
	/** When it was cut to; {@link #since} is later if it was shown again. */
	private double began;
	/** When the last cut was that one saw. */
	private double cut;
	/** When the camera last did anything else than chase. */
	private double chasing;
	private boolean inDanger;
	private double fineAt;
	/** When the last shot of each kind was over. */
	private final Map<Kind, Double> ended = new EnumMap<>(Kind.class);
	/** What is left of the current sequence. */
	private final Deque<Step> steps = new ArrayDeque<>();
	private boolean stepsOfDanger;
	/** Whether the current danger has had its sequence. */
	private boolean dangerTold;
	/** What the user wants: this shot goes on, or another one comes now. */
	private boolean held;
	private boolean skips;
	/** What is not shown. The eyes still are where nothing else has room. */
	private Set<Kind> off = Set.of();
	/** How long shots are, of the normal length. */
	private double pace = 1;
	private double side = 1;
	private double sequenceEnd = Double.NEGATIVE_INFINITY;
	private double lastSurprise = Double.NEGATIVE_INFINITY;
	private double lastSpotted = Double.NEGATIVE_INFINITY;
	/** Seconds in the eyes, of which the older ones count less and less. */
	private double eyes;
	private double before = Double.NaN;
	private double climbed;
	private double roomCameraEnded = Double.NEGATIVE_INFINITY;
	/** What has had its shot and still goes on. */
	private final Set<Event> told = EnumSet.noneOf(Event.class);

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
		held = skips = false;
		failed = 0;
		steps.clear();
		told.clear();
		dangerTold = false;
		sequenceEnd = Double.NEGATIVE_INFINITY;
	}

	/** Whether the current shot goes on until this is taken back, there is a new target, or its mob is gone. */
	public void hold(boolean hold) {
		held = hold && shot != null;
	}

	public boolean holds() {
		return held;
	}

	/** Shows something else as soon as asked again, if anything else is good. It ends a hold. */
	public void skip() {
		held = false;
		skips = true;
	}

	/**
	 * What the user has chosen for good.
	 *
	 * @param off kinds that are not shown, except the target's eyes where no other shot has room, and a chase
	 * @param pace how long shots are, of the normal length
	 */
	public void wants(Set<Kind> off, double pace) {
		if (shot != null && off.contains(shot.kind()) && !this.off.contains(shot.kind())) {
			skip();
		}
		this.off = off;
		this.pace = pace;
	}

	/** Whether the shot is nothing without a mob. */
	private static boolean ofAMob(Shot shot) {
		return switch (shot.kind()) {
			case HUNTER, PURSUIT, SURPRISE, MONSTER -> true;
			case CHASE, SIDE, ORBIT, CAMERA, FIRST_PERSON, HERO, HIGH, TOP, CRANE, REVEAL, STAIRS, TOGETHER, FACE, HAND, FLY_BY, PASS_OVER, LOW, DOORWAY, SILHOUETTE -> false;
		};
	}

	/** Whether it needs more room than there is behind the target, and shows it for no other reason than to be a change. */
	private static boolean beside(Shot shot) {
		return switch (shot.kind()) {
			case SIDE, ORBIT, HERO, HIGH, TOP, CRANE, REVEAL, TOGETHER, FACE, FLY_BY, PASS_OVER, LOW, DOORWAY, SILHOUETTE -> true;
			case CAMERA -> shot.camera() == ROOM_CAMERA;
			case CHASE, STAIRS, FIRST_PERSON, HAND, HUNTER, PURSUIT, SURPRISE, MONSTER -> false;
		};
	}

	/** As the other, when every shot is good. */
	public Shot step(Situation now, double seconds) {
		return step(now, seconds, s -> true);
	}

	/** As the other, when a good shot also lasts. */
	public Shot step(Situation now, double seconds, Predicate<Shot> good) {
		return step(now, seconds, good, s -> true);
	}

	/** As the other, when every shot shows the mob. */
	public Shot step(Situation now, double seconds, Predicate<Shot> good, Predicate<Shot> lasts) {
		return step(now, seconds, good, lasts, s -> true);
	}

	/**
	 * The shot to show at this time. A new object is a cut.
	 *
	 * @param good whether a shot would show the target well now
	 * @param lasts whether a good shot will still do so in a while
	 * @param showsMob whether it has the mob that is after the target in the picture, now and in a while
	 */
	public Shot step(Situation now, double seconds, Predicate<Shot> good, Predicate<Shot> lasts, Predicate<Shot> showsMob) {
		Predicate<Shot> wanted = s -> s.kind() == Kind.CHASE || !off.contains(s.kind());
		// From beside a fall there is hardly time to see who falls.
		Predicate<Shot> keepsUp = s -> !now.falls() || s.follows() || s.kind() == Kind.FIRST_PERSON;
		// The shot that ends right now may be the one that failed.
		Predicate<Shot> careful = s -> seconds >= wary || now.speed() < WALKING || !beside(s);
		// Only what shows the mob says why there is a cut. The mob's own eyes need not.
		Predicate<Shot> tells = s -> !now.danger() || s.follows() || s.kind() == Kind.HUNTER || showsMob.test(s);
		Predicate<Shot> safe = wanted.and(careful).and(lasts);
		return decide(now, seconds, wanted.and(keepsUp).and(good), safe.and(tells), safe);
	}

	/** @param happens as {@code lasts}, for what shows something that has just happened to the target */
	private Shot decide(Situation now, double seconds, Predicate<Shot> good, Predicate<Shot> lasts, Predicate<Shot> happens) {
		if (!now.spoiled()) {
			fineAt = seconds;
		}
		if (Math.abs(now.climb()) >= STAIRS) {
			climbed = seconds;
		}
		told.retainAll(now.events());
		double passed = Double.isNaN(before) ? 0 : Math.max(0, seconds - before);
		before = seconds;
		eyes = eyes * Math.exp(-passed / EYES_WINDOW) + (shot != null && shot.kind() == Kind.FIRST_PERSON ? passed : 0);
		boolean skip = skips && shot != null;
		skips = false;
		if (held && !(now.ruined() && ofAMob(shot))) {
			return shot;
		}
		held = false;
		if (skip) {
			steps.clear();
		}
		Shot unseen = surprises(now, seconds) ? surprised(now.surprise()) : null;
		// One that a wall ends in a moment only confuses. Maybe there is room soon.
		boolean surprise = unseen != null && lasts.test(unseen);
		Shot entrance = surprise ? null : spotted(now, seconds, lasts);
		if (entrance == null && !surprise) {
			entrance = entrance(now, seconds, good.and(lasts));
		}
		if (entrance == null && !surprise) {
			entrance = together(now, seconds, good.and(lasts));
		}
		if (entrance == null && !surprise) {
			entrance = reaction(now, seconds, good.and(happens));
		}
		if (entrance == null && !surprise) {
			entrance = chance(now, seconds, good.and(lasts));
		}
		if (shot != null && !surprise && entrance == null && !skip && !over(now, seconds)) {
			return shot;
		}
		Shot before = shot;
		if (shot != null) {
			ended.put(shot.kind(), seconds);
			if (shot.camera() == ROOM_CAMERA) {
				roomCameraEnded = seconds;
			}
		}
		if (shot != null && beside(shot) && !skip && seconds - began < SHORTEST && (now.ruined() || now.spoiled() || now.lost())) {
			wary = seconds + WARY;
		}
		failed = now.ruined() && seconds - began < FAILS ? failed + 1 : 0;
		// What fails at once looked good too. So the same is not tried again, and after the second time only the eyes are left.
		good = skip ? good.and(s -> s.kind() != before.kind()) : good;
		Predicate<Shot> other = failed == 0 ? good : good.and(s -> failed == 1 && !(s.follows() && before.follows()));
		shot = surprise ? unseen : entrance != null ? entrance : pick(now, seconds, other, other.and(lasts));
		if (surprise) {
			lastSurprise = seconds;
		}
		if (shot != before) {
			began = seconds;
			if (!shot.continues(before)) {
				chasing = cut = seconds;
			}
		}
		// The same shot again is no cut.
		since = shot == before ? seconds - shot.seconds() + RETRY : seconds;
		fineAt = seconds;
		inDanger = now.danger();
		return shot;
	}

	private boolean surprises(Situation now, double seconds) {
		return now.surprise() != null && seconds - lastSurprise >= SURPRISE_PAUSE
				&& seconds - lastSpotted >= SPOTTED_PAUSE
				&& (shot == null || shot.kind() != Kind.HUNTER && shot.kind() != Kind.PURSUIT && seconds - since >= SURPRISE_WAIT);
	}

	/** The target has seen a mob and may turn round at any moment: the viewer must see it now to know why. Null if there is nothing to show. */
	private @Nullable Shot spotted(Situation now, double seconds, Predicate<Shot> lasts) {
		if (now.spotted() == null || seconds - lastSpotted < SPOTTED_PAUSE || shot != null && (seconds - cut < PICTURE || seconds - began < (shot.kind() == Kind.FLY_BY || shot.kind() == Kind.DOORWAY ? RARE_WAIT : SURPRISE_WAIT) || switch (shot.kind()) {
			case HUNTER, PURSUIT, SURPRISE, MONSTER, FIRST_PERSON -> true;
			case CHASE, SIDE, ORBIT, CAMERA, HERO, HIGH, TOP, CRANE, REVEAL, STAIRS, TOGETHER, FACE, HAND, FLY_BY, PASS_OVER, LOW, DOORWAY, SILHOUETTE -> false;
		})) {
			return null;
		}
		double length = between(SURPRISE_MIN, SURPRISE_MAX);
		// Over the shoulder, or else with the target's own eyes, but not again and again.
		Shot next = now.spotted().yawOffset() == null ? null : new Shot(Kind.SURPRISE, 0, now.spotted().yawOffset(), Ambush.DISTANCE, Ambush.HEIGHT, 0, length);
		if (next == null || !lasts.test(next)) {
			if (off.contains(Kind.FIRST_PERSON) || eyes >= EYES_SHARE * EYES_WINDOW || seconds - ended.getOrDefault(Kind.FIRST_PERSON, Double.NEGATIVE_INFINITY) < EYES_PAUSE) {
				return null;
			}
			next = new Shot(Kind.FIRST_PERSON, 0, 0, 0, 0, 0, length);
		}
		lastSpotted = seconds;
		steps.clear();
		return next;
	}

	/** The target and what makes it do what it does. */
	private @Nullable Shot together(Situation now, double seconds, Predicate<Shot> good) {
		if (now.point() == null || now.point().yawOffset() == null || shot != null && (seconds - began < SHORTEST || ofAMob(shot))) {
			return null;
		}
		boolean hesitates = now.point().reason() == Point.Reason.HESITATES;
		if (hesitates && now.danger() || seconds - ended.getOrDefault(Kind.TOGETHER, Double.NEGATIVE_INFINITY) < (hesitates ? HESITATES_PAUSE : TOGETHER_PAUSE)) {
			return null;
		}
		Shot next = new Shot(Kind.TOGETHER, 0, now.point().yawOffset(), Ambush.DISTANCE, Ambush.HEIGHT, 0, between(TOGETHER_MIN, SURPRISE_MAX));
		if (shot != null && shot.kind() == Kind.TOGETHER || !good.test(next)) {
			return null;
		}
		steps.clear();
		return next;
	}

	/** A chase is left for a rare shot as soon as there is a place for it: in a while there is none. */
	private @Nullable Shot chance(Situation now, double seconds, Predicate<Shot> good) {
		if (shot == null || shot.kind() != Kind.CHASE || seconds - chasing < SETTLED_CHASE * pace || now.near() || now.hunted() || now.speed() < WALKING) {
			return null;
		}
		double way = random.nextBoolean() ? 1 : -1;
		for (Kind kind : RARE) {
			if ((kind != Kind.LOW || now.speed() >= RUNNING) && rested(kind, seconds)) {
				Shot next = shape(new Choice(kind, 0, 1), now, null, way, CALM_MIN);
				if (good.test(next)) {
					steps.clear();
					return next;
				}
			}
		}
		return null;
	}

	private Shot surprised(Surprise surprise) {
		double length = between(SURPRISE_MIN, SURPRISE_MAX);
		return surprise.yawOffset() == null ? new Shot(Kind.HUNTER, 0, 0, 0, 0, 0, length)
				: new Shot(Kind.SURPRISE, 0, surprise.yawOffset(), Ambush.DISTANCE, Ambush.HEIGHT, 0, length);
	}

	/** A big mob is shown as soon as it comes, unless a shot of it is on already. */
	private @Nullable Shot entrance(Situation now, double seconds, Predicate<Shot> good) {
		if (now.entrance() == null || shot != null && (seconds - began < SHORTEST || ofAMob(shot))) {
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

	/** What has just happened, or stairs, seen as they are seen best; null if there is nothing or it would look bad. */
	private @Nullable Shot reaction(Situation now, double seconds, Predicate<Shot> good) {
		boolean soon = shot != null && seconds - began < SHORTEST;
		boolean settled = shot == null || seconds - began >= SETTLED * pace;
		if (shot != null && ofAMob(shot)) {
			return null;
		}
		double way = random.nextBoolean() ? 1 : -1;
		for (Event event : now.events()) {
			if (soon || event == Event.ROOM && !settled || told.contains(event) || now.danger() && event != Event.WEAK && (event != Event.HURT || now.hunted())) {
				continue;
			}
			for (Shot next : switch (event) {
				case ROOM -> room(now, seconds, way);
				case FOUND -> List.of(near(Kind.FACE, now, way, CLOSE_UP), near(Kind.HERO, now, way, 4), near(Kind.HERO, now, -way, 4), near(Kind.ORBIT, now, way, 4), near(Kind.ORBIT, now, -way, 4));
				case USES -> List.of(new Shot(Kind.HAND, 0, way, 0, 0, 0, CLOSE_UP));
				case HURT -> List.of(near(Kind.FACE, now, way, CLOSE_UP), near(Kind.FACE, now, -way, CLOSE_UP));
				case WEAK -> List.of(near(Kind.FACE, now, way, CLOSE_UP), near(Kind.HERO, now, way, 4), near(Kind.HERO, now, -way, 4), near(Kind.CHASE, now, way, 5));
			}) {
				if ((next.kind() != Kind.FACE || now.speed() < WALKING) && good.test(next)) {
					told.add(event);
					steps.clear();
					return next;
				}
			}
		}
		// A chase only moves on into it, so it need not wait.
		if (Math.abs(now.climb()) >= STAIRS && !now.danger() && (shot == null || shot.kind() != Kind.STAIRS && (settled || shot.follows()))) {
			boolean up = now.climb() > 0;
			Shot next = new Shot(Kind.STAIRS, 0, 0, up ? 3.6 : 4.4, up ? 0.2 : 1.1, 0, STAIRS_MOST, new End(up ? 4.6 : 3.4, up ? 0.3 : 0.8));
			if (good.test(next)) {
				steps.clear();
				return next;
			}
		}
		return null;
	}

	private Shot near(Kind kind, Situation now, double side, double length) {
		return shape(new Choice(kind, 0, 1), now, Size.CLOSE, side, length);
	}

	/** The cameras that may be used now. */
	private List<Integer> cameras(Situation now, double seconds) {
		return now.cameras().stream().filter(c -> c != ROOM_CAMERA || seconds - roomCameraEnded >= ROOM_CAMERA_PAUSE).toList();
	}

	private List<Shot> room(Situation now, double seconds, double side) {
		var shots = new ArrayList<Shot>();
		double length = paced(between(CALM_MIN, CALM_MAX));
		cameras(now, seconds).forEach(c -> shots.add(new Shot(Kind.CAMERA, c, 0, 0, 0, 0, length)));
		shots.add(crane(side * between(15, 50), between(4.5, 6.5), side * CRANE_TURN, true, length));
		shots.add(shape(new Choice(Kind.CHASE, 0, 1), now, Size.WIDE, side, length));
		return shots;
	}

	private boolean over(Situation now, double seconds) {
		double shown = seconds - since;
		if (seconds - fineAt >= (seconds - began < SHORTEST ? SPOILED_EARLY : SPOILED) || now.ruined() || now.lost()) {
			return true;
		}
		if (shot.kind() == Kind.STAIRS && !now.danger()) {
			return seconds - began >= SHORTEST && seconds - climbed >= STAIRS_PAST || shown >= shot.seconds();
		}
		boolean newDanger = now.danger() && !inDanger;
		// Nobody cuts away while she is in the air over the lava.
		return shown >= (newDanger ? SHORTEST : shot.seconds()) + (now.near() ? WAITS_FOR_IT : 0);
	}

	private Shot pick(Situation now, double seconds, Predicate<Shot> good, Predicate<Shot> best) {
		if (shot != null && shot.kind() == Kind.STAIRS && !now.danger()) {
			// From the stairs it goes on without a cut.
			for (Shot chase : chases(now, length(now))) {
				if (best.test(chase)) {
					return chase;
				}
			}
		}
		if (failed > 0 && !shot.follows()) {
			// Where that had no room, a chase has: another short one would be worse.
			for (Shot chase : chases(now, length(now))) {
				if (best.test(chase)) {
					return chase;
				}
			}
		}
		Shot planned = planned(now, seconds, best);
		if (planned != null) {
			return planned;
		}
		List<Choice> from = choices(now, seconds, List.of(Kind.values()));
		if (from.isEmpty()) {
			// There is always a chase, even twice.
			from = List.of(new Choice(Kind.CHASE, 0, 1));
		}
		double length = length(now);
		var left = new ArrayList<>(from);
		var tries = new EnumMap<Kind, Integer>(Kind.class);
		for (int i = 0; !left.isEmpty(); i++) {
			Choice choice = choose(left);
			Shot next = shape(choice, now, null, random.nextBoolean() ? 1 : -1, length);
			// The eyes are always good: they are chosen, or they are not, but never because something else was not.
			if ((i == 0 || next.kind() != Kind.FIRST_PERSON) && best.test(next)) {
				return next;
			}
			// The next one may be, from another angle. But what never is leaves the others their turn.
			if (next.kind() == Kind.CAMERA || next.kind() == Kind.FIRST_PERSON || tries.merge(next.kind(), 1, Integer::sum) >= TRIES) {
				left.remove(choice);
			}
		}
		// A chase goes on into another one without a cut. In a narrow passage only the middle is free, and under a low ceiling only the lower part.
		boolean inTheEyes = shot != null && shot.kind() == Kind.FIRST_PERSON;
		// The eyes are not left for one that is over in a moment, or they would be back at once. But not for ever.
		Predicate<Shot> enough = inTheEyes && seconds - began < EYES_WAIT ? best : good;
		for (Shot chase : chases(now, length)) {
			if (enough.test(chase)) {
				return chase;
			}
		}
		// A chase that shows the target at all is better than the eyes for a moment: round the next corner it is good again.
		if (shot != null && !inTheEyes && shot.kind() != Kind.HUNTER && (shot.kind() == Kind.CHASE || !off.contains(shot.kind())) && (!now.spoiled() || shot.follows()) && !now.ruined()) {
			return shot;
		}
		// Whoever has turned and comes at the camera is seen from the front.
		if (!inTheEyes) {
			for (Shot front : fronts(length)) {
				if (good.test(front)) {
					return front;
				}
			}
		}
		if (inTheEyes) {
			for (int i = 0; i < OUT_TRIES; i++) {
				Shot next = shape(choose(from), now, null, random.nextBoolean() ? 1 : -1, length);
				if (enough.test(next)) {
					return next;
				}
			}
		} else {
			return new Shot(Kind.FIRST_PERSON, 0, 0, 0, 0, 0, Math.min(length, EYES_MUST));
		}
		Shot hunter = new Shot(Kind.HUNTER, 0, 0, 0, 0, 0, length);
		if (now.hunted() && now.entrance() == null && seconds - began >= LONG_IN_THE_EYES && seconds - ended.getOrDefault(Kind.HUNTER, Double.NEGATIVE_INFINITY) >= HUNTER_PAUSE && good.test(hunter)) {
			return hunter;
		}
		return shot;
	}

	/** Chases to try, the last ones for narrow and low places. */
	private List<Shot> chases(Situation now, double length) {
		var chases = new ArrayList<Shot>();
		for (int i = 0; i < STEP_TRIES; i++) {
			chases.add(shape(new Choice(Kind.CHASE, 0, 1), now, null, random.nextBoolean() ? 1 : -1, length));
		}
		for (double height : new double[] {1.2, 0.3}) {
			chases.add(new Shot(Kind.CHASE, 0, 0, 4, height, 0, length, new End(3.2, height)));
		}
		chases.add(new Shot(Kind.CHASE, 0, 0, CLOSE, 1, 0, length, new End(2.8, 0.7)));
		return chases;
	}

	/** Shots from ahead of the target to try, which go along with it. */
	private List<Shot> fronts(double length) {
		var fronts = new ArrayList<Shot>();
		int side = random.nextBoolean() ? 1 : -1;
		for (double distance : new double[] {4.5, 3.2}) {
			for (double yaw : new double[] {side * 155, side * -155, side * 172}) {
				fronts.add(new Shot(Kind.HERO, 0, yaw, distance, 0.2, 0, length, new End(distance * 0.8, 0.1)));
			}
		}
		return fronts;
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
			sequenceEnd = seconds + paced(step.seconds());
			List<Choice> from = choices(now, seconds, step.kinds());
			for (int i = 0; i < STEP_TRIES && !from.isEmpty(); i++) {
				Shot next = shape(choose(from), now, step.size(), side, paced(step.seconds()));
				if (good.test(next)) {
					return next;
				}
			}
			if (stepsOfDanger && step.size() == Size.CLOSE) {
				Shot chase = shape(new Choice(Kind.CHASE, 0, 1), now, Size.CLOSE, side, paced(step.seconds()));
				if (good.test(chase)) {
					return chase;
				}
			}
		}
		return null;
	}

	private double length(Situation now) {
		return paced(now.danger() ? between(DANGER_MIN, DANGER_MAX) : between(CALM_MIN, CALM_MAX));
	}

	private double paced(double length) {
		return Math.max(Math.min(length, SHORTEST), length * pace);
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
			if (kind != Kind.CHASE && off.contains(kind)) {
				continue;
			}
			if (kind == Kind.CAMERA) {
				List<Integer> cameras = cameras(now, seconds);
				double shares = IntStream.rangeClosed(1, cameras.size()).mapToDouble(i -> 1.0 / i).sum();
				for (int i = 0; i < cameras.size(); i++) {
					// The second is half as likely as the first, and so on.
					double weight = (now.danger() ? 1.0 : 4.0) / (i + 1) / shares;
					choices.add(new Choice(kind, cameras.get(i), cameras.get(i) == ROOM_CAMERA ? weight / 2 : weight));
				}
			} else if (rested(kind, seconds) && (kind != Kind.FIRST_PERSON || eyes < EYES_SHARE * EYES_WINDOW)) {
				choices.add(new Choice(kind, 0, weight(kind, now)));
			}
		}
		// At the beginning nobody knows yet whether the target stays where it is.
		choices.removeIf(c -> c.kind() == Kind.REVEAL && shot == null && sequences);
		// Whose eyes were those? And a film does not begin with a stranger's, nor does it show those of a mob that nobody has seen yet.
		choices.removeIf(c -> c.kind() == Kind.HUNTER && (shot == null || now.entrance() != null || shot.kind() == Kind.FIRST_PERSON) || c.kind() == Kind.FIRST_PERSON && shot != null && shot.kind() == Kind.HUNTER);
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
			case TOP -> danger ? now.hunted() ? 1 : 0 : 0.5;
			case FIRST_PERSON -> danger ? 2 : 0.4;
			case PURSUIT -> danger && now.hunted() && speed > MOVING ? 6 : 0;
			case HUNTER -> danger && now.hunted() ? 2 : 0;
			case FLY_BY -> speed < WALKING ? 0 : danger ? 1 : 3;
			case LOW -> speed < RUNNING ? 0 : danger ? 2 : 3;
			case PASS_OVER -> danger || speed < WALKING ? 0 : 1.5;
			case DOORWAY -> speed < WALKING ? 0 : danger ? 1 : 4;
			case SILHOUETTE -> now.backlit() == null || danger ? 0 : 4;
			case FACE -> danger || speed >= WALKING ? 0 : 1.5;
			case CAMERA, SURPRISE, MONSTER, STAIRS, TOGETHER, HAND -> 0;
		};
	}

	/** Whether it is long enough ago that one of this kind was shown, or another one from beside the way. */
	private boolean rested(Kind kind, double seconds) {
		if (RARE.contains(kind) && RARE.stream().anyMatch(k -> seconds - ended.getOrDefault(k, Double.NEGATIVE_INFINITY) < RARE_PAUSE)) {
			return false;
		}
		return seconds - ended.getOrDefault(kind, Double.NEGATIVE_INFINITY) >= pause(kind);
	}

	/** Seconds from one shot of a kind to the next. */
	private static double pause(Kind kind) {
		return switch (kind) {
			case HUNTER -> HUNTER_PAUSE;
			case FIRST_PERSON -> EYES_PAUSE;
			case TOP, REVEAL -> SHOWY_PAUSE;
			case CRANE -> CRANE_PAUSE;
			case FLY_BY -> FLY_BY_PAUSE;
			case DOORWAY -> DOORWAY_PAUSE;
			case LOW -> LOW_PAUSE;
			case FACE -> CLOSE_UP_PAUSE;
			case PASS_OVER, SILHOUETTE -> SHOWY_PAUSE;
			case CHASE, SIDE, ORBIT, CAMERA, SURPRISE, PURSUIT, HERO, HIGH, MONSTER, STAIRS, TOGETHER, HAND -> 0;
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
			// Whoever runs gets away from the camera a little; to anybody else it comes nearer.
			case CHASE -> switch (size == null ? random.nextInt(3) : wide ? 1 : close ? 0 : 2) {
				case 0 -> new Shot(c.kind(), 0, side * between(5, 20), CLOSE, 1, side * between(1, 2), length, new End(2.7, 0.5));
				case 1 -> new Shot(c.kind(), 0, side * between(0, 15), 8, 3, side * between(1, 2), length, new End(5.5, 1.4));
				default -> now.speed() > RUNNING - 0.5 ? new Shot(c.kind(), 0, side * between(10, 25), 3.6, 0.6, side * between(1, 2), length, new End(5.2, 1.2))
						: new Shot(c.kind(), 0, side * between(10, 25), 4.6, 0.1, side * between(1, 2), length, new End(3.4, 0.4));
			};
			case SIDE -> new Shot(c.kind(), 0, side * between(95, 115), close ? 3 : 4.6, close ? 0.2 : 0.5, side * between(1.5, 3), length, new End(close ? 2.5 : 3.7, 0.2));
			case PURSUIT -> new Shot(c.kind(), 0, side * between(155, 170), close ? 3.3 : 5.2, close ? 0.4 : 0.9, 0, length, new End(close ? 2.7 : 4.1, 0.3));
			case ORBIT -> new Shot(c.kind(), 0, side * (close ? between(120, 160) : between(20, size == null ? 160 : 100)), wide ? 7 : close ? 3 : size == Size.MIDDLE ? 4.5 : between(4, 7),
					close ? 0.3 : between(0.5, 2.5), side * ORBIT_TURN, length);
			case HERO -> new Shot(c.kind(), 0, side * between(135, 155), close ? 2.6 : 3.4, close ? -0.5 : -0.9, side * between(0.5, 1.5), length, new End(close ? 2.1 : 2.6, close ? -0.2 : -0.5));
			case HIGH -> new Shot(c.kind(), 0, side * between(20, 70), between(11, 15), between(8, 11), side * HIGH_TURN, length);
			case TOP -> new Shot(c.kind(), 0, side * between(0, 60), 0.4, between(7, 10), side * TOP_TURN, length);
			case CRANE -> crane(side * between(15, 50), between(4.5, 8.5), side * CRANE_TURN, now.newPlace(), Math.max(length, 6));
			case REVEAL -> new Shot(c.kind(), 0, side, 0, 0, 0, Math.min(length, 6));
			case FIRST_PERSON -> new Shot(c.kind(), 0, 0, 0, 0, 0, Math.min(length, EYES_MOST));
			// Over soon after it has come by.
			case FLY_BY, DOORWAY -> new Shot(c.kind(), 0, side, 0, 0, 0, 4.5);
			case PASS_OVER -> new Shot(c.kind(), 0, side * 24, 4.4, 0.7, 0, Math.min(length, 6), new End(3.4, 0.2));
			case LOW -> new Shot(c.kind(), 0, side * between(12, 72), 2.7, -1.15, side * between(1, 2), Math.min(length, 5));
			case FACE -> new Shot(c.kind(), 0, side * between(140, 165), 2.4, 0, side, Math.min(length, 4));
			case SILHOUETTE -> new Shot(c.kind(), 0, now.backlit() == null ? 0 : now.backlit(), 4.2, -0.1, 0, Math.min(length, 6));
			case CAMERA, HUNTER, SURPRISE, MONSTER, STAIRS, TOGETHER, HAND -> new Shot(c.kind(), c.camera(), 0, 0, 0, 0, length);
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
