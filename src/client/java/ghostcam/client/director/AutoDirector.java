package ghostcam.client.director;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.Keys;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.target.Targets;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.Follow;
import ghostcam.core.camera.Level;
import ghostcam.core.camera.Trail;
import ghostcam.core.director.Ambush;
import ghostcam.core.director.Climb;
import ghostcam.core.director.Danger;
import ghostcam.core.director.Entrance;
import ghostcam.core.director.Event;
import ghostcam.core.director.Framing;
import ghostcam.core.director.Heading;
import ghostcam.core.director.Operator;
import ghostcam.core.director.Reveal;
import ghostcam.core.director.Shot;
import ghostcam.core.director.ShotPicker;
import ghostcam.core.director.Situation;
import ghostcam.core.director.Spotlight;
import ghostcam.core.director.Surprise;
import ghostcam.core.director.Vantage;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.random.RandomGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.entity.LidBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Films one player or mob by itself: watches what happens to it, and has {@link ShotPicker} choose the shots. */
public final class AutoDirector {
	private static final AutoDirector INSTANCE = new AutoDirector();
	private static final double TICKS_PER_SECOND = 20;
	/** How near a saved camera must be to be cut to, and how far the target may then get. */
	private static final double CAMERA_NEAR = 40;
	private static final double CAMERA_FAR = 48;
	/** A wall that pushes the camera this close to the eyes leaves nothing to see. */
	private static final double CRAMPED = 1;
	/** How near the line of sight, and how near the camera itself, somebody else is in the way. */
	private static final double BESIDE = 0.2;
	private static final double BY_THE_LENS = 1;
	/** So near, the camera goes through them. */
	private static final double THROUGH = 0.5;
	/** Nearer than this, the target fills the picture. */
	private static final double IN_THE_FACE = 1.4;
	private static final double GLIDES_IN = 0.15;
	/** How far from the middle of a mob's own view the target may be, as a cosine. */
	private static final double IN_VIEW = 0.7;
	/** Where the picture ends to the left and right, about, and how near a wall there fills it. */
	private static final double EDGE = 35;
	private static final double ELBOW_ROOM = 1.5;
	/** From this distance on a chase is a wide one, which needs a wide place. */
	private static final double WIDE = 7;
	private static final double WIDE_ROOM = 5;
	private static final double NEAREST_CHASE = 1.5;
	/** From here on nearer, it is left, but not if the target only runs past it for this many ticks. */
	private static final double TOO_NEAR = 1.2;
	private static final int PASSES = 6;
	private static final double TOUCHES = 0.5;
	/** How high the sky must be for a look from above: under a ceiling it only confuses. */
	private static final double OPEN = 40;
	/** For how many seconds a new shot should do. */
	private static final double LASTS = 2.5;
	private static final int LOOKS = 6;
	/**
	 * How many seconds straight on must be free for shots that need more room than a chase: where a wall is right ahead,
	 * the target turns, and nobody knows where to. For a camera that stays where it is, one beside or round the target,
	 * one high up, the eyes of a mob, and a surprise, which is worth a risk.
	 */
	private static final double KNOWN_STILL = 3;
	private static final double KNOWN_BESIDE = 1.3;
	private static final double KNOWN_ABOVE = 2.5;
	private static final double KNOWN_HUNTER = 1.5;
	private static final double KNOWN_SURPRISE = 1.2;
	/** Degrees by which the target may turn off, and for how many seconds a camera that nobody placed must see it then too. */
	private static final double[] TURNS = {40, -40, 80, -80};
	private static final double TURNED = 1.8;
	/** How much room there must be round the lens, and how far before it. */
	private static final double LENS = 0.4;
	private static final double ABOVE_LENS = 0.65;
	private static final double BEFORE_LENS = 1.6;
	/** How high above the eyes a chase goes under a thing, how many seconds before it, and how long it stays low. */
	private static final double DUCKED = 0.2;
	private static final double DUCKS_BEFORE = 1.6;
	/** Where the camera of a chase is that has not begun. */
	private static final double USUAL_HEIGHT = 1;
	private static final double USUAL_DISTANCE = 3.5;
	private static final double DUCKS_AFTER = 2;
	/** How far below the eyes the chest is, as a part of the height. */
	private static final double CHEST = 0.2;
	/** The same on every side of a camera that looks straight down. */
	private static final double TOP_ROOM = 3;
	private static final double TOP_ROOM_LEFT = 2.2;
	/** How many seconds ahead a saved camera must still see the target. */
	private static final double AHEAD = 1;
	/** How much a hit, a roar and an explosion shake the camera, and how far away an explosion does. */
	private static final double HIT = 0.55;
	private static final double ROAR = 0.8;
	private static final int ROAR_HEARD = 10;
	private static final double BLAST = 24;
	/** The part of the way to the trail of the target, and back from it, that a chase moves in a tick, and how many seconds it stays on it. */
	private static final double TO_TRAIL = 0.12;
	private static final double FROM_TRAIL = 0.04;
	private static final double ON_TRAIL = 2;
	/** How far back on the trail a chase must be at least, how far it is looked for, and in which steps. */
	private static final double TRAIL_LEAST = 2.2;
	private static final double TRAIL_MOST = 9;
	private static final double TRAIL_STEP = 0.4;
	/** So many seconds ahead it is looked for corners. */
	private static final double CORNER_SOON = 0.4;
	/** As high above it as a camera on it is at least. */
	private static final double LOW = 0.3;
	/** A trail that is so much nearer than it is long leads back to where the target is. */
	private static final double TURNED_BACK = 0.55;
	/** How much a camera behind somebody who goes up may look up, as blocks per block. */
	private static final double LOOKS_UP = 0.1;
	/** The same where there is no room to go higher. */
	private static final double STEEP = 0.35;
	private static final double CORNER_FOV = 60;
	/** Ticks between two looks at the room, and in how many directions. */
	private static final int LOOKS_ROUND = 10;
	private static final int DIRECTIONS = 12;
	private static final double SIGHT = 24;
	/** How wide a room is that is worth a corner camera, or an arrival; and how much wider than what was before. */
	private static final double ROOM = 6.5;
	private static final double BIG_ROOM = 8;
	/** From here on it is no room any more. */
	private static final double OUTSIDE = 20;
	private static final double WIDER = 1.7;
	/** How much of what was before is kept with each look. */
	private static final double ROOM_KEPT = 0.85;
	/** Seconds for which something that has happened is worth a shot, and until the same is again. */
	private static final double FRESH = 5;
	private static final double AGAIN = 30;
	/** The health at which somebody is nearly dead, and has recovered. */
	private static final double WEAK = 0.3;
	private static final double WELL = 0.5;
	/** For how many seconds somebody must have stood before the camera comes out from behind something. */
	private static final double STANDS = 2;
	private static final double STANDS_SPEED = 0.5;
	/** How far from the last shot from above a place is new. */
	private static final double NEW_PLACE = 60;
	/** How near a mob is fought with. */
	private static final double FIGHT = 9;
	/** How far a hunter may fall back in its own shot. */
	private static final double HUNTER_FAR = 24;
	/** The health of a mob that gets an entrance, and how near it is too late for one. */
	private static final double BIG = 80;
	private static final double ARRIVED = 7;
	/** Seconds until a mob that went away gets another entrance. */
	private static final double FORGOTTEN = 60;
	/** Seconds in which the target must have come into sight. */
	private static final double REVEALED = 1.8;
	/** Blocks a second from which on a target is gone before that, and is not half behind something for long. */
	private static final double WALKS_OFF = 2;
	/** How far before the lens a plant hides the picture. */
	private static final double PLANTS = 2.2;
	/** Seconds between two looks for plants on the way. */
	private static final double PLANTS_STEP = 0.2;
	/** How far to each side of its way an entity may stray. */
	private static final double STRAYS = 0.9;
	/** Blocks a second a big mob comes with. */
	private static final double CHARGE = 3.5;
	/** How far below the eyes the middle of a player is. */
	private static final double BODY = 0.8;
	/** After so many ticks out of the picture, or behind something, the shot is left at once. */
	private static final int UNSEEN = 5;
	/** The same for a chase, which mostly has them again in a moment: the way out, through their eyes, takes much longer. */
	private static final int UNSEEN_CHASE = 13;
	/** Seconds in which it is news that the target has seen a mob. */
	private static final double NEWS = 1;
	/** Every so many ticks all players are looked at, and how near a mob is that they fight. */
	private static final int LOOKS_AT_ALL = 5;
	private static final double FIGHTS = 5;
	/** How wide the picture is for its height. */
	private static final double ASPECT = 16 / 9.0;
	/** How far away a target notices a mob, and how far away it can open a chest. */
	private static final double NOTICED = 32;
	private static final double REACH = 5;
	/** The height of a player. Anything smaller is seen well enough from as near. */
	private static final double PLAYER = 1.8;
	/** Seconds a lost target is waited for. */
	private static final double PATIENCE = 5;
	/** How much of the old speed is kept each tick, so that one short stop does not count. */
	private static final double SPEED_KEPT = 0.8;

