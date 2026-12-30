package ghostcam.core.camera;

import ghostcam.core.geom.Pos;
import org.jspecify.annotations.Nullable;

/**
 * Turns a moving target into smooth camera motion. In chase and orbit it eases the point looked at, the angle and
 * the distance, so a target that turns round is swung around and not flown through. The path depends on elapsed
 * time only, not on how many frames it is split into. It knows nothing of zones: the caller's {@link Sight} can
 * end at the zone edge, which brings the camera closer and keeps the target in the middle.
 */
public final class Follow {
	public static final double MIN_DISTANCE = 2;
	public static final double MAX_DISTANCE = 32;
	private static final double NOTCH = 1.2;
	/** How far above the eyes a chase sits. */
	private static final double CHASE_HEIGHT = 1.5;
	/** Seconds in which position and rotation cover about 63% of the way, with normal smoothing. */
	private static final double POSITION_EASE = 0.15;
	private static final double ROTATION_EASE = 0.1;
	/** First person is not a camera move: only the steps in which Minecraft sends a head are softened, whatever the setting. */
	private static final double FIRST_PERSON_EASE = 0.05;
	/** The director's chase does not swing round with every look of the target. */
	private static final double STYLE_EASE = 0.6;
	/** Nor does it jump to another distance or height. */
	private static final double STYLE_MOVES = 0.7;
	private static final double TRAIL_IN = 0.3;
	private static final double TRAIL_OUT = 1;
	/** Where the way suddenly gets longer, as at a drop, a chase falls back by up to this and takes these seconds to be as fast. */
	private static final double FALLS_BACK = 1;
	private static final double PACE_EASE = 0.3;
	/** With less of the trail in sight a chase stands still and only looks, as when the target turns on the spot. */
	private static final double TRAIL_LOST = 1.5;
	/** How hard a spring pulls it on from the place where it stood, and through how many radians round the target that takes twice as long. */
	private static final double MOVES_ON = 5;
	private static final double FAR_ROUND = Math.PI;
	/** On the way round the target it goes no nearer than this. */
	private static final double ROUND = 1.2;
	/** A target that moves further than this between frames was teleported. */
	private static final double JUMP = 8;
	/** How far the camera keeps off a wall. */
	public static final double WALL_GAP = 0.3;
	/** How far beside the camera a wall already brings it in, so that it need not jump when the wall is in its way. */
	private static final double BESIDE = 0.35;
	/** Seconds in which walls bring it in, for how long it stays there, and in which it goes back: slowly, or a rough wall would shake it. */
	private static final double IN_EASE = 0.15;
	private static final double STAYS = 0.5;
	/** But it does not come nearer than this because of what is only beside it, if the way of the target is free. */
	private static final double TOO_NEAR = 1.8;
	private static final double OUT_EASE = 0.8;
	private static final double SAME = 0.01;
	/** How far above or below the eyes the director's camera may look: whoever falls would drop out of the picture. */
	private static final double OFF = 0.5;
	/** Nearer than this to right above somebody, it hardly turns round any more, or the picture would spin; and how fast it still does. */
	private static final double OVERHEAD = 0.8;
	private static final double SPINS = 4;
	/** How many degrees from the middle of the director's picture the head may be. */
	private static final double IN_PICTURE = 24;
	/** From here on it already turns a little after it, so that it does not start with a jerk. */
	private static final double NEARLY_OUT = 10;
	/** From this many degrees down that room gets smaller, and over how many more. */
	private static final double STEEP = 42;
	private static final double STEEPER = 40;
	/** This near a chase jumps with its target, or it would look at the legs; from further off it stays level. And how quickly it changes between that. */
	private static final double JUMPS_WITH = 1.3;
	private static final double STAYS_LEVEL = 2.3;
	private static final double JUMP_EASE = 0.08;
	/** How many degrees up a chase looks at most, unless the head would be out of the picture. */
	private static final double UPWARDS = 12;
	/** With less in sight the head is in a block, or a door has closed right behind it. For so many seconds a chase waits before it goes that near. */
	private static final double BLIND = WALL_GAP + 0.05;
	private static final double BLIND_WAITS = 0.6;
	/** From this part on a chase keeps to the trail where its own place is hidden. */
	private static final double MOSTLY = 0.5;
	/** Seconds in which a chase comes down to the trail where something hides the target from above it. */
	private static final double DOWN = 0.08;
	/** Seconds in which it goes higher where the target climbs, twice one after the other so that it starts softly; or where it stands and looks up at them. */
	private static final double UP = 0.13;
	private static final double STANDS_UP = 0.5;
	/** How near somebody may come to a chase that stands before it backs off, and in which seconds. */
	private static final double KEEPS_OFF = 1.9;
	private static final double BACKS_OFF = 0.12;
	/** A chase whose place moves further than this between frames does not hop there. */
	private static final double HOPS = 0.5;
	/** How many seconds ahead a camera beside its target looks for walls, and in which it learns where the target goes. */
	private static final double[] AHEAD = {0.25, 0.5};
	private static final double DRIFT_EASE = 0.2;
	/** How hard a spring pulls a chase to a place that is suddenly far off, and how near to a head it does not go on the way. */
	private static final double FLIES = 16;
	/** The same while the target is in sight: there is no hurry. And how many blocks a second faster than the target a chase goes without that. */
	private static final double DRIFTS = 6;
	private static final double RUSHES = 9;
	private static final double HEAD = 0.6;
	/** How far back on the way of the target a chase looks for a place to follow from, and in which steps. */
	private static final double WAY = 12;
	private static final double WAY_STEP = 0.4;
	/** Before it hops to a place with no free way there, it waits so many seconds: the director is to cut. */
	private static final double LOST_WAITS = 0.4;
	/** Nearer than this it does not go at more than so many blocks a second by itself: that would be right through the head. */
	private static final double THROUGH = 0.8;
	private static final double RUSHES_IN = 2.5;
	/** After so many seconds behind something it is lost too. */
	private static final double LOST_BLIND = 0.3;
	/** How many degrees a second the picture turns at most where it looks steeply up or down. */
	private static final double TURNS = 360;
	/** Seconds in which a chase tips up or down after its target, twice one after the other: on a bumpy track it does not nod at every drop. */
	private static final double TIPS = 0.25;
	private static final Pos NONE = new Pos(0, 0, 0);

