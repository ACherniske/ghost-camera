package ghostcam.client.director;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.Keys;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.camera.SightLine;
import ghostcam.client.target.Targets;
import ghostcam.client.ui.PlayerInfo;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.Follow;
import ghostcam.core.camera.Level;
import ghostcam.core.camera.Trail;
import ghostcam.core.director.Ambush;
import ghostcam.core.director.Climb;
import ghostcam.core.director.CloseCall;
import ghostcam.core.director.Danger;
import ghostcam.core.director.Entrance;
import ghostcam.core.director.Event;
import ghostcam.core.director.Framing;
import ghostcam.core.director.Hazards;
import ghostcam.core.director.Heading;
import ghostcam.core.director.Hesitation;
import ghostcam.core.director.Operator;
import ghostcam.core.director.Places;
import ghostcam.core.director.Point;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.function.DoubleFunction;
import java.util.random.RandomGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.polarbear.PolarBear;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.monster.illager.SpellcasterIllager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.SpeleothemBlock;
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
	/** With less room than this, it soon comes as near. */
	private static final double PRESSED = 1.9;
	/** How far from the target a camera is at least that shows it together with something. */
	private static final double TOGETHER = 2.1;
	/** The same for a close-up of a face. */
	private static final double FILLS = 1.25;
	/** Looking up at the target by more degrees than this, as when it climbs away from a low camera, one sees only the ceiling. */
	private static final double FROM_BELOW = 32;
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
	/** Looking up by more degrees than this from nearer than that, for so many ticks: somebody climbs away from a chase that has no room to go along. */
	private static final double CLIMBS_AWAY = 22;
	private static final double RIGHT_BELOW = 2.5;
	private static final int LOOKS_UP_FOR = 5;
	/** The chases that may come next when it has climbed out from under a roof, and from how near that matters. */
	private static final List<Shot> BEHIND_IT = List.of(new Shot(Shot.Kind.CHASE, 0, 0, 4, 1.2, 0, 1), new Shot(Shot.Kind.CHASE, 0, 0, 4, 0.3, 0, 1), new Shot(Shot.Kind.CHASE, 0, 0, 3.6, 1, 0, 1));
	private static final double FROM_BELOW_IT = 4.5;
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
	private static final double KNOWN_BESIDE = 1.8;
	private static final double KNOWN_ABOVE = 2.5;
	private static final double KNOWN_HUNTER = 1.5;
	private static final double KNOWN_SURPRISE = 2;
	/** For so many seconds a shot in danger must have the mob in the picture. */
	private static final double KNOWN_MOB = 2;
	/** Degrees by which the target may turn off, and for how many seconds a camera that nobody placed must see it then too. */
	private static final double[] TURNS = {40, -40, 80, -80};
	/** Those for a camera that goes along, beside the target and far above it. */
	private static final double[] TURNS_OFF = {0, 40, -40};
	private static final double[] TURNS_ROUND = {0, 40, -40, 80, -80};
	private static final double TURNED = 1.8;
	/** How much room there must be round the lens, and how far before it. */
	private static final double LENS = 0.4;
	private static final double ABOVE_LENS = 0.65;
	private static final double BEFORE_LENS = 1.6;
	/** The same for a camera that stands still, whose picture shows them for longer. */
	private static final double NEAR_THINGS = 3;
	/** How high above the eyes a chase goes under a thing, how many seconds before it, and how long it stays low. */
	private static final double DUCKED = 0.2;
	/** How far a shulker opens only to look. */
	private static final double PEEKS = 0.35;
	/** For how many seconds a mob that is out of sight is still a danger. */
	private static final double OUT_OF_VIEW = 3;
	/** How often a shot is looked at in advance for plants, signs and the like before the target, how often they may be, and for how many ticks they then may. */
	private static final int PLANT_LOOKS = 8;
	private static final int PLANTS_MAY = 1;
	private static final int BEHIND_PLANTS = 6;
	/** The same where that is still right below a lantern. */
	private static final double DUCKED_LOW = -0.2;
	private static final double DUCKS_BEFORE = 1.6;
	/** Where the camera of a chase is that has not begun. */
	private static final double USUAL_HEIGHT = 1;
	private static final double USUAL_DISTANCE = 3.5;
	private static final double DUCKS_AFTER = 2;
	/** How far below the eyes the chest is, as a part of the height. */
	private static final double CHEST = 0.2;
	/** How far a book stands up from its lectern. */
	private static final double BOOK = 0.3;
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
	/** Blocks a second up or down that are a fall and no stairs, and for how many seconds after it the next one may come: on a track the level parts are longer. */
	private static final double FALLS = 2.5;
	private static final double FALLS_ON = 0.8;
	private static final double TRACK_ON = 4;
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
	/** The same for a close-up of the face: whoever only slows down is gone at once. */
	private static final double STANDS_FOR_FACE = 0.7;
	/** For so many seconds there must be room for a picture of the target and what does not move. */
	private static final double KNOWN_TOGETHER = 2.2;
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
	/** For how many seconds ahead the way is looked at for hazards, how far at least and at most, and how fast one goes who may run into one. */
	private static final double WARNS = 1.6;
	private static final double WARNS_LEAST = 3;
	private static final double WARNS_MOST = 9;
	private static final double RUNS_INTO = 2;
	/** A hazard so near to one that has been shown is the same one, for {@link #FORGOTTEN} seconds. */
	private static final double SAME_HAZARD = 8;
	/** As {@link Ambush#ANGLES}, but it is over the shoulder in a narrow passage too. */
	private static final List<Integer> POINT_ANGLES = List.of(25, -25, 16, -16, 45, -45, 65, -65);
	/** The same for a target that hesitates: it may turn back, and the camera must not be in its way. */
	private static final List<Integer> TURNS_BACK_ANGLES = List.of(65, -65, 45, -45, 25, -25, 16, -16);
	/** How near a mob is that may hit at any moment. */
	private static final double STRIKES = 3;
	/** Degrees between the target and a thing in the picture, so that it does not hide it. */
	private static final double APART = 8;
	/** The field of view of somebody's eyes, how much of it a mob may fill, and how near the middle of it, as a cosine. */
	private static final double EYES_FOV = 70;
	private static final double FILLED = 0.35;
	private static final double BEFORE_THE_EYES = 0.6;
	/** How many ticks before it stopped the target saw what made it stop, and how far away that may be. */
	private static final int SAW_BEFORE = 14;
	private static final double SAW_LEAST = 4;
	private static final double SAW_MOST = 20;
	/** How dark it is where a silhouette stands, how bright behind it, and how far away that may be. */
	private static final int DARK = 7;
	private static final int BRIGHT = 12;
	private static final double SILHOUETTE_ROOM = 3.4;
	/** Seconds until somebody has come through the door that a camera waits behind. */
	private static final double COMES_IN = 2.2;
	/** How far below the eyes a camera looks at a face, and one that runs beside the feet. */
	private static final double FACE = 0.12;
	private static final double FEET = 0.95;
	/** How far from what the hand is at to the body a close-up of it looks. */
	private static final double WITH_HER = 0.45;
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
	/** For how many ticks plants or the like have hidden the target. */
	private int behind;
	/** For how many ticks a chase has looked up at the target from right below it. */
	private int steep;
	/** For how many ticks a chase has looked up at a target that climbs. */
	private int under;
	/** Whether there is room for one behind the target there. */
	private boolean outside;
	/** What the target has just come to see, and until when that is news. */
	private @Nullable Entity spotted;
	private double spottedUntil;
	/** When each mob last had a target in sight. */
	private final Map<UUID, Double> inView = new HashMap<>();
	private boolean stillComesForTest;
	/** What the viewer must see together with the target, why, and until when that is news. */
	private @Nullable Vec3 point;
	private Point.@Nullable Reason reason;
	private double pointUntil;
	private final CloseCall closeCall = new CloseCall();
	private final Hesitation hesitation = new Hesitation();
	/** Where the target jumped over something bad. */
	private @Nullable Vec3 overAt;
	/** What it has looked at in the last ticks, the oldest first. */
	private final Deque<Vec3> looks = new ArrayDeque<>();
	/** Where hazards have been shown, and when. */
	private final Map<Vec3, Double> warned = new HashMap<>();
	/** What it opens now, or did last. */
	private @Nullable Vec3 used;
	private boolean uses;
	private boolean hurt;
	/** Where a camera sees it dark before a light: Minecraft's angle from it to the light, or null. */
	private @Nullable Double lightAt;
	private final Climb climb = new Climb();
	private double fallsUntil;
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
	private double lowUntil;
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

	/** Whether the target is in danger, and from whom if that is known. */
	public boolean inDanger() {
		return inDanger;
	}

	public Optional<Entity> hunter() {
		return Optional.ofNullable(hunter);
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

	/** Shows the target's eyes only where no other shot has room, until this is asked again. It is the same setting as in the menu. */
	public void toggleEyes() {
		if (isOn()) {
			var settings = SettingsFile.get().settings();
			boolean avoids = settings.shot(Shot.Kind.FIRST_PERSON);
			SettingsFile.get().set(settings.withShot(Shot.Kind.FIRST_PERSON, !avoids));
			SettingsFile.get().save();
			CameraFile.tell(Component.translatable(avoids ? "ghostcam.director.no_eyes" : "ghostcam.director.eyes"));
		}
	}

	public boolean holds() {
		return on() && picker.holds();
	}

	public boolean avoidsEyes() {
		return on() && !SettingsFile.get().settings().shot(Shot.Kind.FIRST_PERSON);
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
		fallsUntil = 0;
		climbs = 0;
		level.reset();
		spotted = null;
		movedAt = now();
		wide = Double.NaN;
		corner = null;
		weak = false;
		saidFarewell = false;
		happened.clear();
		point = overAt = used = null;
		hurt = false;
		// Who stands at an open chest already has not just opened it.
		uses = hand(entity) != null;
		lightAt = null;
		closeCall.reset();
		hesitation.reset();
		looks.clear();
		warned.clear();
		inView.clear();
		Trail way = trails.remove(entity.getUUID());
		trail = way == null ? new Trail() : way;
		onTrail = 0;
		narrowUntil = 0;
		duckedUntil = lowUntil = 0;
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
		var settings = SettingsFile.get().settings();
		picker.wants(settings.shotsOff(), settings.pace().length);
		Shot next = picker.step(situation, now(), s -> good(s, subject), s -> lasts(s, subject), s -> showsMob(s, subject));
		if (next != shot) {
			show(rig, next);
		}
		keepToTrail(rig);
		duck(rig);
	}

	/** With several players, whoever has clearly the most going on is filmed. */
	private void followAction() {
		if (!SettingsFile.get().settings().on(Toggle.FOLLOW_ACTION)) {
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

	private Map<UUID, Spotlight.Signs> signs(Map<UUID, Entity> players) {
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
		double most = narrow(shot, rig.shown()) ? 1 : 0;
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
		if (subject != null && SettingsFile.get().settings().on(Toggle.FOLLOW_ACTION) && Minecraft.getInstance().level.getEntity(entity) instanceof Player player) {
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

	/** On the ground, or held by water, a ladder or a bed: what is higher is a jump. */
	private static boolean stands(Entity target) {
		return target.onGround() || target.isInWater() || target.isPassenger() || target instanceof LivingEntity living && (living.onClimbable() || living.isSleeping());
	}

	/** Whether the target has come into a big room, and the best corner of the one it is in. */
	private void lookRound(Entity target) {
		if (ticks % LOOKS_ROUND != 0) {
			return;
		}
		lightAt = light(target);
		Vec3 eyes = target.getEyePosition();
		double sum = 0;
		for (int i = 0; i < DIRECTIONS; i++) {
			Vec3 way = new Vec3(SIGHT, 0, 0).yRot((float) (2 * Math.PI * i / DIRECTIONS));
			sum += target.level().clip(new SightLine(eyes, eyes.add(way), target)).getLocation().distanceTo(eyes);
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
		Pos here = pos(eyes);
		// Not outside its windows.
		var room = room(target, SightLine::inside);
		// From the corner itself, small things count too.
		Pos best = Vantage.corner(here, heading.yaw(1), ahead, (from, to) -> from.equals(here) || clearOfThings(vec(from), vec(to), target) ? room.clear(from, to) : 0);
		corner = best == null ? null : new Camera("corner", "corner", best, 0, 0, CORNER_FOV, CameraKind.LOOK_AT_TARGET);
	}

	/** Whether nothing small, such as a lantern, is so near before a still camera that it looks big. */
	public static boolean clearOfThings(Vec3 camera, Vec3 to, Entity target) {
		Vec3 way = to.subtract(camera);
		way = way.normalize().scale(Math.min(way.length(), NEAR_THINGS));
		Vec3 beside = way.multiply(1, 0, 1).normalize().yRot((float) Math.PI / 2);
		// Wider with the distance, as the picture is. Lanterns hang above the way to somebody on the floor.
		for (int x = -2; x <= 2; x++) {
			for (int y = -2; y <= 2; y++) {
				if (!free(camera, camera.add(way).add(beside.scale(x * LENS * 1.5)).add(0, y * LENS * 1.5, 0), target)) {
					return false;
				}
			}
		}
		return true;
	}

	/** What walls and the edge of the zone leave of a way. */
	private static Reveal.Room room(Entity target) {
		return room(target, SightLine::new);
	}

	private static Reveal.Room room(Entity target, Look look) {
		return (from, to) -> {
			var hit = target.level().clip(look.line(vec(from), vec(to), target));
			double free = hit.getType() == HitResult.Type.MISS ? vec(from).distanceTo(vec(to)) : hit.getLocation().distanceTo(vec(from));
			return Math.min(free, GhostView.get().reach(from, to));
		};
	}

	private interface Look {
		SightLine line(Vec3 from, Vec3 to, Entity target);
	}

	/** The camera of a chase goes under what hangs in its way, such as lanterns, instead of through it. The next chase knows of it when it begins. */
	private void duck(CameraRig rig) {
		boolean chase = shot.kind() == Shot.Kind.CHASE;
		double height = !chase ? USUAL_HEIGHT : shot.end() == null ? shot.height() : Math.max(shot.height(), shot.end().height());
		Vec3 eyes = subject.getEyePosition();
		// Where it is or would be, but as high as it wants to be. It goes along with the target, and at first from beside to behind it.
		Vec3 camera = chase ? vec(rig.pose().pos()) : vec(trail.back(eyes(subject), Math.min(trailSight, USUAL_DISTANCE)));
		Vec3 at = new Vec3(camera.x, eyes.y + height, camera.z);
		Vec3 way = ahead(subject).scale(DUCKS_BEFORE);
		double free = subject.level().clip(new SightLine(eyes, eyes.add(way), subject)).getLocation().distanceTo(eyes);
		way = way.normalize().scale(free);
		if (height > DUCKED && !(clearBelow(at, way, subject) && clearBelow(at, new Vec3(eyes.x, at.y, eyes.z).subtract(at), subject))) {
			duckedUntil = now() + DUCKS_AFTER;
		}
		Vec3 under = new Vec3(camera.x, eyes.y + DUCKED, camera.z);
		// Not under a low ceiling, which has no end.
		if (height > DUCKED_LOW && free(under, under.add(0, ABOVE_LENS, 0), subject)
				&& !(clearBelow(under, way, subject) && clearBelow(under, new Vec3(eyes.x, under.y, eyes.z).subtract(under), subject))) {
			lowUntil = now() + DUCKS_AFTER;
		}
		rig.duck(now() < lowUntil ? DUCKED_LOW : now() < duckedUntil ? DUCKED : Double.POSITIVE_INFINITY);
	}

	/** The camera draws back from somebody who died, or else holds the last shot. After a while the next player's film begins. */
	private void waitForSubject() {
		CameraRig rig = CameraRig.get();
		if (!saidFarewell && shot != null && subject instanceof LivingEntity living && living.isDeadOrDying()) {
			saidFarewell = true;
			Pos body = pos(subject.position().add(0, 0.5, 0));
			if (rig.target().filter(t -> t == subject).isEmpty()) {
				cutToTheBody(rig, body);
			}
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
		var next = SettingsFile.get().settings().on(Toggle.FOLLOW_ACTION) ? spotlight.best(signs(players), now()).map(players::get) : Targets.players().stream().findFirst();
		next.ifPresent(p -> {
			film(p);
			spotlight.chosen(now(), false);
		});
	}

	/** From the view of whoever killed them, which goes on to look about. */
	private void cutToTheBody(CameraRig rig, Pos body) {
		Pos before = rig.pose().pos();
		Pos at = nearTheBody(body, before);
		// Another film after this one, or it would go on with the killer.
		picker.reset();
		hunter = null;
		shot = new Shot(Shot.Kind.ORBIT, 0, 0, Math.sqrt(vec(at).distanceToSqr(vec(body))), 0, 0, PATIENCE);
		rig.direct(shot, subject, null, null, new Reveal.Track(at, at));
		rig.lookAt(body);
		Finish.get().cut(before, body);
		PlayerInfo.get().cut();
	}

	/** Better with somebody before it than not at all, and else from where the killer saw it. */
	private Pos nearTheBody(Pos body, Pos killer) {
		var room = room(subject);
		Pos open = Vantage.near(body, killer, room, p -> !covered(p, subject));
		Pos at = open != null ? open : Vantage.near(body, killer, room, p -> true);
		return at != null ? at : killer;
	}

	private Situation look(CameraRig rig) {
		Entity target = subject;
		steep = shot != null && rig.shown() > 0 && shot.follows() && rig.pose().pitch() < -CLIMBS_AWAY && vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < RIGHT_BELOW ? steep + 1 : 0;
		heading.step((target.getX() - target.xo) * TICKS_PER_SECOND, (target.getZ() - target.zo) * TICKS_PER_SECOND, target.getViewYRot(1), 1 / TICKS_PER_SECOND);
		double step = Math.hypot(target.getX() - target.xo, target.getZ() - target.zo) * TICKS_PER_SECOND;
		speed = speed * SPEED_KEPT + step * (1 - SPEED_KEPT);
		if (speed > STANDS_SPEED) {
			movedAt = now();
		}
		climbs = climb.tick(target.getY(), target.onGround() || target instanceof LivingEntity living && living.onClimbable());
		eyeLevel = level.tick(target.getEyeY(), stands(target));
		if (Math.abs(level.speed()) > FALLS && climbs == 0) {
			fallsUntil = now() + (target.getVehicle() instanceof AbstractMinecart ? TRACK_ON : FALLS_ON);
		}
		under = shot != null && rig.shown() > 0 && shot.follows() && rig.pose().pitch() < -CLIMBS_AWAY && vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < FROM_BELOW_IT ? under + 1 : 0;
		outside = under >= LOOKS_UP_FOR && BEHIND_IT.stream().anyMatch(s -> roomBehind(s, rig.pose().pos(), target));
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
		if (hurt && !this.hurt) {
			happens(Event.HURT);
		}
		this.hurt = hurt;
		uses(target);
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
		boolean near = watch(rig, target) || inDanger && hunter != null && Targets.canFollow(hunter) && hunter.distanceTo(target) <= STRIKES;
		return withEvents(new Situation(speed, inDanger, after != null, List.copyOf(cameras.keySet()), shot != null && spoiled(rig, target),
				sneaking == null ? null : new Surprise(placeFor(target, sneaking)), shot != null && ruined(rig, target), newPlace(target), entrance(after, target)))
				.spotting(spotted == null || shot != null && aboutHunter(shot) ? null : new Surprise(placeFor(target, spotted)))
				.at(point == null || now() >= pointUntil || shot != null && shot.kind() == Shot.Kind.TOGETHER ? null : new Point(reason, placeFor(target, point, reason == Point.Reason.HESITATES ? TURNS_BACK_ANGLES : POINT_ANGLES)))
				.near(near).lost(shot != null && rig.shown() > 0 && (rig.lost() || steep == LOOKS_UP_FOR || outside)).backlit(lightAt == null ? null : lightAt - target.getViewYRot(1)).falling(now() < fallsUntil);
	}

	/** Looks for what the target runs into, jumps over, or stops for. Whether something may happen to it at any moment. */
	private boolean watch(CameraRig rig, Entity target) {
		Hazards.Ground ground = ground(target.level());
		Pos feet = pos(target.position());
		boolean stands = stands(target);
		boolean over = !stands && Hazards.over(feet, ground);
		if (over) {
			overAt = target.position();
		}
		boolean made = closeCall.tick(stands, over, target.getY());
		boolean hesitates = hesitation.tick((target.getX() - target.xo) * TICKS_PER_SECOND, (target.getZ() - target.zo) * TICKS_PER_SECOND, now());
		Vec3 saw = looks.isEmpty() ? null : looks.peekFirst();
		looks.addLast(target.pick(SAW_MOST, 1, false).getLocation());
		if (looks.size() > SAW_BEFORE) {
			looks.removeFirst();
		}
		var ahead = speed < RUNS_INTO ? null : Hazards.ahead(feet, heading.yaw(1), Math.clamp(speed * WARNS, WARNS_LEAST, WARNS_MOST), ground);
		warned.values().removeIf(at -> now() - at > FORGOTTEN);
		if (shot != null && shot.kind() == Shot.Kind.TOGETHER) {
			return closeCall.over();
		}
		if (made && overAt != null) {
			news(Point.Reason.CLOSE, overAt);
		} else if (ahead != null) {
			// Over the spikes, or a little over the floor.
			Vec3 at = vec(ahead.at()).add(0, ahead.kind() == Hazards.Kind.SPIKES ? 1 : 0.2, 0);
			// What is behind a corner is no news yet.
			if (clear(target.getEyePosition(), at, target) && warned.keySet().stream().noneMatch(w -> w.distanceTo(at) < SAME_HAZARD)) {
				if (shot != null && shows(rig, target, at)) {
					warned.put(at, now());
				} else {
					news(Point.Reason.HAZARD, at);
				}
			}
		} else if (hesitates && saw != null && saw.distanceTo(target.getEyePosition()) >= SAW_LEAST) {
			// A little before what it saw.
			Vec3 at = saw.add(target.getEyePosition().subtract(saw).normalize().scale(0.3));
			if (shot == null || !shows(rig, target, at)) {
				news(Point.Reason.HESITATES, at);
			}
		}
		return closeCall.over();
	}

	private void news(Point.Reason reason, Vec3 at) {
		this.reason = reason;
		point = at;
		pointUntil = now() + NEWS;
	}

	/** Whether the current picture shows a place, and the target does not hide it. */
	private boolean shows(CameraRig rig, Entity target, Vec3 at) {
		if (shot.kind() == Shot.Kind.FIRST_PERSON) {
			return inPicture(rig, at, target);
		}
		Vec3 from = vec(rig.pose().pos());
		double apart = at.subtract(from).normalize().dot(target.getEyePosition().subtract(0, BODY, 0).subtract(from).normalize());
		return inPicture(rig, at, target) && apart < Math.cos(Math.toRadians(APART));
	}

	/** What the blocks do to somebody who comes to them. Sculk only listens. */
	private static Hazards.Ground ground(BlockGetter level) {
		return (x, y, z) -> {
			BlockPos at = new BlockPos(x, y, z);
			var state = level.getBlockState(at);
			if (state.getFluidState().is(FluidTags.LAVA)) {
				return Hazards.Block.LAVA;
			}
			if (state.getBlock() instanceof BaseFireBlock || state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT)) {
				return Hazards.Block.FIRE;
			}
			if (state.is(Blocks.MAGMA_BLOCK)) {
				return Hazards.Block.MAGMA;
			}
			if (state.getBlock() instanceof SpeleothemBlock && state.getValue(SpeleothemBlock.TIP_DIRECTION) == Direction.UP) {
				return Hazards.Block.SPIKES;
			}
			return state.getFluidState().isEmpty() && state.getCollisionShape(level, at).isEmpty() ? Hazards.Block.FREE : Hazards.Block.SOLID;
		};
	}

	/** Whether the target has just opened a chest. */
	private void uses(Entity target) {
		Vec3 now = hand(target);
		if (now != null && !uses) {
			used = now;
			happens(Event.USES);
		}
		uses = now != null;
	}

	/** Where the target has its hand in a chest, or null. */
	private static @Nullable Vec3 hand(Entity target) {
		if (target.pick(REACH, 1, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			// A lever is pulled before any camera is there.
			if (looksIntoAChest(target)) {
				return hit.getLocation().add(target.getEyePosition().subtract(hit.getLocation()).normalize().scale(0.15));
			}
		}
		return null;
	}

	/** Which way there is a light far behind the target, if it stands in the dark. */
	private @Nullable Double light(Entity target) {
		Vec3 eyes = target.getEyePosition();
		if (target.level().getMaxLocalRawBrightness(BlockPos.containing(eyes)) > DARK) {
			return null;
		}
		for (int i = 0; i < DIRECTIONS; i++) {
			Vec3 way = new Vec3(1, 0, 0).yRot((float) (2 * Math.PI * i / DIRECTIONS));
			Vec3 end = target.level().clip(new SightLine(eyes, eyes.add(way.scale(SIGHT)), target)).getLocation().subtract(way.scale(0.3));
			if (end.distanceTo(eyes) >= SILHOUETTE_ROOM && target.level().getMaxLocalRawBrightness(BlockPos.containing(end)) >= BRIGHT
					&& clearDistance(target, pos(eyes), pos(eyes.subtract(way.scale(SILHOUETTE_ROOM)))) >= SILHOUETTE_ROOM - Follow.WALL_GAP) {
				return Ambush.yaw(pos(eyes), pos(end), 0);
			}
		}
		return null;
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
		if (shot.kind() == Shot.Kind.TOGETHER && point != null) {
			mob = Math.IEEEremainder(yaw(from, point) - yaw(from, eyes), 360);
		}
		Vec3 aim = switch (shot.kind()) {
			case HAND -> used.lerp(eyes.subtract(0, FEET / 2, 0), WITH_HER);
			case FACE -> eyes.subtract(0, FACE, 0);
			case LOW -> eyes.subtract(0, FEET, 0);
			case CHASE, SIDE, ORBIT, CAMERA, FIRST_PERSON, HUNTER, SURPRISE, PURSUIT, HERO, HIGH, TOP, CRANE, REVEAL, MONSTER, STAIRS, TOGETHER, FLY_BY, PASS_OVER, DOORWAY, SILHOUETTE -> eyes;
		};
		return operator.frame(shot, new Operator.View(pose.yaw(), rig.fov(), heading.yaw(partialTick), speed, inDanger, mob, part(pose.pos(), rig.fov(), subject),
				Math.IEEEremainder(yaw(from, aim) - yaw(from, eyes), 360), shot.kind() == Shot.Kind.LOW ? Framing.aimBelow(pitch(from, aim) - pitch(from, eyes), pose.pitch() - pitch(from, eyes)) : pitch(from, aim) - pitch(from, eyes)), seconds, motion);
	}

	private static double yaw(Vec3 from, Vec3 to) {
		return Math.toDegrees(Math.atan2(from.x - to.x, to.z - from.z));
	}

	private static double pitch(Vec3 from, Vec3 to) {
		return Math.toDegrees(Math.atan2(from.y - to.y, Math.hypot(to.x - from.x, to.z - from.z)));
	}

	/** Whether a mob has gone into the wall, as a vex does. */
	private static boolean inRock(@Nullable Entity mob) {
		return mob != null && mob.level().getBlockState(BlockPos.containing(mob.getEyePosition())).isSolidRender();
	}

	/** Whether a shot is over with the mob it began with. */
	private static boolean aboutHunter(Shot shot) {
		return switch (shot.kind()) {
			case HUNTER, SURPRISE, PURSUIT, MONSTER -> true;
			case CHASE, SIDE, ORBIT, CAMERA, FIRST_PERSON, HERO, HIGH, TOP, CRANE, REVEAL, STAIRS, TOGETHER, FACE, HAND, FLY_BY, PASS_OVER, LOW, DOORWAY, SILHOUETTE -> false;
		};
	}

	/** The nearest hostile mob that comes up without being noticed, or null. */
	private @Nullable Entity sneakingUpOn(Entity target) {
		boolean busy = looksIntoAChest(target);
		Entity nearest = null;
		double least = Double.POSITIVE_INFINITY;
		for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
			if (entity == target || !(entity instanceof Mob mob) || !(entity instanceof Enemy) || unseen(mob) || !Targets.canFollow(entity) || mob.distanceTo(target) > NOTICED) {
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
		return placeFor(target, mob.getEyePosition(), Ambush.ANGLES);
	}

	private static @Nullable Double placeFor(Entity target, Vec3 point, List<Integer> angles) {
		Pos eyes = pos(target.getEyePosition());
		Pos head = pos(point);
		for (int angle : angles) {
			double yaw = Ambush.yaw(eyes, head, angle);
			Pos camera = Ambush.camera(eyes, yaw, Ambush.DISTANCE);
			// A little further, as the camera keeps off walls.
			if (Ambush.framed(camera, eyes, head) && sees(Ambush.camera(eyes, yaw, Ambush.DISTANCE + 0.5), target, CAMERA_NEAR)
					&& clear(new Vec3(camera.x(), camera.y(), camera.z()), point, target)) {
				return yaw - target.getViewYRot(1);
			}
		}
		return null;
	}

	private static Pos pos(Vec3 at) {
		return new Pos(at.x, at.y, at.z);
	}

	private static boolean clear(Vec3 from, Vec3 to, Entity target) {
		return target.level().clip(new SightLine(from, to, target)).getType() == HitResult.Type.MISS;
	}

	private static double facing(Mob mob, Entity target) {
		return mob.getViewVector(1).dot(target.getEyePosition().subtract(mob.getEyePosition()).normalize());
	}

	/** Blocks a second by which the mob comes closer. */
	private static double closing(Mob mob, Entity target) {
		double before = new Vec3(mob.xo, mob.yo, mob.zo).distanceTo(new Vec3(target.xo, target.yo, target.zo));
		return (before - mob.distanceTo(target)) * TICKS_PER_SECOND;
	}

	/** Whether nobody can see the mob, not even by what it wears or holds. */
	private static boolean unseen(Mob mob) {
		return mob.isInvisible() && !mob.isCurrentlyGlowing() && Arrays.stream(EquipmentSlot.values()).allMatch(slot -> mob.getItemBySlot(slot).isEmpty());
	}

	/** Whether a mob does what the game shows of an attack before it hits. Some do so from where they are, and without looking angry. */
	private static boolean attacks(Mob mob, Entity target) {
		return switch (mob) {
			case Guardian guardian -> guardian.getActiveAttackTarget() == target;
			case Ghast ghast -> ghast.isCharging();
			case Vex vex -> vex.isCharging();
			case SpellcasterIllager illager -> illager.isCastingSpell();
			case Creeper creeper -> creeper.getSwellDir() > 0;
			case Blaze blaze -> blaze.isOnFire();
			case Breeze breeze -> breeze.hasPose(Pose.INHALING) || breeze.hasPose(Pose.SHOOTING) || breeze.hasPose(Pose.LONG_JUMPING);
			case Shulker shulker -> shulker.getClientPeekAmount(1) > PEEKS;
			case PolarBear bear -> bear.isStanding() || bear.isAggressive();
			default -> mob instanceof NeutralMob neutral && (neutral.isAngry() || mob.isAggressive());
		};
	}

	/** Whether the mob and the target see each other, or did a moment ago: what is behind a wall is no danger that anybody can see. */
	private boolean sawEachOther(Mob mob, Entity target) {
		if (clear(mob.getEyePosition(), target.getEyePosition(), target)) {
			inView.put(mob.getUUID(), now());
			return true;
		}
		return now() - inView.getOrDefault(mob.getUUID(), Double.NEGATIVE_INFINITY) < OUT_OF_VIEW;
	}

	/** The nearest mob that seems to be after the target, or null. */
	private @Nullable Entity hunterOf(Entity target) {
		Entity nearest = null;
		double least = Double.POSITIVE_INFINITY;
		for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
			if (entity == target || !(entity instanceof Mob mob) || !(entity instanceof Enemy || entity instanceof NeutralMob) || unseen(mob) || !Targets.canFollow(entity)) {
				continue;
			}
			double distance = mob.distanceTo(target);
			boolean monster = entity instanceof Enemy;
			// Animals come near for other reasons too.
			if (distance < least && Danger.hunts(distance, facing(mob, target), monster && mob.isAggressive(), attacks(mob, target), monster ? closing(mob, target) : 0) && sawEachOther(mob, target)) {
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
		double fov = camera.fov() != null ? camera.fov() : Minecraft.getInstance().options.fov().get();
		if (sees(camera.pos(), target, CAMERA_NEAR) && seesAhead(camera.pos(), target) && Framing.big(part(camera.pos(), fov, target))) {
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
			case FIRST_PERSON -> !looksIntoAChest(target) && !mobFillsView(target);
			case STAIRS -> !outside && goodOnTrail(shot, target);
			case FLY_BY -> stands(shot, target) && seenAllAlong(shot, target, then -> track.to());
			case DOORWAY, HAND -> stands(shot, target);
			case PASS_OVER -> seenAllAlong(shot, target, then -> Framing.place(shot.after(then), pos(target.getEyePosition().add(ahead(target).scale(then))), heading.yaw(1))) && roomAllAlong(shot, target, heading.yaw(1)) && roomSoon(Framing.place(shot, pos(target.getEyePosition()), heading.yaw(1)), pos(target.getEyePosition()), target);
			case CHASE, SIDE, ORBIT, PURSUIT, HERO, HIGH, FACE, LOW, SILHOUETTE -> {
				if (shot.kind() == Shot.Kind.FACE && now() - movedAt < STANDS_FOR_FACE) {
					yield false;
				}
				if (shot.kind() == Shot.Kind.CHASE && narrow(shot, 0)) {
					yield !outside && goodOnTrail(shot, target);
				}
				Pos eyes = pos(target.getEyePosition());
				Pos at = Framing.place(shot, eyes, shot.kind() == Shot.Kind.CHASE ? heading.yaw(1) : way(shot) == null ? target.getViewYRot(1) : way(shot).yaw(1));
				yield !behindThings(vec(at), vec(eyes), target) && Framing.roomy(clearDistance(target, eyes, at), Framing.distance(shot)) && !covered(at, target) && whole(at, target) && freeLens(at, eyes, target) && showsChest(at, target)
						&& (shot.kind() != Shot.Kind.CHASE || elbowRoom(at, eyes, target, shot.distance() < WIDE ? ELBOW_ROOM : WIDE_ROOM))
						&& (shot.kind() != Shot.Kind.HERO && shot.kind() != Shot.Kind.FACE && shot.kind() != Shot.Kind.LOW || !looksIntoAChest(target) && noPlants(shot, target, way(shot).yaw(1), ahead(target)))
						&& (shot.kind() != Shot.Kind.PURSUIT || showsHunter(at, target))
						&& (shot.kind() != Shot.Kind.SIDE && shot.kind() != Shot.Kind.HIGH && shot.kind() != Shot.Kind.LOW || roomSoon(at, eyes, target))
						&& (shot.kind() != Shot.Kind.LOW || clear(vec(at), knees(vec(eyes)), target));
			}
			case TOP, CRANE -> roomAllAlong(shot, target) && seenAllAlong(shot, target, then -> Framing.place(shot.after(then), pos(target.getEyePosition().add(ahead(target).scale(then))), target.getViewYRot(1)))
					&& (shot.kind() != Shot.Kind.TOP || clear(target.getEyePosition(), target.getEyePosition().add(0, OPEN, 0), target)
					&& roomAround(Framing.place(shot, pos(target.getEyePosition()), target.getViewYRot(1)), target, TOP_ROOM))
					&& roomSoon(Framing.place(shot, pos(target.getEyePosition()), target.getViewYRot(1)), pos(target.getEyePosition()), target);
			case MONSTER -> keepsComing(hunter) && !inRock(hunter) && roomAllAlong(shot, hunter) && noPlants(shot, hunter, hunter.getViewYRot(1), charge(hunter, target));
			case REVEAL -> now() - movedAt >= STANDS && reveals(shot, target);
			case SURPRISE, TOGETHER -> true;
		};
	}

	/** Whether no window is between the camera and the target. */
	private static boolean sameRoom(Pos camera, Entity target) {
		return target.level().clip(SightLine.inside(target.getEyePosition(), vec(camera), target)).getType() == HitResult.Type.MISS;
	}

	/** Finds a place for a camera that stands still. */
	private boolean stands(Shot shot, Entity target) {
		Pos eyes = pos(target.getEyePosition());
		Pos at = switch (shot.kind()) {
			case FLY_BY -> Places.flyBy(eyes, heading.yaw(1), speed, shot.yawOffset(), room(target));
			case DOORWAY -> Places.doorway(eyes, heading.yaw(1), speed, shot.yawOffset(), room(target));
			case HAND -> used == null ? null : Places.hand(eyes, pos(used), shot.yawOffset(), room(target));
			default -> null;
		};
		if (at == null || covered(at, target) || !sameRoom(at, target)) {
			return false;
		}
		track = new Reveal.Track(at, at);
		return true;
	}

	/** Where a camera on the way the target came would be. */
	private Vec3 onTrail(Shot shot, Pos eyes) {
		Pos on = trail.back(eyes, Math.min(shot.distance(), trailSight));
		return new Vec3(on.x(), on.y() + Math.min(shot.height(), 0.5), on.z());
	}

	/** Whether a camera on the way the target came shows it well. */
	private boolean goodOnTrail(Shot shot, Entity target) {
		// Down a corridor, somebody far off is lost.
		if (trailSight < TRAIL_LEAST || shot.distance() >= WIDE) {
			return false;
		}
		Pos at = pos(onTrail(shot, eyes(target)));
		return vec(at).distanceTo(target.getEyePosition()) >= NEAREST_CHASE * 1.2 && !covered(at, target) && clear(vec(at), target.getEyePosition(), target) && showsChest(at, target);
	}

	/** Whether a camera that goes along with the target still has room and a free way in a while. */
	private boolean lasts(Shot shot, Entity target) {
		return switch (shot.kind()) {
			case CHASE, SIDE, ORBIT, PURSUIT, HERO, FACE, LOW -> {
				if (shot.kind() == Shot.Kind.CHASE && trailSight >= TRAIL_LEAST) {
					// Whatever comes, it can go where the target went.
					yield true;
				}
				if (shot.kind() != Shot.Kind.CHASE && !(freeAhead(target, KNOWN_BESIDE) && roomIfItTurns(shot, target))) {
					yield false;
				}
				Pos eyes = pos(target.getEyePosition());
				Pos at = Framing.place(shot, eyes, shot.kind() == Shot.Kind.CHASE ? heading.yaw(1) : way(shot) == null ? target.getViewYRot(1) : way(shot).yaw(1));
				Vec3 way = ahead(target).scale(shot.seconds());
				// As far as it can go straight on; nobody knows where it turns then.
				double free = target.level().clip(new SightLine(vec(eyes), vec(eyes).add(way), target)).getLocation().distanceTo(vec(eyes));
				way = way.normalize().scale(Math.max(0, free - 0.5));
				boolean freeWay = freeWay(vec(at), way, target);
				// Further on there may be a corner that nobody knows of yet.
				way = way.scale(Math.min(1, LASTS / shot.seconds()));
				boolean inSight = true;
				for (int i = 1; i <= LOOKS && inSight; i++) {
					Vec3 then = way.scale((double) i / LOOKS);
					inSight = clear(vec(eyes).add(then), vec(at).add(then), target) && whole(pos(vec(at).add(then)), vec(eyes).add(then), target)
							&& (shot.kind() == Shot.Kind.CHASE || !tooNear(shot, clearDistance(target, pos(vec(eyes).add(then)), pos(vec(at).add(then)))))
							&& (shot.kind() != Shot.Kind.LOW || clear(vec(at).add(then), knees(vec(eyes).add(then)), target));
				}
				yield freeWay && inSight;
			}
			case CAMERA -> staysInSight(shot.camera(), target);
			case HUNTER -> hunter != null && freeAhead(target, KNOWN_HUNTER) && clear(hunter.getEyePosition(), target.getEyePosition().add(ahead(target).scale(KNOWN_HUNTER)), target);
			case PASS_OVER -> {
				Vec3 eyes = target.getEyePosition();
				boolean room = freeAhead(target, KNOWN_STILL) && roomIfItTurns(shot, target);
				for (int i = 1; i <= LOOKS && room; i++) {
					double then = KNOWN_STILL * i / LOOKS;
					Pos on = pos(eyes.add(ahead(target).scale(then)));
					Shot there = shot.after(then);
					room = Framing.roomy(clearDistance(target, on, Framing.place(there, on, heading.yaw(1))), Framing.distance(there));
				}
				yield room;
			}
			case HIGH, CRANE, SILHOUETTE -> freeAhead(target, KNOWN_ABOVE) && roomIfItTurns(shot, target);
			case SURPRISE, TOGETHER -> {
				Vec3 eyes = target.getEyePosition();
				Vec3 at = vec(Framing.place(shot, pos(eyes), target.getViewYRot(1)));
				// What does not move need not be shown at once.
				boolean mob = shot.kind() == Shot.Kind.SURPRISE;
				double known = mob ? KNOWN_SURPRISE : KNOWN_TOGETHER;
				boolean room = freeAhead(target, known);
				for (int i = 0; i <= LOOKS && room; i++) {
					Vec3 way = ahead(target).scale(known * i / LOOKS);
					double free = clearDistance(target, pos(eyes.add(way)), pos(at.add(way)));
					// Where walls bring the camera nearer, it still has to show the mob.
					Vec3 there = eyes.add(way).add(at.subtract(eyes).normalize().scale(Math.min(free, at.distanceTo(eyes))));
					room = free >= (mob ? PRESSED : TOGETHER) && (!mob || shows(pos(there), pos(eyes.add(way)), target));
				}
				yield room && roomIfItTurns(shot, target);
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
					// As far as it is not there yet, but long enough to understand it.
					if (then > KNOWN_MOB && eyes.distanceTo(target.getEyePosition()) < ARRIVED) {
						break;
					}
					Vec3 at = vec(Framing.place(shot.after(then), pos(eyes), hunter.getViewYRot(1)));
					inSight = clear(eyes, at, hunter) && whole(pos(at), eyes, hunter);
				}
				yield inSight;
			}
			case FIRST_PERSON, REVEAL, STAIRS, FLY_BY, DOORWAY, HAND -> true;
		};
	}

	/** Whether the target can go straight on for so long, or hardly goes at all. */
	private static boolean freeAhead(Entity target, double seconds) {
		Vec3 way = ahead(target);
		return way.length() < WALKS_OFF || clear(target.getEyePosition(), target.getEyePosition().add(way.scale(seconds)), target);
	}

	/** Whether a camera that goes along has room too if the target soon turns off a little, where it can. */
	private boolean roomIfItTurns(Shot shot, Entity target) {
		boolean above = shot.kind() == Shot.Kind.HIGH || shot.kind() == Shot.Kind.CRANE || shot.kind() == Shot.Kind.SILHOUETTE || shot.kind() == Shot.Kind.PASS_OVER;
		Vec3 way = ahead(target);
		if (above) {
			// From far up any door or roof is the end, whoever slowly goes there.
			way = way.length() < 0.1 ? Vec3.ZERO : way.normalize().scale(Math.max(way.length(), WALKS_OFF * 1.5));
		} else if (way.length() < WALKS_OFF) {
			return true;
		}
		Vec3 eyes = target.getEyePosition();
		Vec3 at = vec(Framing.place(shot, pos(eyes), way(shot) == null ? target.getViewYRot(1) : way(shot).yaw(1)));
		return Places.keepsRoom(pos(eyes), pos(at), pos(way.scale(KNOWN_BESIDE)), above ? TURNS_ROUND : TURNS_OFF, tooNear(shot) + Follow.WALL_GAP, room(target));
	}

	/** Whether walls that leave so much room bring the camera of a shot so near that it is over. */
	private static boolean tooNear(Shot shot, double room) {
		return room < tooNear(shot);
	}

	private static double tooNear(Shot shot) {
		return switch (shot.kind()) {
			case FACE -> Framing.squeezed(shot);
			case TOGETHER -> PRESSED;
			default -> Math.max(Framing.squeezed(shot), PRESSED);
		};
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

	/** The same for all that hangs above it and beside, which is small enough to be between two lines. */
	private static boolean clearBelow(Vec3 from, Vec3 way, Entity target) {
		if (!freeWay(from, way, target)) {
			return false;
		}
		Vec3 beside = way.multiply(1, 0, 1).normalize().yRot((float) Math.PI / 2).scale(LENS);
		for (int side = -1; side <= 1; side++) {
			for (double up : new double[] {ABOVE_LENS / 2, ABOVE_LENS}) {
				Vec3 at = from.add(beside.scale(side)).add(0, up, 0);
				if (!free(at, at.add(way), target)) {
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
		var hit = target.level().clip(new SightLine(vec(camera), Vec3.atCenterOf(chest.getBlockPos()), target));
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
		return roomAllAlong(shot, entity, entity.getViewYRot(1));
	}

	private static boolean roomAllAlong(Shot shot, Entity entity, double yaw) {
		Pos eyes = pos(entity.getEyePosition());
		for (int i = 0; i <= 4; i++) {
			Shot then = shot.after(shot.seconds() * i / 4);
			Pos at = Framing.place(then, eyes, yaw);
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
				var hit = entity.level().clip(new ClipContext(from.add(way), near.add(way), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entity));
				// Beside the target a wall far ahead is none, as it turns before it. But whoever comes at the camera must go straight on.
				if (hit.getType() != HitResult.Type.MISS && (shot.kind() != Shot.Kind.LOW || entity.level().getBlockState(hit.getBlockPos()).getCollisionShape(entity.level(), hit.getBlockPos()).isEmpty())) {
					return false;
				}
			}
		}
		return true;
	}

	/** Whether no plants, signs or the like hide the target for long if it goes on like this. */
	private static boolean seenAllAlong(Shot shot, Entity target, DoubleFunction<Pos> camera) {
		Vec3 now = target.getEyePosition();
		int hidden = 0;
		for (int i = 0; i <= PLANT_LOOKS; i++) {
			double then = shot.seconds() * i / PLANT_LOOKS;
			Vec3 eyes = now.add(ahead(target).scale(then));
			if (!clear(now, eyes, target)) {
				break;
			}
			hidden += behindThings(vec(camera.apply(then)), eyes, target) ? 1 : 0;
		}
		return hidden <= PLANTS_MAY;
	}

	/** Whether a shot behind plants is left for a chase. A chase stays, as in a field of tall grass there is nothing better. */
	private boolean plantsMatter() {
		return switch (shot.kind()) {
			case SIDE, ORBIT, HERO, HIGH, TOP, CRANE, TOGETHER, FACE, FLY_BY, PASS_OVER, LOW, SILHOUETTE -> true;
			case CHASE, STAIRS, PURSUIT, CAMERA, FIRST_PERSON, HUNTER, SURPRISE, REVEAL, MONSTER, HAND, DOORWAY -> false;
		};
	}

	/** Whether anything at all, also what one can walk through, is before both the head and the body. */
	private static boolean behindThings(Vec3 camera, Vec3 eyes, Entity target) {
		return !free(camera, eyes, target) && !free(camera, eyes.subtract(0, BODY, 0), target);
	}

	/** Which way a mob will go and how fast: it has only just begun to run. */
	private static Vec3 charge(Entity mob, Entity target) {
		return target.position().subtract(mob.position()).multiply(1, 0, 1).normalize().scale(CHARGE);
	}

	/** Looks for something from behind which the camera can come out. */
	private boolean reveals(Shot shot, Entity target) {
		Pos eyes = pos(target.getEyePosition());
		track = Reveal.find(eyes, heading.yaw(1), shot.yawOffset(), room(target));
		return track != null && !covered(track.to(), target) && sameRoom(track.to(), target) && sees(track.to(), target, CAMERA_NEAR) && seesAhead(track.to(), target) && whole(track.to(), target) && freeLens(track.to(), pos(target.getEyePosition()), target)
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

	private static Vec3 knees(Vec3 eyes) {
		return eyes.subtract(0, Places.KNEES, 0);
	}

	/** How far the target goes in a moment. */
	private static Vec3 ahead(Entity target) {
		return new Vec3((target.getX() - target.xo) * TICKS_PER_SECOND * AHEAD, 0, (target.getZ() - target.zo) * TICKS_PER_SECOND * AHEAD);
	}

	/** Whether a camera that looks at the target has the mob after it in the picture too. */
	private boolean showsHunter(Pos camera, Entity target) {
		return shows(camera, pos(target.getEyePosition()), target);
	}

	private boolean shows(Pos camera, Pos eyes, Entity target) {
		return hunter != null && Targets.canFollow(hunter) && hunter.distanceTo(target) <= HUNTER_FAR
				&& Ambush.framed(camera, eyes, pos(hunter.getEyePosition())) && clear(vec(camera), hunter.getEyePosition(), target);
	}

	/** Whether the mob that is after the target is in the picture of a shot, and still is in a while. */
	private boolean showsMob(Shot shot, Entity target) {
		if (hunter == null) {
			return false;
		}
		Vec3 eyes = target.getEyePosition();
		return switch (shot.kind()) {
			// These are of the mob, and whoever asks for them has looked.
			case HUNTER, MONSTER, SURPRISE -> true;
			case FIRST_PERSON -> Ambush.inView(target.getViewVector(1).dot(hunter.getEyePosition().subtract(eyes).normalize()), clear(eyes, hunter.getEyePosition(), target), false);
			case CAMERA -> keepsMob(target, then -> cameras.get(shot.camera()).pos());
			case CHASE, SIDE, ORBIT, PURSUIT, HERO, HIGH, TOP, CRANE, TOGETHER, FACE, PASS_OVER, LOW, STAIRS, SILHOUETTE -> keepsMob(target, then -> {
				Pos on = pos(eyes.add(ahead(target).scale(then)));
				Pos at = Framing.place(shot.after(then), on, way(shot) == null ? target.getViewYRot(1) : way(shot).yaw(1));
				// Walls bring the camera nearer.
				double free = Math.min(clearDistance(target, on, at), vec(at).distanceTo(vec(on)));
				return pos(vec(on).add(vec(at).subtract(vec(on)).normalize().scale(free)));
			});
			// Their places are chosen for the target alone.
			case FLY_BY, DOORWAY, REVEAL, HAND -> false;
		};
	}

	/** Whether a camera that looks at the target has the mob in the picture for a while if both go on like this. */
	private boolean keepsMob(Entity target, DoubleFunction<Pos> camera) {
		Vec3 walk = new Vec3(hunter.getX() - hunter.xo, 0, hunter.getZ() - hunter.zo).scale(TICKS_PER_SECOND);
		for (int i = 0; i <= LOOKS; i++) {
			double then = KNOWN_MOB * i / LOOKS;
			Vec3 eyes = target.getEyePosition().add(ahead(target).scale(then));
			Vec3 mob = hunter.getEyePosition().add(walk.scale(then));
			Pos at = camera.apply(then);
			if (hunter.distanceTo(target) > HUNTER_FAR || !Ambush.framed(at, pos(eyes), pos(mob)) || !clear(vec(at), mob, target)) {
				return false;
			}
		}
		return true;
	}

	/** How far walls and the zone's edge let a camera go from the eyes. */
	private static double clearDistance(Entity target, Pos eyes, Pos at) {
		Vec3 from = vec(eyes);
		// As the camera itself, which keeps off the wall.
		Vec3 past = vec(at).add(vec(at).subtract(from).normalize().scale(Follow.WALL_GAP));
		var hit = target.level().clip(new SightLine(from, past, target));
		return Math.min(hit.getLocation().distanceTo(from), GhostView.get().reach(eyes, pos(past))) - Follow.WALL_GAP;
	}

	/** Whether the book that the target reads on a lectern hides it. A look goes through it, as one can reach through it. */
	private static boolean behindABook(Vec3 from, Entity target) {
		if (!(target.pick(REACH, 1, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		var state = target.level().getBlockState(hit.getBlockPos());
		if (!(state.getBlock() instanceof LecternBlock) || !state.getValue(LecternBlock.HAS_BOOK)) {
			return false;
		}
		AABB book = new AABB(hit.getBlockPos()).expandTowards(0, BOOK, 0);
		Vec3 eyes = target.getEyePosition();
		return book.clip(from, eyes).isPresent() || book.clip(from, eyes.add(0, -target.getBbHeight() * CHEST, 0)).isPresent();
	}

	/** Whether it is large enough to hide somebody. */
	private static boolean bulky(Entity entity) {
		return entity instanceof LivingEntity || entity instanceof EndCrystal;
	}

	/** Whether somebody else, or a book, is before the target or right before the camera. */
	private static boolean covered(Pos camera, Entity target) {
		Vec3 from = vec(camera);
		Vec3 eyes = target.getEyePosition();
		if (behindABook(from, target)) {
			return true;
		}
		for (Entity other : target.level().getEntities(target, new AABB(from, eyes).inflate(BY_THE_LENS), e -> bulky(e) && Targets.canFollow(e))) {
			AABB box = other.getBoundingBox();
			if (box.inflate(BY_THE_LENS).contains(from) || box.inflate(BESIDE).clip(from, eyes).isPresent()) {
				return true;
			}
		}
		return false;
	}

	/** Whether somebody stands so near before the target that its eyes see little else, as in a close fight. */
	private static boolean mobFillsView(Entity target) {
		Vec3 eyes = target.getEyePosition();
		for (Entity other : target.level().getEntities(target, target.getBoundingBox().inflate(FIGHTS), e -> e instanceof LivingEntity && Targets.canFollow(e))) {
			AABB box = other.getBoundingBox();
			if (target.getViewVector(1).dot(box.getCenter().subtract(eyes).normalize()) > BEFORE_THE_EYES
					&& Framing.filled(box.getXsize(), box.getYsize(), Math.sqrt(box.distanceToSqr(eyes)), EYES_FOV, ASPECT) > FILLED) {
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
			case FIRST_PERSON -> mobFillsView(target);
			case CHASE, SIDE, ORBIT, PURSUIT, HERO, HIGH, STAIRS, FACE, LOW, SILHOUETTE -> squeezed(camera, target) || covered(camera, target) || speed < WALKS_OFF && !whole(camera, target) || !clear(vec(camera), target.getEyePosition(), target) || !showsChest(camera, target)
					|| shot.kind() == Shot.Kind.PURSUIT && (!comes(hunter) || !showsHunter(camera, target));
			case FLY_BY, DOORWAY -> (shot.kind() == Shot.Kind.FLY_BY || rig.shown() > COMES_IN) && (!sees(camera, target, CAMERA_FAR) || Framing.lost(part(camera, rig.fov(), target)) || covered(camera, target));
			case HAND -> speed > WALKS_OFF || covered(camera, target);
			case TOP, CRANE, PASS_OVER -> Framing.squeezed(vec(camera).distanceTo(target.getEyePosition()), Framing.distance(shot.after(rig.shown()))) || covered(camera, target)
					|| shot.kind() == Shot.Kind.TOP && !roomAround(camera, target, TOP_ROOM_LEFT);
			case REVEAL -> rig.shown() <= REVEALED && speed > WALKS_OFF || rig.shown() > REVEALED && (!whole(camera, target) || !sees(camera, target, CAMERA_FAR) || Framing.lost(part(camera, rig.fov(), target)) || covered(camera, target));
			case MONSTER -> rig.targetLost() || hunter == null || hunter.distanceTo(target) > HUNTER_FAR
					|| Framing.squeezed(vec(camera).distanceTo(hunter.getEyePosition()), Framing.distance(shot.after(rig.shown()))) || covered(camera, hunter);
			case TOGETHER -> cramped(camera, target) || !clear(vec(camera), target.getEyePosition(), target);
			case SURPRISE -> cramped(camera, target) || !showsHunter(camera, target);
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
		return on() && rig.active() && bulky(entity) && entity != subject && rig.target().filter(t -> t == entity).isEmpty()
				&& entity.getBoundingBox().inflate(THROUGH).contains(vec(rig.pose().pos()));
	}

	private static boolean cramped(Pos camera, Entity target) {
		return new Vec3(camera.x(), camera.y(), camera.z()).distanceTo(target.getEyePosition()) < CRAMPED;
	}

	/** Whether a mob has the target in its own view. */
	private static boolean looksAt(Entity mob, Entity target) {
		return mob.getViewVector(1).dot(target.getEyePosition().subtract(mob.getEyePosition()).normalize()) > IN_VIEW && clear(mob.getEyePosition(), target.getEyePosition(), target);
	}

	/** Whether a chase has room straight behind the target, but no way there from this camera, as from under the roof that the target has climbed on. */
	private boolean roomBehind(Shot chase, Pos camera, Entity target) {
		Pos eyes = pos(target.getEyePosition());
		Pos at = Framing.place(chase, eyes, heading.yaw(1));
		return clearDistance(target, eyes, at) >= Framing.distance(chase) && elbowRoom(at, eyes, target, ELBOW_ROOM) && showsChest(at, target) && !clear(vec(camera), vec(at), target);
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
			case CHASE, SIDE, ORBIT, CAMERA, SURPRISE, PURSUIT, HERO, HIGH, TOP, CRANE, STAIRS, TOGETHER, FACE, FLY_BY, PASS_OVER, LOW, SILHOUETTE -> true;
			case DOORWAY -> rig.shown() > COMES_IN;
			case REVEAL -> rig.shown() > REVEALED;
			case FIRST_PERSON, HUNTER, MONSTER, HAND -> false;
		};
	}

	private static boolean inPicture(CameraRig rig, Entity target) {
		return inPicture(rig, target.getEyePosition(), target) || inPicture(rig, target.getEyePosition().subtract(0, BODY, 0), target);
	}

	private static boolean inPicture(CameraRig rig, Vec3 at, Entity target) {
		Vec3 camera = vec(rig.pose().pos());
		double up = Math.tan(Math.toRadians(rig.fov() / 2));
		// Seen from the camera, which looks along z.
		Vec3 seen = at.subtract(camera).yRot((float) Math.toRadians(rig.pose().yaw())).xRot((float) Math.toRadians(rig.pose().pitch()));
		return seen.z > 0 && Math.abs(seen.y) < seen.z * up && Math.abs(seen.x) < seen.z * up * ASPECT && clear(camera, at, target);
	}

	/** Whether the target fills the picture, or is not in it any more. */
	private boolean ruined(CameraRig rig, Entity target) {
		if (rig.shown() == 0) {
			// The camera is still where the last shot left it.
			unseen = passes = behind = 0;
			return false;
		}
		unseen = !meantToShow(rig) || inPicture(rig, target) ? 0 : unseen + 1;
		passes = vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < TOO_NEAR ? passes + 1 : 0;
		behind = plantsMatter() && behindThings(vec(rig.pose().pos()), target.getEyePosition(), target) ? behind + 1 : 0;
		return unseen >= (shot.follows() ? UNSEEN_CHASE : UNSEEN) || behind >= BEHIND_PLANTS || aboutHunter(shot) && inRock(hunter) || switch (shot.kind()) {
			// It finds its way round corners by itself, and is only left when it is really too near.
			case CHASE, STAIRS -> passes > PASSES || vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < TOUCHES;
			// The camera glides in, and would be too near before the next look.
			case SIDE, ORBIT, PURSUIT, HERO, SURPRISE, TOGETHER, FACE, LOW, SILHOUETTE -> vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < (shot.kind() == Shot.Kind.FACE ? FILLS : IN_THE_FACE + GLIDES_IN) || pressed(rig, target) || rig.pose().pitch() < -FROM_BELOW;
			// Something has come before a camera far up. To jump nearer is worse than a cut.
			case HIGH, TOP, CRANE, PASS_OVER -> pressed(rig, target) || Framing.squeezed(vec(rig.pose().pos()).distanceTo(target.getEyePosition()), Framing.distance(shot.after(rig.shown())));
			case REVEAL -> vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < IN_THE_FACE;
			case MONSTER -> !justCame(hunter) || vec(rig.pose().pos()).distanceTo(hunter.getEyePosition()) < IN_THE_FACE;
			case HUNTER -> !justCame(hunter);
			// It had no room to step aside.
			case FLY_BY -> vec(rig.pose().pos()).distanceTo(target.getEyePosition()) < TOO_NEAR;
			case CAMERA, FIRST_PERSON, HAND, DOORWAY -> false;
		};
	}

	/** Which way the target goes in a shot that moves along with it, or null. */
	private CameraRig.@Nullable Way way(Shot shot) {
		return switch (shot.kind()) {
			case CHASE, STAIRS, SIDE, HERO, FACE, LOW, PASS_OVER -> heading::yaw;
			case PURSUIT -> this::awayFromHunter;
			case ORBIT, CAMERA, FIRST_PERSON, HUNTER, SURPRISE, HIGH, TOP, CRANE, REVEAL, MONSTER, TOGETHER, HAND, FLY_BY, DOORWAY, SILHOUETTE -> null;
		};
	}

	/** Whether walls leave a chase no room at the angle it has by then, as in a corridor, or did a moment ago; and on stairs, and where only the trail is free of plants and signs. */
	private boolean narrow(Shot shot, double shown) {
		if (!shot.follows() || trailSight < NEAREST_CHASE) {
			return false;
		}
		if (shot.kind() == Shot.Kind.STAIRS) {
			return true;
		}
		Pos eyes = pos(subject.getEyePosition());
		Shot then = shot.after(shown);
		Pos at = Framing.place(then, eyes, heading.yaw(1));
		if (clearDistance(subject, eyes, at) < Framing.distance(then) || !elbowRoom(at, eyes, subject, ELBOW_ROOM) || !free(vec(at), vec(eyes), subject) && free(onTrail(then, eyes), vec(eyes), subject)) {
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
		if (next.continues(shot) && !near && !outside && !rig.lost() && rig.target().filter(t -> t == subject).isPresent()) {
			shot = next;
			rig.goOn(next, way(next));
			return;
		}
		shot = next;
		narrowUntil = 0;
		onTrail = narrow(next, 0) ? 1 : 0;
		double sight = notFromBelow();
		rig.trail(trail, onTrail, sight, lift(sight));
		rig.level(next.kind() == Shot.Kind.MONSTER || next.kind() == Shot.Kind.HUNTER ? Double.NaN : eyeLevel);
		var camera = next.kind() == Shot.Kind.CAMERA ? cameras.get(next.camera()) : null;
		Pos before = rig.pose().pos();
		boolean cut = shot != null || rig.active();
		if (next.kind() == Shot.Kind.TOGETHER && point != null) {
			warned.put(point, now());
		}
		if (next.kind() == Shot.Kind.MONSTER) {
			known.put(hunter.getUUID(), now());
		}
		rig.direct(next, next.kind() == Shot.Kind.HUNTER || next.kind() == Shot.Kind.MONSTER ? hunter : subject, camera, way(next), switch (next.kind()) {
			case REVEAL, HAND, FLY_BY, DOORWAY -> track;
			default -> null;
		});
		if (cut) {
			Finish.get().cut(before, pos(subject.position()));
			PlayerInfo.get().cut();
		}
	}
}