	/** Shared cameras are numbered from here, the user's own from 1. */
	private static final int SHARED = 100;

	/** What may be cut to now, by number, the best first. */
	private final Map<Integer, Camera> cameras = new LinkedHashMap<>();
	private ShotPicker picker = new ShotPicker(new Random());
	private final Danger danger = new Danger();
	private final Ambush ambush = new Ambush();
	private final Heading heading = new Heading();
	private final Operator operator = new Operator();
	/** Who the film is about, or null while the director is off. Not always who the camera follows: a hunter's view is about its prey. */
	private @Nullable Entity subject;
	private @Nullable Shot shot;
	private @Nullable Entity hunter;
	private long ticks;
	private double lastSeen;
	private double speed;
	private boolean inDanger;
	private int lastHurt;
	/** The way the subject came, how much a chase keeps to it from 0 to 1, until when it does, and how far back it is in sight. */
	private Trail trail = new Trail();
	/** Who has the most going on, and the ways the others came, for when it is their turn. */
	private final Spotlight spotlight = new Spotlight();
	private final Map<UUID, Trail> trails = new HashMap<>();
	private double onTrail;
	private double narrowUntil;
	private double trailSight;
	/** For how many ticks nothing of the target has been in the picture. */
	private int unseen;
	private int passes;
	/** What the target has just come to see, and until when that is news. */
	private @Nullable Entity spotted;
	private double spottedUntil;
	private boolean stillComesForTest;
	private final Climb climb = new Climb();
	private double climbs;
	/** The eyes of the target without its jumps. */
	private final Level level = new Level();
	private double eyeLevel;
	/** When it last moved. */
	private double movedAt;
	/** How wide it was round the subject lately. */
	private double wide;
	private @Nullable Camera corner;
	/** When these things happened last. */
	private final Map<Event, Double> happened = new EnumMap<>(Event.class);
	private boolean weak;
	private boolean saidFarewell;
	/** The way of the camera in the last shot of this kind that was good. */
	private Reveal.@Nullable Track track;
	/** When big mobs that have been shown were last there. */
	private final Map<UUID, Double> known = new HashMap<>();
	/** Until when the camera of a chase stays low. */
	private double duckedUntil;
	/** Where the target was at the end of the last shot from above. */
	private @Nullable Vec3 shown;

	private AutoDirector() {
	}

	public static AutoDirector get() {
		return INSTANCE;
	}

	public void setRandomForTest(RandomGenerator random) {
		picker = new ShotPicker(random);
	}

	/** Chooses each shot by itself, so that a test need not wait for a sequence. */
	public void setLooseForTest(RandomGenerator random) {
		picker = new ShotPicker(random, false);
	}

	/** Whether a mob that stands still is taken for one that comes. */
	public void setStillComesForTest(boolean comes) {
		stillComesForTest = comes;
	}

	/** Whether a mob is worth a picture: one that stands about is not. */
	private boolean comes(@Nullable Entity mob) {
		return mob != null && (stillComesForTest || ambush.comes(mob.getUUID(), now()));
	}

	private boolean keepsComing(@Nullable Entity mob) {
		return mob != null && (stillComesForTest || ambush.keepsComing(mob.getUUID(), now()));
	}

	private boolean justCame(@Nullable Entity mob) {
		return mob != null && (stillComesForTest || ambush.justCame(mob.getUUID(), now()));
	}

	public boolean on() {
		return subject != null;
	}

	/** Who the film is about. */
	public Optional<Entity> subject() {
		return Optional.ofNullable(subject);
	}

	/** The shot shown now. */
	public Optional<Shot> shot() {
		return Optional.ofNullable(shot);
	}

	/** Starts with who is followed, or else with the first player. Turned off, it leaves the shot to the user. */
	public void toggle() {
		if (on()) {
			off();
			return;
		}
		CameraRig rig = CameraRig.get();
		var first = rig.target().filter(t -> !rig.targetLost()).or(() -> Targets.players().stream().findFirst());
		if (first.isEmpty()) {
			CameraFile.tell(Component.translatable("ghostcam.director.nobody"));
			return;
		}
		film(first.get());
		spotlight.reset();
		spotlight.chosen(now(), false);
		tick();
	}

	/** Keeps the current shot until this is asked again. */
	public void toggleHold() {
		if (isOn()) {
			picker.hold(!picker.holds());
			CameraFile.tell(Component.translatable(picker.holds() ? "ghostcam.director.held" : "ghostcam.director.goes_on"));
		}
	}

	/** Cuts to another shot. */
	public void skip() {
		if (isOn()) {
			picker.skip();
		}
	}

	/** Shows the target's eyes only where no other shot has room, until this is asked again. */
	public void toggleEyes() {
		if (isOn()) {
			picker.avoidEyes(!picker.avoidsEyes());
			CameraFile.tell(Component.translatable(picker.avoidsEyes() ? "ghostcam.director.no_eyes" : "ghostcam.director.eyes"));
		}
	}

	public boolean holds() {
		return on() && picker.holds();
	}

	public boolean avoidsEyes() {
		return on() && picker.avoidsEyes();
	}

	private boolean isOn() {
		if (!on()) {
			CameraFile.tell(Component.translatable("ghostcam.director.off", Keys.DIRECTOR.getTranslatedKeyMessage()));
		}
		return on();
	}

	private void film(Entity entity) {
		subject = entity;
		shot = null;
		hunter = null;
		speed = 0;
		climb.reset();
		climbs = 0;
		level.reset();
		spotted = null;
		movedAt = now();
		wide = Double.NaN;
		corner = null;
		weak = false;
		saidFarewell = false;
		happened.clear();
		Trail way = trails.remove(entity.getUUID());
		trail = way == null ? new Trail() : way;
		onTrail = 0;
		narrowUntil = 0;
		shown = null;
		known.clear();
		lastSeen = now();
		picker.reset();
		danger.reset();
		heading.reset();
		operator.reset();
		ambush.start(now());
	}

	private void off() {
		subject = null;
		shot = null;
		hunter = null;
		CameraRig.get().endDirection();
	}

	private double now() {
		return ticks / TICKS_PER_SECOND;
	}

	/** Once per game tick, before the camera's own. */
	public void tick() {
		ticks++;
		if (subject == null) {
			return;
		}
		CameraRig rig = CameraRig.get();
		var level = Minecraft.getInstance().level;
		if (level == null) {
			off();
			return;
		}
		if (shot != null) {
			switch (rig.control()) {
				case DIRECTOR -> {
				}
				case NEW_TARGET -> {
					film(rig.target().orElseThrow());
					spotlight.chosen(now(), true);
				}
				case USER -> {
					off();
					return;
				}
			}
		}
		Entity there = level.getEntity(subject.getUUID());
		subject = there == null ? subject : there;
		if (!Targets.canFollow(subject)) {
			waitForSubject();
			return;
		}
		lastSeen = now();
		followAction();
		Situation situation = look(rig);
		saidFarewell = false;
		Shot next = picker.step(situation, now(), s -> good(s, subject), s -> lasts(s, subject));
		if (next != shot) {
			show(rig, next);
		}
		keepToTrail(rig);
		duck(rig);
	}