	private double startDistance = ClientSettings.DEFAULTS.followDistance();
	private double distance = startDistance;
	private double positionEase = POSITION_EASE;
	private double rotationEase = ROTATION_EASE;
	/** How the director wants a chase; null for the user's own. */
	private @Nullable Style style;
	private double orbitYaw;
	private double orbitPitch;

	/** The mode, eyes and wanted angles of the last frame; mode and eyes are null before the first. */
	private @Nullable FollowMode lastMode;
	private @Nullable Pos lastEyes;
	private double lastYaw;
	private double lastPitch;

	/** The eased point that chase and orbit look at, and how far from it they are. */
	private Pos anchor = new Pos(0, 0, 0);
	private double radius;

	/** How far from the eyes walls let the camera be, the nearest of the last moments and eased; infinite if there are none. */
	private double tight = Double.POSITIVE_INFINITY;
	private double reach = Double.POSITIVE_INFINITY;
	private double tightFor;

	/** The way the target came, and how much a chase keeps to it: 0 is not at all. */
	private @Nullable Trail trail;
	private double onTrail;
	/** How far back on it the target is in sight, now and eased; and how high above it the camera is. */
	private double trailSight;
	private double trailBack;
	/** How far the target had gone on the trail, and how fast it lately goes. */
	private double gone;
	private double pace;
	private double rise;
	private double rising;
	private double lift;
	/** Where a chase would look if it did not keep to the trail. */
	private double aimYaw;
	private double aimPitch;
	private boolean aimed;
	/** Whether it stands still. */
	private boolean stands;
	/** How far it still is from where it would be if it had not stood or hopped: round the target, away from it, and up; and how hard it is pulled there. */
	private boolean glides;
	private final Spring swing = new Spring();
	private final Spring far = new Spring();
	private final Spring high = new Spring();
	private double glide;
	/** Where the camera was from the eyes in the frame before the last, and how long the last one took. */
	private @Nullable Pos wasOff;
	private double wasFor;
	/** Where the chase of the last frame would have been without that. */
	private Pos place = NONE;
	/** Blocks a second that the target goes to the sides. */
	private Pos drift = NONE;
	private double blind;
	/** How far a chase that flies to its place still is from there; null if it does not. */
	private @Nullable Pos flight;
	private Pos flightSpeed = NONE;
	private double hopeless;
	private double crosses;
	private boolean lost;
	/** How much of a jump the camera goes along with, how much higher it is by that, and where it is then. */
	private double jumps;
	private double raised;
	private Pos raisedTo = NONE;
	/** For how many more seconds a chase stays down on the trail. */
	private double down;
	/** How far down it looks, eased once and twice; NaN right after a cut. */
	private double tips = Double.NaN;
	private double tipped;
	/** Where the last picture would have looked without that; NaN if it does not matter. */
	private double untipped = Double.NaN;
	/** Whether the last picture was turned to keep the head in it, so that its angles are not those of the chase. */
	private boolean turned;

	/**
	 * What is followed, with Minecraft's angles.
	 *
	 * @param eyes where they are without jumps
	 * @param head where they really are
	 */
	public record Target(Pos eyes, float yaw, float pitch, Pos head) {
		public Target(Pos eyes, float yaw, float pitch) {
			this(eyes, yaw, pitch, eyes);
		}
	}

	/**
	 * A chase as the director wants it.
	 *
	 * @param yaw degrees round the target, away from right behind it
	 * @param height blocks above the eyes
	 */
	public record Style(double yaw, double distance, double height) {
	}

	/** What the camera can see through. */
	public interface Sight {
		/** How far one gets from {@code from} towards {@code to}: their distance if nothing is in the way. */
		double clearDistance(Pos from, Pos to);
	}

	/** Something that is so far from its place and goes so fast, and is pulled there without swinging past. */
	private static final class Spring {
		private double off;
		private double speed;

		void start(double off, double speed) {
			this.off = off;
			this.speed = speed;
		}

		double step(double pull, double seconds) {
			double part = (speed + pull * off) * seconds;
			double left = Math.exp(-pull * seconds);
			off = (off + part) * left;
			speed = (speed - pull * part) * left;
			return off;
		}
	}

