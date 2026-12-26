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
	/** With less of the trail in sight a chase stands still and only looks, as when the target turns on the spot. */
	private static final double TRAIL_LOST = 1.5;
	/** Seconds in which it leaves the place where it stood. */
	private static final double MOVES_ON = 0.4;
	/** A target that moves further than this between frames was teleported. */
	private static final double JUMP = 8;
	/** How far the camera keeps off a wall. */
	public static final double WALL_GAP = 0.3;
	/** How far beside the camera a wall already brings it in, so that it need not jump when the wall is in its way. */
	private static final double BESIDE = 0.35;
	/** Seconds in which walls bring it in, for how long it stays there, and in which it goes back: slowly, or a rough wall would shake it. */
	private static final double IN_EASE = 0.15;
	private static final double STAYS = 0.5;
	private static final double OUT_EASE = 0.8;
	private static final double SAME = 0.01;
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
	private double rise;
	private double lift;
	/** Where a chase would look if it did not keep to the trail. */
	private double aimYaw;
	private double aimPitch;
	private boolean aimed;
	/** Whether it stands still, and how far it still is from where it would be if it had not. */
	private boolean stands;
	private Pos behindhand = NONE;

	/** What is followed, with Minecraft's angles. */
	public record Target(Pos eyes, float yaw, float pitch) {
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

	/** Where the camera is {@code seconds} after {@code current}. */
	public CameraPose frame(FollowMode mode, CameraPose current, Target target, double seconds, Sight sight) {
		Pos eyes = target.eyes();
		boolean entered = mode != lastMode;
		boolean cut = lastEyes == null || distance(lastEyes, eyes) > JUMP || entered && mode == FollowMode.FIRST_PERSON;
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
			radius = ease(radius, wantedRadius, wantedRadius, seconds, style != null && mode == FollowMode.CHASE ? STYLE_MOVES : positionEase);
		}
		double turnEase = mode == FollowMode.FIRST_PERSON ? FIRST_PERSON_EASE : style != null && mode == FollowMode.CHASE ? STYLE_EASE : rotationEase;
		boolean goesOn = aimed && !entered;
		double easedYaw = cut ? yaw : easeAngle(goesOn ? aimYaw : current.yaw(), lastYaw, yaw, seconds, turnEase);
		double easedPitch = cut ? pitch : ease(goesOn ? aimPitch : current.pitch(), lastPitch, pitch, seconds, turnEase);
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
			behindhand = NONE;
		}
		lastMode = mode;
		lastEyes = eyes;
		lastYaw = yaw;
		lastPitch = pitch;

		if (stands) {
			aimed = false;
			return lookingAt(current.pos(), easedYaw, easedPitch);
		}
		CameraPose next = onItsWay(mode, current, eyes, easedYaw, easedPitch, behind, height, cut || !wasAimed, seconds, sight);
		if (stood && !cut && !entered) {
			behindhand = minus(current.pos(), next.pos());
			reach = tight = Double.POSITIVE_INFINITY;
		}
		if (behindhand == NONE) {
			return next;
		}
		double left = Math.exp(-seconds / MOVES_ON);
		behindhand = new Pos(behindhand.x() * left, behindhand.y() * left, behindhand.z() * left);
		Pos at = new Pos(next.pos().x() + behindhand.x(), next.pos().y() + behindhand.y(), next.pos().z() + behindhand.z());
		if (distance(at, next.pos()) < SAME || clear(eyes, at, sight) != Double.POSITIVE_INFINITY) {
			behindhand = NONE;
			return next;
		}
		return lookingAt(at, easedYaw, easedPitch);
	}

	private CameraPose onItsWay(FollowMode mode, CameraPose current, Pos eyes, double easedYaw, double easedPitch, double behind, double height, boolean starts, double seconds, Sight sight) {
		if (aimed) {
			Pos off = straightBehind(easedYaw, easedPitch);
			double most = Math.min(behind, trailSight);
			trailBack = starts ? most : ease(trailBack, most, most, seconds, most < trailBack ? TRAIL_IN : TRAIL_OUT);
			rise = starts ? height + lift : ease(rise, height + lift, height + lift, seconds, STYLE_MOVES);
			Pos on = trail.back(eyes, trailBack);
			Pos at = inSight(eyes, along(off, new Pos(on.x(), on.y() + rise, on.z()), onTrail), seconds, sight);
			return lookingAt(at, easedYaw, easedPitch);
		}
		Pos at = switch (mode) {
			case CHASE, ORBIT -> inSight(eyes, straightBehind(easedYaw, easedPitch), seconds, sight);
			case LOOK_AT -> current.pos();
			case FIRST_PERSON -> eyes;
		};
		return new CameraPose(at, (float) easedYaw, (float) easedPitch);
	}

	/** At this place, looking at the target; with these angles if it is right there. */
	private CameraPose lookingAt(Pos at, double yaw, double pitch) {
		double away = Math.hypot(anchor.x() - at.x(), anchor.z() - at.z());
		return away < SAME ? new CameraPose(at, (float) yaw, (float) pitch)
				: new CameraPose(at, (float) Math.toDegrees(Math.atan2(at.x() - anchor.x(), anchor.z() - at.z())), (float) Math.toDegrees(Math.atan2(at.y() - anchor.y(), away)));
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
		aimed = stands = false;
		behindhand = NONE;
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