	/** With several players, whoever has clearly the most going on is filmed. */
	private void followAction() {
		if (!SettingsFile.get().settings().followAction()) {
			trails.clear();
			return;
		}
		var players = new HashMap<UUID, Entity>();
		Targets.players().forEach(p -> players.put(p.getUUID(), p));
		trails.keySet().retainAll(players.keySet());
		players.values().stream().filter(p -> p != subject).forEach(p -> trails.computeIfAbsent(p.getUUID(), u -> new Trail()).add(pos(p.getEyePosition())));
		if (ticks % LOOKS_AT_ALL != 0 || picker.holds()) {
			return;
		}
		Entity next = players.get(spotlight.step(subject.getUUID(), signs(players), now()));
		if (next != null && next != subject) {
			trails.put(subject.getUUID(), trail);
			film(next);
		}
	}

	private static Map<UUID, Spotlight.Signs> signs(Map<UUID, Entity> players) {
		var signs = new HashMap<UUID, Spotlight.Signs>();
		players.forEach((who, player) -> {
			boolean moves = Math.hypot(player.getX() - player.xo, player.getZ() - player.zo) * TICKS_PER_SECOND > STANDS_SPEED;
			boolean hurt = player instanceof LivingEntity living && living.hurtTime > 0;
			boolean weak = player instanceof LivingEntity living && living.getHealth() <= living.getMaxHealth() * WEAK;
			signs.put(who, new Spotlight.Signs(hunterOf(player) != null || fights(player), hurt, weak, moves));
		});
		return signs;
	}

	/** Whether somebody hits out with a hostile mob in reach. */
	private static boolean fights(Entity player) {
		return player instanceof LivingEntity living && living.isSwinging()
				&& !player.level().getEntities(player, player.getBoundingBox().inflate(FIGHTS), e -> e instanceof Enemy && Targets.canFollow(e)).isEmpty();
	}

	/** Where walls leave a chase no room at its angle, it goes the way the target came. */
	private void keepToTrail(CameraRig rig) {
		double most = narrow(shot) ? 1 : 0;
		onTrail += (most - onTrail) * (most > onTrail ? TO_TRAIL : FROM_TRAIL);
		double sight = notFromBelow();
		rig.trail(trail, onTrail < 0.01 ? 0 : onTrail, sight, lift(sight));
		rig.level(rig.target().filter(t -> t == subject).isPresent() ? eyeLevel : Double.NaN);
	}

	/** Where the eyes of the target are when it does not jump. */
	private Pos eyes(Entity target) {
		return new Pos(target.getX(), eyeLevel, target.getZ());
	}

	/** How far back on the trail a chase may be. Where the target has climbed and there is no room to go higher, a nearer place need not look up as much. */
	private double notFromBelow() {
		if (!shot.follows() || trailSight < NEAREST_CHASE) {
			return trailSight;
		}
		Pos eyes = eyes(subject);
		double most = Math.min(shot.distance(), trailSight);
		for (double back = most; back >= NEAREST_CHASE; back -= TRAIL_STEP) {
			Pos on = trail.back(eyes, back);
			Pos at = new Pos(on.x(), Math.max(on.y() + LOW, eyes.y() - STEEP * back), on.z());
			if (vec(at).distanceTo(vec(eyes)) >= NEAREST_CHASE && clear(vec(on), vec(at).add(0, Follow.WALL_GAP, 0), subject) && clear(vec(at), vec(eyes), subject)) {
				return back == most ? trailSight : back;
			}
		}
		return trailSight;
	}

	/** On the way up the trail is far below: how much higher than there the camera may go, so that it need not look up. */
	private double lift(double sight) {
		if (!shot.follows() || sight < NEAREST_CHASE) {
			return 0;
		}
		Pos eyes = eyes(subject);
		double back = Math.min(shot.distance(), sight);
		Pos on = trail.back(eyes, back);
		double low = eyes.y() - LOOKS_UP * back - on.y() - Math.min(shot.height(), LOW);
		for (double part = 1; low > 0 && part > 0.2; part -= 0.25) {
			Pos at = new Pos(on.x(), on.y() + LOW + low * part, on.z());
			if (clear(vec(on), vec(at).add(0, Follow.WALL_GAP, 0), subject) && clear(vec(at), vec(eyes), subject)) {
				return low * part;
			}
		}
		return 0;
	}

	/** How far back on its trail the target is in sight, now and in a moment: round a corner the camera comes nearer before the wall is in its way. */
	private double trailInSight(Entity target) {
		double now = trailSightNow(target);
		Vec3 eyes = vec(eyes(target));
		Vec3 way = ahead(target).scale(CORNER_SOON);
		if (now <= TRAIL_LEAST || way.length() < STANDS_SPEED * CORNER_SOON || !clear(eyes, eyes.add(way), target)) {
			return now;
		}
		for (double back = TRAIL_STEP; back < now; back += TRAIL_STEP) {
			// By then the camera has gone on as far as the target.
			if (!clear(eyes.add(way), vec(trail.back(pos(eyes), Math.max(0, back - way.length()))), target)) {
				return Math.max(TRAIL_LEAST, back - TRAIL_STEP);
			}
		}
		return now;
	}

	private double trailSightNow(Entity target) {
		Pos eyes = eyes(target);
		double far = 0;
		for (double back = TRAIL_STEP; back <= TRAIL_MOST && trail.reaches(back); back += TRAIL_STEP) {
			Vec3 at = vec(trail.back(eyes, back));
			if (!clear(vec(eyes), at, target)) {
				break;
			}
			if (back > TRAIL_LEAST && at.distanceTo(vec(eyes)) < back * TURNED_BACK) {
				// It has turned back, and would run into the camera. The way since then may do.
				return far <= TRAIL_LEAST ? 0 : far;
			}
			far = back;
		}
		return far;
	}

	/** Somebody has picked something up. */
	public void pickedUp(int entity) {
		if (subject != null && subject.getId() == entity) {
			happens(Event.FOUND);
		}
		if (subject != null && SettingsFile.get().settings().followAction() && Minecraft.getInstance().level.getEntity(entity) instanceof Player player) {
			spotlight.found(player.getUUID(), now());
		}
	}

	private void happens(Event event) {
		if (now() - happened.getOrDefault(event, Double.NEGATIVE_INFINITY) >= AGAIN) {
			happened.put(event, now());
		}
	}

	private Situation withEvents(Situation now) {
		Situation all = now.climbing(climbs);
		for (var entry : happened.entrySet()) {
			if (now() - entry.getValue() < FRESH) {
				all = all.with(entry.getKey());
			}
		}
		return all;
	}

	/** On the ground, or held by water or a ladder: what is higher is a jump. */
	private static boolean stands(Entity target) {
		return target.onGround() || target.isInWater() || target.isPassenger() || target instanceof LivingEntity living && living.onClimbable();
	}

	/** Whether the target has come into a big room, and the best corner of the one it is in. */
	private void lookRound(Entity target) {
		if (ticks % LOOKS_ROUND != 0) {
			return;
		}
		Vec3 eyes = target.getEyePosition();
		double sum = 0;
		for (int i = 0; i < DIRECTIONS; i++) {
			Vec3 way = new Vec3(SIGHT, 0, 0).yRot((float) (2 * Math.PI * i / DIRECTIONS));
			sum += target.level().clip(new ClipContext(eyes, eyes.add(way), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target)).getLocation().distanceTo(eyes);
		}
		double now = sum / DIRECTIONS;
		if (!Double.isNaN(wide) && now >= BIG_ROOM && now <= OUTSIDE && now >= wide * WIDER) {
			happens(Event.ROOM);
		}
		wide = Double.isNaN(wide) ? now : wide * ROOM_KEPT + now * (1 - ROOM_KEPT);
		if (now < ROOM || now > OUTSIDE) {
			corner = null;
			return;
		}
		var ahead = new ArrayList<Pos>();
		for (int moments = 1; moments <= 4; moments++) {
			Vec3 then = eyes.add(ahead(target).scale(moments));
			if (clear(eyes, then, target)) {
				ahead.add(pos(then));
			}
		}
		Pos best = Vantage.corner(pos(eyes), heading.yaw(1), ahead, room(target));
		corner = best == null ? null : new Camera("corner", "corner", best, 0, 0, CORNER_FOV, CameraKind.LOOK_AT_TARGET);
	}