	/** Where the camera is {@code seconds} after {@code current}. */
	public CameraPose frame(FollowMode mode, CameraPose shownLast, Target target, double seconds, Sight sight) {
		CameraPose current = raised > 0 && shownLast.pos().equals(raisedTo) ? higher(shownLast, -raised) : shownLast;
		Pos moved = style != null && mode == FollowMode.CHASE && lastMode == mode && lastEyes != null && distance(lastEyes, target.eyes()) <= JUMP ? minus(target.eyes(), lastEyes) : null;
		Pos off = moved == null ? null : minus(current.pos(), lastEyes);
		boolean waits = waits(mode, current, target.eyes(), seconds, sight);
		lost = false;
		CameraPose next = waits ? waiting(current, target.eyes(), sight) : follow(mode, current, target, seconds, sight);
		if (moved == null || waits || stands) {
			flight = null;
			lost = waits && blind > LOST_BLIND && next == current;
		} else {
			next = flying(current, next, target.eyes(), moved, off, seconds, sight);
			boolean through = distance(next.pos(), target.eyes()) < THROUGH && distance(current.pos(), target.eyes()) - distance(next.pos(), target.eyes()) > RUSHES_IN * seconds
					&& free(target.eyes(), current.pos(), sight);
			crosses = through ? crosses + seconds : 0;
			if (through && crosses < LOST_WAITS) {
				next = current;
				lost = true;
			}
		}
		wasOff = off;
		wasFor = seconds;
		if (style == null || mode != FollowMode.CHASE) {
			jumps = raised = 0;
			turned = false;
			tips = untipped = Double.NaN;
			return next;
		}
		CameraPose level = next.pitch() >= -UPWARDS ? next : new CameraPose(next.pos(), next.yaw(), (float) -UPWARDS);
		CameraPose calm = calm(level, moved == null, seconds);
		CameraPose up = higher(calm, raise(next.pos(), target, moved == null, seconds, sight));
		CameraPose shown = inPicture(up, target.head());
		turned = level != next || shown != up;
		untipped = turned ? Double.NaN : next.pitch();
		return shown;
	}

	private CameraPose calm(CameraPose pose, boolean cut, double seconds) {
		if (cut || Double.isNaN(tips)) {
			tips = tipped = pose.pitch();
			return pose;
		}
		double left = Math.exp(-seconds / TIPS);
		tips = pose.pitch() + (tips - pose.pitch()) * left;
		tipped = tips + (tipped - tips) * left;
		return new CameraPose(pose.pos(), pose.yaw(), (float) tipped);
	}

	/** How much higher the camera is because the target jumps right before it. */
	private double raise(Pos at, Target target, boolean cut, double seconds, Sight sight) {
		double near = Math.clamp((STAYS_LEVEL - distance(at, target.eyes())) / (STAYS_LEVEL - JUMPS_WITH), 0, 1);
		jumps = cut ? near : near + (jumps - near) * Math.exp(-seconds / JUMP_EASE);
		double wanted = Math.max(0, target.head().y() - target.eyes().y()) * jumps;
		raised = wanted < SAME ? 0 : Math.clamp(sight.clearDistance(at, new Pos(at.x(), at.y() + wanted + WALL_GAP, at.z())) - WALL_GAP, 0, wanted);
		raisedTo = new Pos(at.x(), at.y() + raised, at.z());
		return raised;
	}

	private static CameraPose higher(CameraPose pose, double by) {
		return by == 0 ? pose : new CameraPose(new Pos(pose.pos().x(), pose.pos().y() + by, pose.pos().z()), pose.yaw(), pose.pitch());
	}

	/** Whether a chase has no way to where it should be. It soon hops there, so that a cut now is better. */
	public boolean lost() {
		return lost;
	}