	/** What walls and the edge of the zone leave of a way. */
	private static Reveal.Room room(Entity target) {
		return (from, to) -> {
			var hit = target.level().clip(new ClipContext(vec(from), vec(to), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target));
			double free = hit.getType() == HitResult.Type.MISS ? vec(from).distanceTo(vec(to)) : hit.getLocation().distanceTo(vec(from));
			return Math.min(free, GhostView.get().reach(from, to));
		};
	}

	/** The camera of a chase goes under what hangs in its way, such as lanterns, instead of through it. The next chase knows of it when it begins. */
	private void duck(CameraRig rig) {
		boolean chase = shot.kind() == Shot.Kind.CHASE;
		double height = !chase ? USUAL_HEIGHT : shot.end() == null ? shot.height() : Math.max(shot.height(), shot.end().height());
		if (height <= DUCKED) {
			return;
		}
		Vec3 eyes = subject.getEyePosition();
		// Where it is or would be, but as high as it wants to be.
		Vec3 camera = chase ? vec(rig.pose().pos()) : vec(trail.back(eyes(subject), Math.min(trailSight, USUAL_DISTANCE)));
		Vec3 at = new Vec3(camera.x, eyes.y + height, camera.z);
		Vec3 way = ahead(subject).scale(DUCKS_BEFORE);
		double free = subject.level().clip(new ClipContext(eyes, eyes.add(way), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, subject)).getLocation().distanceTo(eyes);
		if (!freeWay(at, way.normalize().scale(free), subject)) {
			duckedUntil = now() + DUCKS_AFTER;
		}
		rig.duck(now() < duckedUntil ? DUCKED : Double.POSITIVE_INFINITY);
	}

	/** The camera draws back from somebody who died, or else holds the last shot. After a while the next player's film begins. */
	private void waitForSubject() {
		CameraRig rig = CameraRig.get();
		if (!saidFarewell && shot != null && subject instanceof LivingEntity living && living.isDeadOrDying() && rig.target().filter(t -> t == subject).isPresent()) {
			saidFarewell = true;
			Pos body = pos(subject.position().add(0, 0.5, 0));
			Pos to = Vantage.away(body, rig.pose().pos(), room(subject));
			if (to != null) {
				rig.farewell(body, to);
			}
		}
		if (now() - lastSeen < PATIENCE) {
			return;
		}
		lastSeen = now();
		var players = new HashMap<UUID, Entity>();
		Targets.players().forEach(p -> players.put(p.getUUID(), p));
		var next = SettingsFile.get().settings().followAction() ? spotlight.best(signs(players), now()).map(players::get) : Targets.players().stream().findFirst();
		next.ifPresent(p -> {
			film(p);
			spotlight.chosen(now(), false);
		});
	}

	private Situation look(CameraRig rig) {
		Entity target = subject;
		heading.step((target.getX() - target.xo) * TICKS_PER_SECOND, (target.getZ() - target.zo) * TICKS_PER_SECOND, target.getViewYRot(1), 1 / TICKS_PER_SECOND);
		double step = Math.hypot(target.getX() - target.xo, target.getZ() - target.zo) * TICKS_PER_SECOND;
		speed = speed * SPEED_KEPT + step * (1 - SPEED_KEPT);
		if (speed > STANDS_SPEED) {
			movedAt = now();
		}
		climbs = climb.tick(target.getY(), target.onGround() || target instanceof LivingEntity living && living.onClimbable());
		eyeLevel = level.tick(target.getEyeY(), stands(target));
		trail.add(eyes(target));
		trailSight = trailInSight(target);
		lookRound(target);
		if (target instanceof LivingEntity living) {
			double left = living.getHealth() / living.getMaxHealth();
			if (left <= WEAK && !weak) {
				happens(Event.WEAK);
			}
			weak = left <= WEAK || weak && left < WELL;
		}
		boolean hurt = target instanceof LivingEntity living && living.hurtTime > 0;
		if (hurt) {
			ambush.hurt(now());
		}
		feel(target);
		Entity sneaking = sneakingUpOn(target);
		Entity after = sneaking != null ? sneaking : hunterOf(target);
		if (shot == null || !aboutHunter(shot)) {
			hunter = after;
			if (spotted != null && now() < spottedUntil && Targets.canFollow(spotted)) {
				hunter = spotted;
			} else {
				spotted = null;
			}
		}
		inDanger = danger.step(after != null || hurt, now());
		findCameras(target);
		return withEvents(new Situation(speed, inDanger, after != null, List.copyOf(cameras.keySet()), shot != null && spoiled(rig, target),
				sneaking == null ? null : new Surprise(placeFor(target, sneaking)), shot != null && ruined(rig, target), newPlace(target), entrance(after, target)))
				.spotting(spotted == null || shot != null && aboutHunter(shot) ? null : new Surprise(placeFor(target, spotted)));
	}

	/** Whether the mob after the target is big and has not been shown, or null. */
	private @Nullable Entrance entrance(@Nullable Entity mob, Entity target) {
		if (!(mob instanceof LivingEntity living) || living.getMaxHealth() < BIG) {
			return null;
		}
		if (now() - known.getOrDefault(mob.getUUID(), Double.NEGATIVE_INFINITY) < FORGOTTEN || mob.distanceTo(target) < ARRIVED) {
			known.put(mob.getUUID(), now());
			return null;
		}
		return new Entrance(mob.getEyeHeight());
	}

	/** Whether no shot from above has shown where the target is. */
	private boolean newPlace(Entity target) {
		if (shot != null && (shot.kind() == Shot.Kind.HIGH || shot.kind() == Shot.Kind.CRANE)) {
			shown = target.position();
		}
		return shown == null || shown.distanceTo(target.position()) > NEW_PLACE;
	}

	/** Hits and roars that shake the camera. */
	private void feel(Entity target) {
		int hurtTime = target instanceof LivingEntity living ? living.hurtTime : 0;
		if (hurtTime > lastHurt) {
			operator.jolt(HIT);
		}
		lastHurt = hurtTime;
		if (hunter instanceof Ravager ravager && ravager.getRoarTick() == ROAR_HEARD) {
			operator.jolt(ROAR);
		}
	}

	/** An explosion somewhere: the nearer the camera, the more it shakes. */
	public void exploded(Vec3 at) {
		if (on()) {
			operator.jolt(Math.max(0, 1 - at.distanceTo(vec(CameraRig.get().pose().pos())) / BLAST));
		}
	}

	/** What the operator does with the current shot, once a frame. */
	public Operator.Look operate(CameraRig rig, double seconds, float partialTick, double motion) {
		if (subject == null || shot == null) {
			return Operator.Look.NONE;
		}
		var pose = rig.pose();
		if (rig.targetLost()) {
			return operator.hold(seconds);
		}
		Vec3 from = vec(pose.pos());
		Vec3 eyes = subject.getEyePosition(partialTick);
		double mob = inDanger && hunter != null && Targets.canFollow(hunter) && hunter.distanceTo(subject) <= FIGHT
				? Math.IEEEremainder(yaw(from, hunter.getEyePosition(partialTick)) - yaw(from, eyes), 360) : Double.NaN;
		return operator.frame(shot, new Operator.View(pose.yaw(), rig.fov(), heading.yaw(partialTick), speed, inDanger, mob, part(pose.pos(), rig.fov(), subject)), seconds, motion);
	}

	private static double yaw(Vec3 from, Vec3 to) {
		return Math.toDegrees(Math.atan2(from.x - to.x, to.z - from.z));
	}

	/** Whether a shot is over with the mob it began with. */
	private static boolean aboutHunter(Shot shot) {
		return switch (shot.kind()) {
			case HUNTER, SURPRISE, PURSUIT, MONSTER -> true;
			case CHASE, SIDE, ORBIT, CAMERA, FIRST_PERSON, HERO, HIGH, TOP, CRANE, REVEAL, STAIRS -> false;
		};
	}