	/** On a free way to a place that is suddenly far off, quickly but in no hop, even if a corner hides the target for that moment. */
	private CameraPose flying(CameraPose current, CameraPose next, Pos eyes, Pos moved, Pos was, double seconds, Sight sight) {
		Pos way = minus(next.pos(), current.pos());
		if (flight == null && Math.min(distance(way, NONE), distance(way, moved)) <= RUSHES * seconds) {
			hopeless = 0;
			return next;
		}
		Pos from = minus(plus(current.pos(), moved), next.pos());
		if (flight == null) {
			flight = from;
			flightSpeed = wasOff == null || wasFor <= 0 ? NONE : slower(new Pos((was.x() - wasOff.x()) / wasFor, (was.y() - wasOff.y()) / wasFor, (was.z() - wasOff.z()) / wasFor));
		} else if (distance(flight, from) > RUSHES * seconds) {
			// Now it is another place again.
			flight = from;
		}
		double pull = clear(eyes, current.pos(), sight) == Double.POSITIVE_INFINITY ? DRIFTS : FLIES;
		double left = Math.exp(-seconds * pull);
		Pos part = new Pos((flightSpeed.x() + flight.x() * pull) * seconds, (flightSpeed.y() + flight.y() * pull) * seconds, (flightSpeed.z() + flight.z() * pull) * seconds);
		Pos off = new Pos((flight.x() + part.x()) * left, (flight.y() + part.y()) * left, (flight.z() + part.z()) * left);
		Pos at = plus(next.pos(), off);
		boolean far = distance(way, NONE) > 2 * HOPS;
		boolean arrives = distance(off, NONE) < SAME;
		boolean blocked = !free(current.pos(), next.pos(), sight) || far && past(current.pos(), next.pos(), eyes) < HEAD;
		if (arrives && !blocked) {
			// However far that is: somebody who falls gets blocks further between two pictures.
			flight = null;
			hopeless = 0;
			return next;
		}
		if (!blocked && !free(current.pos(), at, sight)) {
			// The curve it flies cuts an edge, as of a floor, and inside that it would see no way on: it goes straight.
			at = along(current.pos(), next.pos(), Math.clamp(1 - distance(off, NONE) / distance(way, NONE), 0, 1));
			off = minus(at, next.pos());
		}
		if (blocked) {
			flight = null;
			Pos on = !arrives ? onTheWay(current.pos(), eyes, (RUSHES + distance(moved, NONE) / Math.max(seconds, 1e-6)) * seconds, sight) : null;
			if (on != null) {
				hopeless = 0;
				// The wall it goes round is none beside its place.
				reach = tight = Double.POSITIVE_INFINITY;
				return lookingAt(on, current.yaw(), next.yaw(), next.pitch(), false, seconds);
			}
			hopeless += seconds;
			lost = far && hopeless < LOST_WAITS;
			return lost ? current : next;
		}
		flightSpeed = new Pos((flightSpeed.x() - part.x() * pull) * left, (flightSpeed.y() - part.y() * pull) * left, (flightSpeed.z() - part.z() * pull) * left);
		flight = off;
		return lookingAt(at, current.yaw(), next.yaw(), next.pitch(), false, seconds);
	}

	/** This far on from a place towards the way the target went, where that leads to it in the open, as over the edge of a shaft; or null. */
	private @Nullable Pos onTheWay(Pos from, Pos eyes, double step, Sight sight) {
		if (trail == null || onTrail < MOSTLY) {
			return null;
		}
		Pos before = eyes;
		double least = Math.max(HEAD, trailBack - WAY_STEP);
		for (double back = WAY_STEP; back <= WAY && trail.reaches(back); back += WAY_STEP) {
			Pos on = trail.back(eyes, back);
			if (!free(before, on, sight)) {
				return null;
			}
			if (back >= least && free(from, on, sight)) {
				double far = distance(from, on);
				return far <= step ? on : along(from, on, step / far);
			}
			before = on;
		}
		return null;
	}

	/** Two pictures at almost the same moment would make it a thousand blocks a second. */
	private static Pos slower(Pos speed) {
		double fast = distance(speed, NONE);
		return fast <= RUSHES ? speed : along(NONE, speed, RUSHES / fast);
	}

	private static boolean free(Pos from, Pos to, Sight sight) {
		return sight.clearDistance(from, to) >= distance(from, to) - SAME;
	}

	/** How near one gets to a place on the way between two others, not counting their ends. */
	private static double past(Pos from, Pos to, Pos at) {
		Pos way = minus(to, from);
		Pos there = minus(at, from);
		double part = (way.x() * there.x() + way.y() * there.y() + way.z() * there.z()) / Math.max(SAME, way.x() * way.x() + way.y() * way.y() + way.z() * way.z());
		return part <= 0 || part >= 1 ? Double.POSITIVE_INFINITY : distance(at, along(from, to, part));
	}

	/**
	 * Whether there is no better place for now: the head is in a block, as happens on a ride, or right before one; or a chase
	 * on the trail has lost both that and the target, as when a trapdoor shuts behind them. That is soon over.
	 */
	private boolean waits(FollowMode mode, CameraPose current, Pos eyes, double seconds, Sight sight) {
		if (style == null || mode != FollowMode.CHASE || lastMode != mode || lastEyes == null || distance(lastEyes, eyes) > JUMP || distance(eyes, current.pos()) < WALL_GAP
				|| !blind(current, eyes, sight) && !(trail != null && onTrail >= MOSTLY && trailSight < TRAIL_LOST && clear(eyes, current.pos(), sight) != Double.POSITIVE_INFINITY)) {
			blind = 0;
			return false;
		}
		blind += seconds;
		return blind < BLIND_WAITS;
	}

	private static boolean blind(CameraPose current, Pos eyes, Sight sight) {
		return sight.clearDistance(eyes, current.pos()) <= BLIND;
	}

	/** On a level ride it goes on beside them, or else it stays where it is. */
	private CameraPose waiting(CameraPose current, Pos eyes, Sight sight) {
		Pos way = minus(eyes, lastEyes);
		boolean rides = blind(current, eyes, sight) && Math.abs(way.y()) < SAME;
		anchor = plus(anchor, way);
		lastEyes = eyes;
		return rides ? new CameraPose(plus(current.pos(), way), current.yaw(), current.pitch()) : current;
	}