	/** The nearest hostile mob that comes up without being noticed, or null. */
	private @Nullable Entity sneakingUpOn(Entity target) {
		boolean busy = looksIntoAChest(target);
		Entity nearest = null;
		double least = Double.POSITIVE_INFINITY;
		for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
			if (entity == target || !(entity instanceof Mob mob) || !(entity instanceof Enemy) || !Targets.canFollow(entity) || mob.distanceTo(target) > NOTICED) {
				continue;
			}
			Vec3 way = mob.getEyePosition().subtract(target.getEyePosition());
			boolean clear = clear(target.getEyePosition(), mob.getEyePosition(), target);
			Vec3 walk = new Vec3(mob.getX() - mob.xo, 0, mob.getZ() - mob.zo).scale(TICKS_PER_SECOND);
			ambush.walks(mob.getUUID(), -walk.dot(way.normalize()), mob.distanceTo(target), now());
			if (clear && !busy && ambush.spots(mob.getUUID(), target.getViewVector(1).dot(way.normalize()), mob.distanceTo(target), now())
					&& shot != null && !aboutHunter(shot) && !inPicture(CameraRig.get(), mob)) {
				spotted = mob;
				spottedUntil = now() + NEWS;
			}
			if (Ambush.inView(target.getViewVector(1).dot(way.normalize()), clear, busy)) {
				ambush.saw(mob.getUUID(), now());
			}
			double distance = mob.distanceTo(target);
			if (clear && distance < least && ambush.surprises(mob.getUUID(), distance, facing(mob, target), mob.isAggressive(), closing(mob, target), now())) {
				nearest = mob;
				least = distance;
			}
		}
		return nearest;
	}

	/** Others cannot see a player's screen, but they see the lid. */
	private static boolean looksIntoAChest(Entity target) {
		if (!(target.pick(REACH, 1, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		var state = target.level().getBlockState(hit.getBlockPos());
		if (state.getBlock() instanceof BarrelBlock) {
			return state.getValue(BarrelBlock.OPEN);
		}
		return switch (target.level().getBlockEntity(hit.getBlockPos())) {
			case LidBlockEntity chest -> chest.getOpenNess(1) > 0;
			case ShulkerBoxBlockEntity box -> box.getProgress(1) > 0;
			case null, default -> false;
		};
	}

	/** How far round from behind the target a camera shows it and the mob, or null if walls leave no such place. */
	private static @Nullable Double placeFor(Entity target, Entity mob) {
		Pos eyes = pos(target.getEyePosition());
		Pos head = pos(mob.getEyePosition());
		for (int angle : Ambush.ANGLES) {
			double yaw = Ambush.yaw(eyes, head, angle);
			Pos camera = Ambush.camera(eyes, yaw, Ambush.DISTANCE);
			// A little further, as the camera keeps off walls.
			if (Ambush.framed(camera, eyes, head) && sees(Ambush.camera(eyes, yaw, Ambush.DISTANCE + 0.5), target, CAMERA_NEAR)
					&& clear(new Vec3(camera.x(), camera.y(), camera.z()), mob.getEyePosition(), target)) {
				return yaw - target.getViewYRot(1);
			}
		}
		return null;
	}

	private static Pos pos(Vec3 at) {
		return new Pos(at.x, at.y, at.z);
	}

	private static boolean clear(Vec3 from, Vec3 to, Entity target) {
		return target.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target)).getType() == HitResult.Type.MISS;
	}

	private static double facing(Mob mob, Entity target) {
		return mob.getViewVector(1).dot(target.getEyePosition().subtract(mob.getEyePosition()).normalize());
	}

	/** Blocks a second by which the mob comes closer. */
	private static double closing(Mob mob, Entity target) {
		double before = new Vec3(mob.xo, mob.yo, mob.zo).distanceTo(new Vec3(target.xo, target.yo, target.zo));
		return (before - mob.distanceTo(target)) * TICKS_PER_SECOND;
	}

	/** The nearest hostile mob that seems to be after the target, or null. */
	private static @Nullable Entity hunterOf(Entity target) {
		Entity nearest = null;
		double least = Double.POSITIVE_INFINITY;
		for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
			if (entity == target || !(entity instanceof Mob mob) || !(entity instanceof Enemy) || !Targets.canFollow(entity)) {
				continue;
			}
			double distance = mob.distanceTo(target);
			if (distance < least && Danger.hunts(distance, facing(mob, target), mob.isAggressive(), closing(mob, target))) {
				nearest = mob;
				least = distance;
			}
		}
		return nearest;
	}

	/** The shared cameras of where the target is, those of its area first, and then the user's own. */
	private void findCameras(Entity target) {
		cameras.clear();
		String dimension = target.level().dimension().identifier().toString();
		Vec3 eyes = target.getEyePosition();
		Pos at = pos(eyes);
		GhostView.get().state().zones().stream().filter(z -> z.dimension().equals(dimension) && z.contains(at)).findFirst()
				.ifPresent(zone -> zone.camerasFor(at).forEach(c -> offer(SHARED + zone.cameras().indexOf(c), c, target)));
		CameraFile.get().cameras().all().stream().filter(c -> c.dimension().equals(dimension)).forEach(c -> offer(c.number(), c.camera(), target));
		// Those that somebody placed come first.
		if (corner != null) {
			offer(ShotPicker.ROOM_CAMERA, corner, target);
		}
	}

	private void offer(int number, Camera camera, Entity target) {
		if (sees(camera.pos(), target, CAMERA_NEAR) && seesAhead(camera.pos(), target) && Framing.big(part(camera.pos(), camera.fov(), target))) {
			cameras.put(number, camera);
		}
	}

	private static boolean sees(Pos camera, Entity target, double range) {
		Vec3 eyes = target.getEyePosition();
		Vec3 from = new Vec3(camera.x(), camera.y(), camera.z());
		return from.distanceTo(eyes) <= range && GhostView.get().shows(camera, pos(eyes)) && clear(from, eyes, target);
	}

	/** Whether a target that goes on like this does not soon disappear behind something. */
	private static boolean seesAhead(Pos camera, Entity target) {
		Vec3 eyes = target.getEyePosition();
		Vec3 soon = eyes.add(ahead(target));
		// It will not run into a wall, so nobody knows where it turns.
		return !clear(eyes, soon, target) || clear(vec(camera), soon, target);
	}

	private static double part(Pos camera, double fov, Entity target) {
		return Framing.part(Math.max(target.getBbHeight(), PLAYER), Math.max(vec(camera).distanceTo(target.getEyePosition()), 0.1), fov);
	}

	private static Vec3 vec(Pos at) {
		return new Vec3(at.x(), at.y(), at.z());
	}

	/** Whether the shot would show the target well if it began now. */
	private boolean good(Shot shot, Entity target) {
		return switch (shot.kind()) {
			case CAMERA -> !covered(cameras.get(shot.camera()).pos(), target);
			case HUNTER -> keepsComing(hunter) && hunter instanceof Mob mob && mob.isAggressive() && looksAt(hunter, target);
			case FIRST_PERSON -> !looksIntoAChest(target);
			case STAIRS -> goodOnTrail(shot, target);
			case CHASE, SIDE, ORBIT, PURSUIT, HERO, HIGH -> {
				if (shot.kind() == Shot.Kind.CHASE && narrow(shot)) {
					yield goodOnTrail(shot, target);
				}
				Pos eyes = pos(target.getEyePosition());
				Pos at = Framing.place(shot, eyes, shot.kind() == Shot.Kind.CHASE ? heading.yaw(1) : way(shot) == null ? target.getViewYRot(1) : way(shot).yaw(1));
				yield Framing.roomy(clearDistance(target, eyes, at), Framing.distance(shot)) && !covered(at, target) && whole(at, target) && freeLens(at, eyes, target) && showsChest(at, target)
						&& (shot.kind() != Shot.Kind.CHASE || elbowRoom(at, eyes, target, shot.distance() < WIDE ? ELBOW_ROOM : WIDE_ROOM))
						&& (shot.kind() != Shot.Kind.HERO || !looksIntoAChest(target) && noPlants(shot, target, way(shot).yaw(1), ahead(target)))
						&& (shot.kind() != Shot.Kind.PURSUIT || showsHunter(at, target))
						&& (shot.kind() != Shot.Kind.SIDE && shot.kind() != Shot.Kind.HIGH || roomSoon(at, eyes, target));
			}
			case TOP, CRANE -> roomAllAlong(shot, target)
					&& (shot.kind() != Shot.Kind.TOP || clear(target.getEyePosition(), target.getEyePosition().add(0, OPEN, 0), target)
					&& roomAround(Framing.place(shot, pos(target.getEyePosition()), target.getViewYRot(1)), target, TOP_ROOM))
					&& roomSoon(Framing.place(shot, pos(target.getEyePosition()), target.getViewYRot(1)), pos(target.getEyePosition()), target);
			case MONSTER -> keepsComing(hunter) && roomAllAlong(shot, hunter) && noPlants(shot, hunter, hunter.getViewYRot(1), charge(hunter, target));
			case REVEAL -> now() - movedAt >= STANDS && reveals(shot, target);
			case SURPRISE -> true;
		};
	}

	/** Whether a camera on the way the target came shows it well. */
	private boolean goodOnTrail(Shot shot, Entity target) {
		// Down a corridor, somebody far off is lost.
		if (trailSight < TRAIL_LEAST || shot.distance() >= WIDE) {
			return false;
		}
		Pos on = trail.back(eyes(target), Math.min(shot.distance(), trailSight));
		Pos at = new Pos(on.x(), on.y() + Math.min(shot.height(), 0.5), on.z());
		return vec(at).distanceTo(target.getEyePosition()) >= NEAREST_CHASE * 1.2 && !covered(at, target) && clear(vec(at), target.getEyePosition(), target) && showsChest(at, target);
	}

	/** Whether a camera that goes along with the target still has room and a free way in a while. */
	private boolean lasts(Shot shot, Entity target) {
		return switch (shot.kind()) {
			case CHASE, SIDE, ORBIT, PURSUIT, HERO -> {
				if (shot.kind() == Shot.Kind.CHASE && trailSight >= TRAIL_LEAST) {
					// Whatever comes, it can go where the target went.
					yield true;
				}
				if (shot.kind() != Shot.Kind.CHASE && !(freeAhead(target, KNOWN_BESIDE) && (shot.kind() != Shot.Kind.SIDE || roomIfItTurns(shot, target)))) {
					yield false;
				}
				Pos eyes = pos(target.getEyePosition());
				Pos at = Framing.place(shot, eyes, shot.kind() == Shot.Kind.CHASE ? heading.yaw(1) : way(shot) == null ? target.getViewYRot(1) : way(shot).yaw(1));
				Vec3 way = ahead(target).scale(shot.seconds());
				// As far as it can go straight on; nobody knows where it turns then.
				double free = target.level().clip(new ClipContext(vec(eyes), vec(eyes).add(way), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target)).getLocation().distanceTo(vec(eyes));
				way = way.normalize().scale(Math.max(0, free - 0.5));
				boolean freeWay = freeWay(vec(at), way, target);
				// Further on there may be a corner that nobody knows of yet.
				way = way.scale(Math.min(1, LASTS / shot.seconds()));
				boolean inSight = true;
				for (int i = 1; i <= LOOKS && inSight; i++) {
					Vec3 then = way.scale((double) i / LOOKS);
					inSight = clear(vec(eyes).add(then), vec(at).add(then), target) && whole(pos(vec(at).add(then)), vec(eyes).add(then), target);
				}
				yield freeWay && inSight;
			}
			case CAMERA -> staysInSight(shot.camera(), target);
			case HUNTER -> hunter != null && freeAhead(target, KNOWN_HUNTER) && clear(hunter.getEyePosition(), target.getEyePosition().add(ahead(target).scale(KNOWN_HUNTER)), target);
			case HIGH, CRANE -> freeAhead(target, KNOWN_ABOVE) && roomIfItTurns(shot, target);
			case SURPRISE -> {
				Vec3 eyes = target.getEyePosition();
				Vec3 at = vec(Framing.place(shot, pos(eyes), target.getViewYRot(1)));
				boolean room = freeAhead(target, KNOWN_SURPRISE);
				for (int i = 1; i <= LOOKS && room; i++) {
					Vec3 way = ahead(target).scale(KNOWN_SURPRISE * i / LOOKS);
					room = clearDistance(target, pos(eyes.add(way)), pos(at.add(way))) >= IN_THE_FACE;
				}
				yield room;
			}
			case TOP -> {
				if (!freeAhead(target, KNOWN_ABOVE)) {
					yield false;
				}
				Vec3 at = vec(Framing.place(shot, pos(target.getEyePosition()), target.getViewYRot(1)));
				boolean room = true;
				for (int i = 1; i <= LOOKS && room; i++) {
					room = roomAround(pos(at.add(ahead(target).scale(LASTS * i / LOOKS))), target, TOP_ROOM);
				}
				yield room;
			}
			case MONSTER -> {
				boolean inSight = hunter != null;
				for (int i = 1; i <= LOOKS && inSight; i++) {
					double then = shot.seconds() * i / LOOKS;
					Vec3 eyes = hunter.getEyePosition().add(charge(hunter, target).scale(then));
					// As far as it is not there yet.
					if (eyes.distanceTo(target.getEyePosition()) < ARRIVED) {
						break;
					}
					Vec3 at = vec(Framing.place(shot.after(then), pos(eyes), hunter.getViewYRot(1)));
					inSight = clear(eyes, at, hunter) && whole(pos(at), eyes, hunter);
				}
				yield inSight;
			}
			case FIRST_PERSON, REVEAL, STAIRS -> true;
		};
	}

	/** Whether the target can go straight on for so long, or hardly goes at all. */
	private static boolean freeAhead(Entity target, double seconds) {
		Vec3 way = ahead(target);
		return way.length() < WALKS_OFF || clear(target.getEyePosition(), target.getEyePosition().add(way.scale(seconds)), target);
	}

	/** Whether a camera that goes along has room too if the target soon turns off a little, where it can. */
	private boolean roomIfItTurns(Shot shot, Entity target) {
		boolean above = shot.kind() != Shot.Kind.SIDE;
		Vec3 way = ahead(target);
		if (above) {
			// From far up any door or roof is the end, whoever slowly goes there.
			way = way.length() < 0.1 ? Vec3.ZERO : way.normalize().scale(Math.max(way.length(), WALKS_OFF * 1.5));
		} else if (way.length() < WALKS_OFF) {
			return true;
		}
		Vec3 eyes = target.getEyePosition();
		Vec3 at = vec(Framing.place(shot, pos(eyes), way(shot) == null ? target.getViewYRot(1) : way(shot).yaw(1)));
		for (double turn : TURNS) {
			Vec3 then = way.scale(KNOWN_BESIDE).yRot((float) Math.toRadians(turn));
			if ((above || Math.abs(turn) < 45) && clear(eyes, eyes.add(then), target) && Framing.squeezed(clearDistance(target, pos(eyes.add(then)), pos(at.add(then))), Framing.distance(shot))) {
				return false;
			}
		}
		return true;
	}

	/** Whether a camera that does not move still sees the target in a while. One that nobody placed must be sure of it. */
	private boolean staysInSight(int number, Entity target) {
		Vec3 way = ahead(target);
		if (way.length() < WALKS_OFF) {
			return true;
		}
		Vec3 eyes = target.getEyePosition();
		for (int i = 1; i <= LOOKS; i++) {
			Vec3 then = eyes.add(way.scale(KNOWN_STILL * i / LOOKS));
			if (!clear(eyes, then, target)) {
				return number != ShotPicker.ROOM_CAMERA;
			}
			if (!clear(vec(cameras.get(number).pos()), then, target)) {
				return false;
			}
		}
		if (number == ShotPicker.ROOM_CAMERA) {
			for (double turn : TURNS) {
				Vec3 then = eyes.add(way.scale(TURNED).yRot((float) Math.toRadians(turn)));
				if (clear(eyes, then, target) && !clear(vec(cameras.get(number).pos()), then, target)) {
					return false;
				}
			}
		}
		return true;
	}

	/** Whether nothing, not even a lantern, is where the camera goes. */
	private static boolean freeWay(Vec3 from, Vec3 way, Entity target) {
		Vec3 beside = way.lengthSqr() < 1e-6 ? Vec3.ZERO : way.multiply(1, 0, 1).normalize().yRot((float) Math.PI / 2).scale(LENS);
		for (Vec3 off : new Vec3[] {Vec3.ZERO, beside, beside.scale(-1), new Vec3(0, ABOVE_LENS, 0), new Vec3(0, -LENS, 0)}) {
			if (!free(from.add(off), from.add(off).add(way), target)) {
				return false;
			}
		}
		return true;
	}

	/** Whether a camera sees the chest too, if the target looks into one. */
	private static boolean showsChest(Pos camera, Entity target) {
		if (!looksIntoAChest(target) || !(target.pick(REACH, 1, false) instanceof BlockHitResult chest)) {
			return true;
		}
		var hit = target.level().clip(new ClipContext(vec(camera), Vec3.atCenterOf(chest.getBlockPos()), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target));
		return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(chest.getBlockPos());
	}

	/** Whether nothing small hangs or stands right before the lens. */
	private static boolean freeLens(Pos camera, Pos eyes, Entity target) {
		Vec3 from = vec(camera);
		return freeWay(from, vec(eyes).subtract(from).normalize().scale(BEFORE_LENS), target);
	}

	private static boolean free(Vec3 from, Vec3 to, Entity target) {
		return target.level().clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, target)).getType() == HitResult.Type.MISS;
	}

	/** Whether not only the eyes are in sight but both sides of the body. */
	private static boolean whole(Pos camera, Entity target) {
		return whole(camera, target.getEyePosition(), target);
	}

	private static boolean whole(Pos camera, Vec3 eyes, Entity target) {
		Vec3 from = vec(camera);
		Vec3 chest = eyes.add(0, -target.getBbHeight() * CHEST, 0);
		Vec3 side = chest.subtract(from).multiply(1, 0, 1).normalize().yRot((float) Math.PI / 2).scale(target.getBbWidth() / 2);
		return clear(from, chest.add(side), target) && clear(from, chest.subtract(side), target);
	}

	/** A chase in a narrow place is a nearer chase: a cut would be worse. */
	private boolean squeezed(Pos camera, Entity target) {
		double distance = vec(camera).distanceTo(target.getEyePosition());
		return shot.follows() ? distance < NEAREST_CHASE : Framing.squeezed(distance, Framing.distance(shot));
	}

	/** Whether the camera of a shot that moves has room at its start, on its way and at its end. */
	private static boolean roomAllAlong(Shot shot, Entity entity) {
		Pos eyes = pos(entity.getEyePosition());
		for (int i = 0; i <= 4; i++) {
			Shot then = shot.after(shot.seconds() * i / 4);
			Pos at = Framing.place(then, eyes, entity.getViewYRot(1));
			if (!Framing.roomy(clearDistance(entity, eyes, at), Framing.distance(then)) || covered(at, entity) || !whole(at, entity)) {
				return false;
			}
		}
		return true;
	}

	/** Whether no grass or flowers come before a lens near the ground while the entity goes on like this. */
	private static boolean noPlants(Shot shot, Entity entity, double yaw, Vec3 perSecond) {
		for (double shown = 0; shown <= shot.seconds(); shown += PLANTS_STEP) {
			Vec3 eyes = entity.getEyePosition().add(perSecond.scale(shown));
			Vec3 from = vec(Framing.place(shot.after(shown), pos(eyes), yaw));
			Vec3 near = from.add(eyes.subtract(from).normalize().scale(PLANTS));
			// Nobody goes quite straight.
			Vec3 beside = near.subtract(from).multiply(1, 0, 1).normalize().yRot((float) Math.PI / 2);
			for (double off : new double[] {0, STRAYS, -STRAYS}) {
				Vec3 way = beside.scale(off);
				if (entity.level().clip(new ClipContext(from.add(way), near.add(way), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entity)).getType() != HitResult.Type.MISS) {
					return false;
				}
			}
		}
		return true;
	}

	/** Which way a mob will go and how fast: it has only just begun to run. */
	private static Vec3 charge(Entity mob, Entity target) {
		return target.position().subtract(mob.position()).multiply(1, 0, 1).normalize().scale(CHARGE);
	}

	/** Looks for something from behind which the camera can come out. */
	private boolean reveals(Shot shot, Entity target) {
		Pos eyes = pos(target.getEyePosition());
		track = Reveal.find(eyes, heading.yaw(1), shot.yawOffset(), room(target));
		return track != null && !covered(track.to(), target) && sees(track.to(), target, CAMERA_NEAR) && seesAhead(track.to(), target) && whole(track.to(), target) && freeLens(track.to(), pos(target.getEyePosition()), target)
				&& clear(vec(track.to()), target.getEyePosition().subtract(0, BODY, 0), target);
	}

	/** Whether a camera that moves along still has room when the target has gone on a little, or no door or roof ends the shot. */
	private static boolean roomSoon(Pos camera, Pos eyes, Entity target) {
		for (int moments = 1; moments <= 2; moments++) {
			Vec3 way = ahead(target).scale(moments);
			if (!clear(vec(eyes), vec(eyes).add(way), target)) {
				// It turns before that wall, but nobody knows where to.
				return true;
			}
			if (!clear(vec(eyes).add(way), vec(camera).add(way), target)) {
				return false;
			}
		}
		return true;
	}

	/** How far the target goes in a moment. */
	private static Vec3 ahead(Entity target) {
		return new Vec3((target.getX() - target.xo) * TICKS_PER_SECOND * AHEAD, 0, (target.getZ() - target.zo) * TICKS_PER_SECOND * AHEAD);
	}

	/** Whether a camera that looks at the target has the mob after it in the picture too. */
	private boolean showsHunter(Pos camera, Entity target) {
		return hunter != null && Targets.canFollow(hunter) && hunter.distanceTo(target) <= HUNTER_FAR
				&& Ambush.framed(camera, pos(target.getEyePosition()), pos(hunter.getEyePosition())) && clear(vec(camera), hunter.getEyePosition(), target);
	}

	/** How far walls and the zone's edge let a camera go from the eyes. */
	private static double clearDistance(Entity target, Pos eyes, Pos at) {
		Vec3 from = vec(eyes);
		// As the camera itself, which keeps off the wall.
		Vec3 past = vec(at).add(vec(at).subtract(from).normalize().scale(Follow.WALL_GAP));
		var hit = target.level().clip(new ClipContext(from, past, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target));
		return Math.min(hit.getLocation().distanceTo(from), GhostView.get().reach(eyes, pos(past))) - Follow.WALL_GAP;
	}

	/** Whether somebody else is before the target or right before the camera. */
	private static boolean covered(Pos camera, Entity target) {
		Vec3 from = vec(camera);
		Vec3 eyes = target.getEyePosition();
		for (Entity other : target.level().getEntities(target, new AABB(from, eyes).inflate(BY_THE_LENS), e -> e instanceof LivingEntity && Targets.canFollow(e))) {
			AABB box = other.getBoundingBox();
			if (box.inflate(BY_THE_LENS).contains(from) || box.inflate(BESIDE).clip(from, eyes).isPresent()) {
				return true;
			}
		}
		return false;
	}

	private boolean spoiled(CameraRig rig, Entity target) {
		Pos camera = rig.pose().pos();
		return switch (shot.kind()) {
			case CAMERA -> !sees(camera, target, CAMERA_FAR) || Framing.lost(part(camera, rig.fov(), target)) || covered(camera, target);
			case HUNTER -> rig.targetLost() || hunter == null || hunter.distanceTo(target) > HUNTER_FAR || !looksAt(hunter, target);
			case FIRST_PERSON -> false;
			case CHASE, SIDE, ORBIT, PURSUIT, HERO, HIGH, STAIRS -> squeezed(camera, target) || covered(camera, target) || speed < WALKS_OFF && !whole(camera, target) || !clear(vec(camera), target.getEyePosition(), target) || !showsChest(camera, target)
					|| shot.kind() == Shot.Kind.PURSUIT && (!comes(hunter) || !showsHunter(camera, target));
			case TOP, CRANE -> Framing.squeezed(vec(camera).distanceTo(target.getEyePosition()), Framing.distance(shot.after(rig.shown()))) || covered(camera, target)
					|| shot.kind() == Shot.Kind.TOP && !roomAround(camera, target, TOP_ROOM_LEFT);
			case REVEAL -> rig.shown() <= REVEALED && speed > WALKS_OFF || rig.shown() > REVEALED && (!whole(camera, target) || !sees(camera, target, CAMERA_FAR) || Framing.lost(part(camera, rig.fov(), target)) || covered(camera, target));
			case MONSTER -> rig.targetLost() || hunter == null || hunter.distanceTo(target) > HUNTER_FAR
					|| Framing.squeezed(vec(camera).distanceTo(hunter.getEyePosition()), Framing.distance(shot.after(rig.shown()))) || covered(camera, hunter);
			case SURPRISE -> cramped(camera, target) || hunter == null || !Targets.canFollow(hunter) || hunter.distanceTo(target) > HUNTER_FAR;
		};
	}

	/** Whether no wall fills a side of the picture. */
	private static boolean elbowRoom(Pos camera, Pos eyes, Entity target, double room) {
		Vec3 from = vec(camera);
		Vec3 ahead = vec(eyes).subtract(from).multiply(1, 0, 1).normalize().scale(room);
		return clear(from, from.add(ahead.yRot((float) Math.toRadians(EDGE))), target) && clear(from, from.add(ahead.yRot((float) -Math.toRadians(EDGE))), target);
	}

	/** Whether no wall fills a side of the picture of a camera that looks straight down. */
	private static boolean roomAround(Pos camera, Entity target, double room) {
		Vec3 from = vec(camera);
		for (int side = 0; side < 4; side++) {
			if (!clear(from, from.add(new Vec3(room, -room, 0).yRot((float) (side * Math.PI / 2))), target)) {
				return false;
			}
		}
		return true;
	}

	/** Whether somebody else is so near before the lens that there would be nothing else in the picture. */
	public boolean byTheLens(Entity entity) {
		CameraRig rig = CameraRig.get();
		return on() && rig.active() && entity instanceof LivingEntity && entity != subject && rig.target().filter(t -> t == entity).isEmpty()
				&& entity.getBoundingBox().inflate(THROUGH).contains(vec(rig.pose().pos()));
	}

	private static boolean cramped(Pos camera, Entity target) {
		return new Vec3(camera.x(), camera.y(), camera.z()).distanceTo(target.getEyePosition()) < CRAMPED;
	}

	/** Whether a mob has the target in its own view. */
	private static boolean looksAt(Entity mob, Entity target) {
		return mob.getViewVector(1).dot(target.getEyePosition().subtract(mob.getEyePosition()).normalize()) > IN_VIEW && clear(mob.getEyePosition(), target.getEyePosition(), target);
	}

	/** Whether walls press a camera that moves along with the entity onto it, by the time it is where it goes in this tick. */
	private boolean pressed(CameraRig rig, Entity entity) {
		Vec3 off = vec(rig.pose().pos()).subtract(entity.getEyePosition(0));
		Pos eyes = pos(entity.getEyePosition());
		return off.length() > IN_THE_FACE && clearDistance(entity, eyes, pos(entity.getEyePosition().add(off))) < IN_THE_FACE;
	}

	/** Whether the shot is there to show the target now. */
	private boolean meantToShow(CameraRig rig) {
		return switch (shot.kind()) {
			case CHASE, SIDE, ORBIT, CAMERA, SURPRISE, PURSUIT, HERO, HIGH, TOP, CRANE, STAIRS -> true;
			case REVEAL -> rig.shown() > REVEALED;
			case FIRST_PERSON, HUNTER, MONSTER -> false;
		};
	}

	private static boolean inPicture(CameraRig rig, Entity target) {
		Vec3 camera = vec(rig.pose().pos());
		double up = Math.tan(Math.toRadians(rig.fov() / 2));
		for (double down : new double[] {0, BODY}) {
			Vec3 at = target.getEyePosition().subtract(0, down, 0);
			// Seen from the camera, which looks along z.
			Vec3 seen = at.subtract(camera).yRot((float) Math.toRadians(rig.pose().yaw())).xRot((float) Math.toRadians(rig.pose().pitch()));
			if (seen.z > 0 && Math.abs(seen.y) < seen.z * up && Math.abs(seen.x) < seen.z * up * ASPECT && clear(camera, at, target)) {
				return true;
			}
		}
		return false;
	}

	/** Whether the target fills the picture, or is not in it any more. */
	private boolean ruined(CameraRig rig, Entity target) {
		if (rig.shown() == 0) {
			// The camera is still where the last shot left it.
			unseen = passes = 0;
			return false;
		}
		unseen = !meantToShow(rig) || inPicture(rig, target) ? 0 : unseen + 1;
		passes = vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < TOO_NEAR ? passes + 1 : 0;
		return unseen >= (shot.follows() ? UNSEEN_CHASE : UNSEEN) || switch (shot.kind()) {
			// It finds its way round corners by itself, and is only left when it is really too near.
			case CHASE, STAIRS -> passes > PASSES || vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < TOUCHES;
			// The camera glides in, and would be too near before the next look.
			case SIDE, ORBIT, PURSUIT, HERO, SURPRISE -> vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < IN_THE_FACE + GLIDES_IN || pressed(rig, target);
			// Something has come before a camera far up. To jump nearer is worse than a cut.
			case HIGH, TOP, CRANE -> pressed(rig, target) || Framing.squeezed(vec(rig.pose().pos()).distanceTo(target.getEyePosition()), Framing.distance(shot.after(rig.shown())));
			case REVEAL -> vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < IN_THE_FACE;
			case MONSTER -> !justCame(hunter) || vec(rig.pose().pos()).distanceTo(hunter.getEyePosition()) < IN_THE_FACE;
			case HUNTER -> !justCame(hunter);
			case CAMERA, FIRST_PERSON -> false;
		};
	}

	/** Which way the target goes in a shot that moves along with it, or null. */
	private CameraRig.@Nullable Way way(Shot shot) {
		return switch (shot.kind()) {
			case CHASE, STAIRS, SIDE, HERO -> heading::yaw;
			case PURSUIT -> this::awayFromHunter;
			case ORBIT, CAMERA, FIRST_PERSON, HUNTER, SURPRISE, HIGH, TOP, CRANE, REVEAL, MONSTER -> null;
		};
	}

	/** Whether walls leave a chase no room at its angle, as in a corridor, or did a moment ago; and on stairs. */
	private boolean narrow(Shot shot) {
		if (!shot.follows() || trailSight < NEAREST_CHASE) {
			return false;
		}
		if (shot.kind() == Shot.Kind.STAIRS) {
			return true;
		}
		Pos eyes = pos(subject.getEyePosition());
		Pos at = Framing.place(shot, eyes, heading.yaw(1));
		if (clearDistance(subject, eyes, at) < Framing.distance(shot) || !elbowRoom(at, eyes, subject, ELBOW_ROOM)) {
			if (shot == this.shot) {
				narrowUntil = now() + ON_TRAIL;
			}
			return true;
		}
		return shot == this.shot && now() < narrowUntil;
	}

	/** Straight away from the hunter: whoever flees may look over the shoulder without the camera swinging round. */
	private float awayFromHunter(float partialTick) {
		if (hunter == null) {
			return heading.yaw(partialTick);
		}
		Vec3 from = hunter.getPosition(partialTick);
		Vec3 to = subject.getPosition(partialTick);
		return (float) Math.toDegrees(Math.atan2(from.x - to.x, to.z - from.z));
	}

	private void show(CameraRig rig, Shot next) {
		// From right before the face there is no way on but a cut.
		boolean near = vec(rig.pose().pos()).distanceTo(subject.getEyePosition()) < TOO_NEAR;
		if (next.continues(shot) && !near && rig.target().filter(t -> t == subject).isPresent()) {
			shot = next;
			rig.goOn(next, way(next));
			return;
		}
		shot = next;
		narrowUntil = 0;
		onTrail = narrow(next) ? 1 : 0;
		double sight = notFromBelow();
		rig.trail(trail, onTrail, sight, lift(sight));
		rig.level(next.kind() == Shot.Kind.MONSTER || next.kind() == Shot.Kind.HUNTER ? Double.NaN : eyeLevel);
		var camera = next.kind() == Shot.Kind.CAMERA ? cameras.get(next.camera()) : null;
		Pos before = rig.pose().pos();
		boolean cut = shot != null || rig.active();
		if (next.kind() == Shot.Kind.MONSTER) {
			known.put(hunter.getUUID(), now());
		}
		rig.direct(next, next.kind() == Shot.Kind.HUNTER || next.kind() == Shot.Kind.MONSTER ? hunter : subject, camera, way(next), next.kind() == Shot.Kind.REVEAL ? track : null);
		if (cut) {
			Finish.get().cut(before, pos(subject.position()));
		}
	}
}