	/** Turned as little as needed to have this place in the picture. */
	private static CameraPose inPicture(CameraPose pose, Pos at) {
		Pos way = minus(at, pose.pos());
		double far = Math.hypot(Math.hypot(way.x(), way.y()), way.z());
		if (far < WALL_GAP) {
			return pose;
		}
		double yaw = Math.toRadians(pose.yaw());
		double pitch = Math.toRadians(pose.pitch());
		Pos look = new Pos(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
		double off = Math.acos(Math.clamp((look.x() * way.x() + look.y() * way.y() + look.z() * way.z()) / far, -1, 1));
		// Straight down there is no smooth way after them, so there it stays the edge.
		double steep = Math.clamp((Math.abs(pose.pitch()) - STEEP) / STEEPER, 0, 1);
		double soft = Math.toRadians(NEARLY_OUT + (IN_PICTURE - 1 - NEARLY_OUT) * steep);
		double room = Math.toRadians(IN_PICTURE - NEARLY_OUT);
		double most = soft + room * (1 - Math.exp(-(off - soft) / room));
		if (off <= soft || Math.sin(off) < 1e-6) {
			return pose;
		}
		// On the shortest way from where it looks to there.
		double from = Math.sin(most) / Math.sin(off);
		double to = Math.sin(off - most) / Math.sin(off);
		double x = look.x() * from + way.x() / far * to;
		double y = look.y() * from + way.y() / far * to;
		double z = look.z() * from + way.z() / far * to;
		return new CameraPose(pose.pos(), (float) Math.toDegrees(Math.atan2(-x, z)), (float) -Math.toDegrees(Math.atan2(y, Math.hypot(x, z))));
	}

	private CameraPose follow(FollowMode mode, CameraPose current, Target target, double seconds, Sight sight) {
		Pos eyes = target.eyes();
		boolean entered = mode != lastMode;
		boolean cut = lastEyes == null || distance(lastEyes, eyes) > JUMP || entered && mode == FollowMode.FIRST_PERSON;
		Pos moved = cut ? NONE : minus(eyes, lastEyes);
		if (cut || entered) {
			drift = NONE;
		} else if (seconds > 0) {
			double learns = 1 - Math.exp(-seconds / DRIFT_EASE);
			drift = new Pos(drift.x() + (moved.x() / seconds - drift.x()) * learns, 0, drift.z() + (moved.z() / seconds - drift.z()) * learns);
		}
		if (entered && mode == FollowMode.ORBIT) {
			orbitYaw = current.yaw();
			orbitPitch = current.pitch();
		}

		double yaw = target.yaw();
		double pitch = target.pitch();
		double behind = style == null ? distance : style.distance();
		double height = style == null ? CHASE_HEIGHT : style.height();
		if (mode == FollowMode.CHASE) {
			yaw += style == null ? 0 : style.yaw();
			pitch = Math.toDegrees(Math.atan2(height, behind));
		} else if (mode == FollowMode.ORBIT) {
			yaw = orbitYaw;
			pitch = orbitPitch;
		} else if (mode == FollowMode.LOOK_AT) {
			double x = eyes.x() - current.pos().x();
			double y = eyes.y() - current.pos().y();
			double z = eyes.z() - current.pos().z();
			boolean inside = x == 0 && y == 0 && z == 0;
			yaw = inside ? current.yaw() : Math.toDegrees(Math.atan2(-x, z));
			pitch = inside ? current.pitch() : -Math.toDegrees(Math.atan2(y, Math.hypot(x, z)));
		}

		double wantedRadius = mode == FollowMode.CHASE ? Math.hypot(behind, height) : behind;
		if (cut) {
			anchor = eyes;
			radius = wantedRadius;
		} else {
			if (entered) {
				// Glide from where the camera is now.
				anchor = lastEyes;
				radius = distance(current.pos(), lastEyes);
			}
			anchor = new Pos(
					ease(anchor.x(), lastEyes.x(), eyes.x(), seconds, positionEase),
					ease(anchor.y(), lastEyes.y(), eyes.y(), seconds, positionEase),
					ease(anchor.z(), lastEyes.z(), eyes.z(), seconds, positionEase));
			if (style != null) {
				anchor = new Pos(anchor.x(), Math.clamp(anchor.y(), eyes.y() - OFF, eyes.y() + OFF), anchor.z());
			}
			radius = ease(radius, wantedRadius, wantedRadius, seconds, style != null && mode == FollowMode.CHASE ? STYLE_MOVES : positionEase);
		}
		double turnEase = mode == FollowMode.FIRST_PERSON ? FIRST_PERSON_EASE : style != null && mode == FollowMode.CHASE ? STYLE_EASE : rotationEase;
		boolean goesOn = (aimed || turned) && !entered;
		double easedYaw = cut ? yaw : easeAngle(goesOn ? aimYaw : current.yaw(), lastYaw, yaw, seconds, turnEase);
		double easedPitch = cut ? pitch : ease(goesOn ? aimPitch : entered || Double.isNaN(untipped) ? current.pitch() : untipped, lastPitch, pitch, seconds, turnEase);
		aimYaw = easedYaw;
		aimPitch = easedPitch;
		boolean wasAimed = aimed;
		aimed = mode == FollowMode.CHASE && trail != null && onTrail > 0;
		if (cut) {
			reach = tight = Double.POSITIVE_INFINITY;
		}
		boolean stood = stands;
		stands = mode == FollowMode.CHASE && !cut && !entered && trail != null && trailSight < TRAIL_LOST && (stood || wasAimed)
				&& clear(eyes, current.pos(), sight) == Double.POSITIVE_INFINITY;
		if (cut || entered) {
			glides = false;
			down = 0;
		}
		lastMode = mode;
		lastEyes = eyes;
		lastYaw = yaw;
		lastPitch = pitch;

		if (stands) {
			aimed = false;
			return lookingAt(standing(current.pos(), eyes, seconds, sight), current.yaw(), easedYaw, easedPitch, cut, seconds);
		}
		CameraPose next = onItsWay(mode, current, eyes, easedYaw, easedPitch, behind, height, cut || !wasAimed, seconds, sight);
		boolean hops = style != null && aimed && wasAimed && !stood && distance(minus(next.pos(), place), moved) > HOPS;
		place = next.pos();
		if ((stood || hops) && !cut && !entered) {
			glideFrom(minus(plus(current.pos(), moved), eyes), minus(next.pos(), eyes));
			if (stood) {
				reach = tight = Double.POSITIVE_INFINITY;
			}
		}
		if (!glides) {
			return next;
		}
		Pos off = minus(next.pos(), eyes);
		double round = Math.atan2(off.z(), off.x()) + swing.step(glide, seconds);
		double least = Math.hypot(off.x(), off.z());
		double away = Math.max(Math.min(least, ROUND), least + far.step(glide, seconds));
		Pos at = new Pos(eyes.x() + Math.cos(round) * away, next.pos().y() + high.step(glide, seconds), eyes.z() + Math.sin(round) * away);
		double room = clear(eyes, at, sight);
		if (room != Double.POSITIVE_INFINITY && room >= ROUND) {
			// A wall is beside the way round: it goes round nearer to the target.
			at = along(eyes, at, room / distance(eyes, at));
			glides = sight.clearDistance(current.pos(), at) >= distance(current.pos(), at) - SAME;
		} else {
			glides = room == Double.POSITIVE_INFINITY && distance(at, next.pos()) >= SAME;
		}
		if (!glides) {
			return next;
		}
		return lookingAt(at, current.yaw(), easedYaw, easedPitch, cut, seconds);
	}

	/** Goes on from one place to another, both as seen from the eyes: round the target, not through it, and as fast at first as it already goes. */
	private void glideFrom(Pos from, Pos to) {
		glides = true;
		double way = Math.atan2(from.z(), from.x());
		double away = Math.hypot(from.x(), from.z());
		double round = Math.IEEEremainder(way - Math.atan2(to.z(), to.x()), 2 * Math.PI);
		double turns = 0;
		double leaves = 0;
		double rises = 0;
		if (wasOff != null && wasFor > 0) {
			double fastest = RUSHES / Math.max(away, 1);
			turns = Math.clamp(Math.IEEEremainder(way - Math.atan2(wasOff.z(), wasOff.x()), 2 * Math.PI) / wasFor, -fastest, fastest);
			leaves = Math.clamp((away - Math.hypot(wasOff.x(), wasOff.z())) / wasFor, -RUSHES, RUSHES);
			rises = Math.clamp((from.y() - wasOff.y()) / wasFor, -RUSHES, RUSHES);
		}
		if (Math.abs(round) > Math.PI / 2 && turns * round > 0 && Math.abs(turns) > 1) {
			// It is already on the way round the other side.
			round -= Math.signum(round) * 2 * Math.PI;
		}
		glide = MOVES_ON / (1 + Math.abs(round) / FAR_ROUND);
		swing.start(round, turns);
		far.start(away - Math.hypot(to.x(), to.z()), leaves);
		high.start(from.y() - to.y(), rises);
	}

	/** Where a chase that has stopped is: out of the way of whoever comes at it, and no lower than the eyes if there is room, as nobody looks good from below. */
	private static Pos standing(Pos from, Pos eyes, double seconds, Sight sight) {
		Pos at = from;
		double away = Math.hypot(from.x() - eyes.x(), from.z() - eyes.z());
		if (distance(from, eyes) < KEEPS_OFF && away > SAME) {
			double back = (KEEPS_OFF - away) * (1 - Math.exp(-seconds / BACKS_OFF));
			Pos way = new Pos((from.x() - eyes.x()) / away, 0, (from.z() - eyes.z()) / away);
			Pos off = new Pos(from.x() + way.x() * back, from.y(), from.z() + way.z() * back);
			boolean free = sight.clearDistance(from, new Pos(off.x() + way.x() * WALL_GAP, off.y(), off.z() + way.z() * WALL_GAP)) >= back + WALL_GAP - SAME;
			at = free && clear(eyes, off, sight) == Double.POSITIVE_INFINITY ? off : from;
		}
		double up = (eyes.y() - at.y()) * (1 - Math.exp(-seconds / STANDS_UP));
		Pos higher = new Pos(at.x(), at.y() + up, at.z());
		boolean room = up > 0 && sight.clearDistance(at, new Pos(at.x(), at.y() + up + WALL_GAP, at.z())) >= up + WALL_GAP - SAME;
		return room && clear(eyes, higher, sight) == Double.POSITIVE_INFINITY ? higher : at;
	}

	private CameraPose onItsWay(FollowMode mode, CameraPose current, Pos eyes, double easedYaw, double easedPitch, double behind, double height, boolean starts, double seconds, Sight sight) {
		if (aimed) {
			Pos off = straightBehind(easedYaw, easedPitch);
			double most = Math.min(behind, trailSight);
			trailBack = starts ? most : ease(trailBack, most, most, seconds, most < trailBack ? TRAIL_IN : TRAIL_OUT);
			double way = trail.gone(eyes);
			double step = way - gone;
			gone = way;
			if (starts || Math.abs(step) > JUMP) {
				pace = Double.NaN;
			} else if (seconds > 0) {
				pace = Double.isNaN(pace) ? step / seconds : pace + (step / seconds - pace) * (1 - Math.exp(-seconds / PACE_EASE));
				double sudden = step - pace * seconds;
				double end = sudden > 0 ? Math.max(trailBack, Math.min(most + FALLS_BACK, trailSight)) : Math.min(trailBack, most);
				trailBack = sudden > 0 ? Math.min(trailBack + sudden, end) : Math.max(trailBack + sudden, end);
			}
			// Where something hides the target from above its trail, the camera comes down to it: better than right into the face.
			double high = down > 0 ? 0 : height + lift;
			boolean climbs = !starts && lift > 0 && high > rise;
			rising = climbs ? ease(rising, high, high, seconds, UP) : rise;
			rise = starts ? height + lift : climbs ? ease(rise, rising, rising, seconds, UP) : ease(rise, high, high, seconds, down > 0 ? DOWN : STYLE_MOVES);
			Pos on = trail.back(eyes, trailBack);
			Pos wanted = along(off, new Pos(on.x(), on.y() + rise, on.z()), onTrail);
			boolean hidden = onTrail >= MOSTLY && trailSight >= TRAIL_LOST
					&& (clear(eyes, wanted, sight) != Double.POSITIVE_INFINITY || tight < Math.min(TOO_NEAR, distance(eyes, on)));
			down = hidden ? STAYS : down - seconds;
			if (down > 0 && onTrail >= MOSTLY) {
				reach = tight = Double.POSITIVE_INFINITY;
				if (trailBack > trailSight && clear(eyes, on, sight) != Double.POSITIVE_INFINITY) {
					trailBack = trailSight;
					on = trail.back(eyes, trailBack);
				}
				double room = rise <= 0 ? 0 : Math.max(0, sight.clearDistance(on, new Pos(on.x(), on.y() + rise + WALL_GAP, on.z())) - WALL_GAP);
				return lookingAt(new Pos(on.x(), on.y() + Math.min(rise, room), on.z()), starts ? (float) easedYaw : current.yaw(), easedYaw, easedPitch, starts, seconds);
			}
			Pos at = inSight(eyes, wanted, seconds, sight);
			return lookingAt(at, starts ? (float) easedYaw : current.yaw(), easedYaw, easedPitch, starts, seconds);
		}
		Pos at = switch (mode) {
			case CHASE, ORBIT -> inSight(eyes, straightBehind(easedYaw, easedPitch), seconds, sight);
			case LOOK_AT -> current.pos();
			case FIRST_PERSON -> eyes;
		};
		return new CameraPose(at, (float) easedYaw, (float) easedPitch);
	}

	/** At this place, looking at the target; with these angles if it is right there. From above, it keeps the way it was turned. */
	private CameraPose lookingAt(Pos at, float before, double yaw, double pitch, boolean cut, double seconds) {
		if (distance(at, anchor) < SAME) {
			return new CameraPose(at, (float) yaw, (float) pitch);
		}
		double away = Math.hypot(anchor.x() - at.x(), anchor.z() - at.z());
		double there = away < SAME ? before : Math.toDegrees(Math.atan2(at.x() - anchor.x(), anchor.z() - at.z()));
		if (away < OVERHEAD && !cut) {
			double part = away / OVERHEAD;
			there = before + Math.IEEEremainder(there - before, 360) * (1 - Math.exp(-seconds * SPINS * part * part / (1 - part)));
		}
		if (away < Math.abs(at.y() - anchor.y()) && !cut) {
			there = before + Math.clamp(Math.IEEEremainder(there - before, 360), -TURNS * seconds, TURNS * seconds);
		}
		return new CameraPose(at, (float) there, (float) Math.toDegrees(Math.atan2(at.y() - anchor.y(), away)));
	}

	private static Pos plus(Pos a, Pos b) {
		return new Pos(a.x() + b.x(), a.y() + b.y(), a.z() + b.z());
	}

	private static Pos minus(Pos a, Pos b) {
		return new Pos(a.x() - b.x(), a.y() - b.y(), a.z() - b.z());
	}

	/** Turns an orbit by degrees. */
	public void orbit(double dYaw, double dPitch) {
		orbitYaw += dYaw;
		orbitPitch = Math.clamp(orbitPitch + dPitch, -90, 90);
	}

	/** Has an orbit look down by this many degrees. */
	public void tilt(double pitch) {
		orbitPitch = pitch;
	}

	/** Changes the distance by scroll-wheel notches; positive is closer. */
	public void zoom(int notches) {
		distance = Math.clamp(distance * Math.pow(NOTCH, -notches), MIN_DISTANCE, MAX_DISTANCE);
	}

	/** Follows at this distance from now on, unless it was the start distance already: then the wheel may have changed it since. */
	public void setStartDistance(double startDistance) {
		if (startDistance != this.startDistance) {
			this.startDistance = startDistance;
			distance = startDistance;
		}
	}

	/** Chases and orbits like this from now on; null goes back to the user's own distance. */
	public void setStyle(@Nullable Style style) {
		this.style = style;
	}

	/** 1 is normal, 0 keeps up with every move at once. */
	public void setSmoothing(double smoothing) {
		positionEase = POSITION_EASE * smoothing;
		rotationEase = ROTATION_EASE * smoothing;
	}

	/** Forgets the target, so the next frame is a cut. The distance stays. */
	public void reset() {
		lastMode = null;
		lastEyes = null;
		aimed = stands = turned = glides = false;
		flight = wasOff = null;
		lost = false;
		hopeless = crosses = jumps = raised = 0;
		tips = untipped = Double.NaN;
		reach = tight = Double.POSITIVE_INFINITY;
	}

	/**
	 * Has a chase keep to the way the target came.
	 *
	 * @param part 1 is right on it, 0 straight behind the target
	 * @param sight how many blocks back on it the target is still in sight
	 * @param lift how much higher than it wants there is room for: on the way up a camera would look up from down below
	 */
	public void setTrail(@Nullable Trail trail, double part, double sight, double lift) {
		this.lift = lift;
		this.trail = trail;
		onTrail = part;
		trailSight = sight;
	}

	/** The point {@code radius} behind the anchor. */
	private Pos straightBehind(double yaw, double pitch) {
		double yawRad = Math.toRadians(yaw);
		double pitchRad = Math.toRadians(pitch);
		return new Pos(
				anchor.x() + Math.sin(yawRad) * Math.cos(pitchRad) * radius,
				anchor.y() + Math.sin(pitchRad) * radius,
				anchor.z() - Math.cos(yawRad) * Math.cos(pitchRad) * radius);
	}

	/** This place, or nearer to the eyes if something hides them from there or soon will. */
	private Pos inSight(Pos eyes, Pos at, double seconds, Sight sight) {
		double length = distance(eyes, at);
		if (length == 0) {
			return at;
		}
		double hard = clear(eyes, at, sight);
		double x = (at.x() - eyes.x()) / length;
		double z = (at.z() - eyes.z()) / length;
		double soft = Math.min(hard, Math.min(
				Math.min(clear(eyes, new Pos(at.x() - z * BESIDE, at.y(), at.z() + x * BESIDE), sight), clear(eyes, new Pos(at.x() + z * BESIDE, at.y(), at.z() - x * BESIDE), sight)),
				Math.min(clear(eyes, new Pos(at.x(), at.y() + BESIDE, at.z()), sight), clear(eyes, new Pos(at.x(), at.y() - BESIDE, at.z()), sight))));
		if (style != null && !aimed) {
			for (double soon : AHEAD) {
				Pos way = new Pos(drift.x() * soon, 0, drift.z() * soon);
				Pos then = plus(eyes, way);
				// Past a wall right ahead nobody knows where it turns.
				if (sight.clearDistance(eyes, then) >= distance(eyes, then) - SAME) {
					soft = Math.min(soft, clear(then, plus(at, way), sight));
				}
			}
		}
		boolean free = soft >= length - 1e-6;
		if (!free && soft <= tight) {
			tight = soft;
			tightFor = 0;
		} else {
			tightFor += seconds;
			if (tightFor >= STAYS) {
				tight = free ? Double.POSITIVE_INFINITY : soft;
			}
		}
		if (tight < reach || reach < length - SAME) {
			double goal = Math.min(tight, length);
			double from = Math.min(reach, length);
			reach = goal + (from - goal) * Math.exp(-seconds / (goal < from ? IN_EASE : OUT_EASE));
		} else if (tight >= length) {
			reach = Double.POSITIVE_INFINITY;
		}
		reach = Math.min(reach, hard);
		double far = Math.max(0, reach);
		return far >= length - 1e-6 ? at : along(eyes, at, far / length);
	}

	/** How far a camera gets from the eyes towards this place. It looks a little past it, for a wall it would nearly touch. */
	private static double clear(Pos eyes, Pos at, Sight sight) {
		double length = distance(eyes, at);
		double clear = sight.clearDistance(eyes, along(eyes, at, (length + WALL_GAP) / length)) - WALL_GAP;
		return clear >= length - 1e-6 ? Double.POSITIVE_INFINITY : clear;
	}

	private static Pos along(Pos from, Pos to, double part) {
		return new Pos(
				from.x() + (to.x() - from.x()) * part,
				from.y() + (to.y() - from.y()) * part,
				from.z() + (to.z() - from.z()) * part);
	}

	private static double distance(Pos a, Pos b) {
		return Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
	}

	/** As {@link #ease}, the short way round. */
	private double easeAngle(double value, double before, double now, double seconds, double ease) {
		double from = value - Math.IEEEremainder(value - before, 360);
		return ease(value, from, from + Math.IEEEremainder(now - before, 360), seconds, ease);
	}

	/**
	 * Moves {@code value} towards a goal that went evenly from {@code before} to {@code now} in this time.
	 * It is the exact integral, so frame rate does not matter.
	 */
	private static double ease(double value, double before, double now, double seconds, double ease) {
		if (seconds <= 0) {
			return value;
		}
		double lag = (now - before) / seconds * ease;
		return now - lag + (value - before + lag) * Math.exp(-seconds / ease);
	}
}
