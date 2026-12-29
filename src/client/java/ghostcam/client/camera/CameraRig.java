package ghostcam.client.camera;

import ghostcam.client.director.AutoDirector;
import ghostcam.client.target.TargetHands;
import ghostcam.client.target.Targets;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.ExactView;
import ghostcam.core.camera.Flight;
import ghostcam.core.camera.Follow;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.camera.Glide;
import ghostcam.core.camera.Level;
import ghostcam.core.camera.SavedCameras;
import ghostcam.core.camera.Trail;
import ghostcam.core.director.Framing;
import ghostcam.core.director.Operator;
import ghostcam.core.director.Reveal;
import ghostcam.core.director.Shot;
import ghostcam.core.director.StepsAside;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.net.TargetViewPayload;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
//? if >=26.3
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The player's own camera: while it is on, the picture is taken from {@link #pose()} and not from the body. */
public final class CameraRig {
	private static final CameraRig INSTANCE = new CameraRig();

	/** Degrees per unit of mouse movement, as Minecraft turns a player. */
	private static final double TURN = 0.15;
	private static final double TICKS_PER_SECOND = 20;
	/** Seconds in which the eyes of a sneaking target cover about 63% of the way: Minecraft halves the rest every tick. */
	private static final double SNEAK_EASE = 0.07;
	private static final FollowMode[] MODES = FollowMode.values();

	/** How far the corners of a turned head, with its hat, reach out of the body's box. */
	private static final double HEAD_MARGIN = 0.1;

	/** How high above the ground a zone is entered. */
	private static final int ABOVE_GROUND = 3;

	/** A zone just entered, at a height chosen without knowing the ground. */
	private record Arrival(Box3i box, Pos at) {
	}

	private final Flight flight = new Flight();
	/** Null while the camera is off. */
	private @Nullable CameraEntity entity;
	private CameraPose pose = new CameraPose(new Pos(0, 0, 0), 0, 0);

	private @Nullable Arrival arrival;

	private final Follow follow = new Follow();
	private FollowMode mode = FollowMode.CHASE;
	/** Null in freecam. */
	private @Nullable Entity target;
	private boolean targetLost;
	/** Whether the movement keys are still held from before the current follow shot, and so do not end it. */
	private boolean stillFlying;
	/** The target's eye height, eased in first person. Negative before the first frame of a target. */
	private double eyeHeight;
	private final ExactView exact = new ExactView();
	/** First person as Minecraft's own packets give it; the exact view takes over from it. */
	private CameraPose coarse = pose;
	private final TargetHands hands = new TargetHands();

	private ClientSettings settings = ClientSettings.DEFAULTS;
	/** Null unless on the way to a saved camera. */
	private @Nullable Glide glide;
	private double glideSeconds;
	/** The field of view of the saved camera shown last, or of a glide stopped on the way, kept while flying on from it. Null for the player's setting. */
	private @Nullable Double shotFov;

	/** Who decides what the camera shows. */
	public enum Control {
		USER, DIRECTOR,
		/** The user chose someone else for the director to film. */
		NEW_TARGET
	}

	private Control control = Control.USER;
	/** The director's shot, while it is in control. */
	private @Nullable Shot directed;
	/** What the director's operator does with the shot. */
	private Operator.Look look = Operator.Look.NONE;
	/** Which way the target of a directed shot goes; null for where it looks. */
	private @Nullable Way way;
	/** The camera's own way through the world in a directed shot, or null. */
	private Reveal.@Nullable Track track;
	/** Where the camera beside the way stands now, or null in every other shot. */
	private @Nullable Pos standing;
	private final StepsAside stepsAside = new StepsAside();
	/** Seconds since the director's last cut. */
	private double shown;
	private double ducked = Double.POSITIVE_INFINITY;
	private final Level level = new Level();
	private boolean levelled;

	/** The last move of a film about somebody who died, or null. */
	private record Farewell(CameraPose from, Pos body, Pos to) {
		private static final double SECONDS = 4.5;
		/** The part of it in which the camera turns to the body. */
		private static final double TURNS = 0.35;

		CameraPose at(double seconds) {
			double part = smooth(seconds / SECONDS);
			Pos pos = new Pos(from.pos().x() + (to.x() - from.pos().x()) * part, from.pos().y() + (to.y() - from.pos().y()) * part, from.pos().z() + (to.z() - from.pos().z()) * part);
			double x = body.x() - pos.x();
			double y = body.y() - pos.y();
			double z = body.z() - pos.z();
			double turned = smooth(seconds / SECONDS / TURNS);
			double yaw = from.yaw() + Math.IEEEremainder(Math.toDegrees(Math.atan2(-x, z)) - from.yaw(), 360) * turned;
			double pitch = from.pitch() + (-Math.toDegrees(Math.atan2(y, Math.hypot(x, z))) - from.pitch()) * turned;
			return new CameraPose(pos, (float) yaw, (float) pitch);
		}

		private static double smooth(double part) {
			double p = Math.clamp(part, 0, 1);
			return p * p * (3 - 2 * p);
		}
	}

	private @Nullable Farewell farewell;
	private double farewellSeconds;

	private CameraRig() {
	}

	public static CameraRig get() {
		return INSTANCE;
	}

	public boolean active() {
		return entity != null;
	}

	/** Starts at the body's eyes. Does nothing if the camera is already on, outside a world, with a dead body, or while spectating another entity. */
	public void turnOn() {
		Minecraft minecraft = Minecraft.getInstance();
		var body = minecraft.player;
		if (active() || body == null || body.isDeadOrDying() || minecraft.getCameraEntity() != body) {
			return;
		}
		var eyes = body.getEyePosition();
		setPose(new CameraPose(new Pos(eyes.x, eyes.y, eyes.z), body.getYRot(), body.getXRot()));
		entity = new CameraEntity(body.level());
		entity.moveTo(pose);
		minecraft.setCameraEntity(entity);
		BodyInput.stop(minecraft, body);
	}

	/**
	 * Shows a zone the user chose, turning the camera on if needed. It starts at the first saved camera there.
	 * Without one it starts in the middle of the first box, and moves above the ground once the client knows where that is.
	 */
	public void enterZone(ZoneInfo zone) {
		var first = CameraFile.get().cameras().firstIn(zone);
		if (first.isPresent()) {
			goTo(first.get());
			return;
		}
		turnOn();
		Box3i box = zone.boxes().getFirst();
		Pos middle = new Pos(middle(box.minX(), box.maxX()), middle(box.minY(), box.maxY()), middle(box.minZ(), box.maxZ()));
		setPose(new CameraPose(middle, pose.yaw(), 0));
		arrival = new Arrival(box, middle);
		GhostView.get().state().askAgain();
	}

	private static double middle(int min, int max) {
		return (min + max + 1) / 2.0;
	}

	private void arrive() {
		if (arrival == null) {
			return;
		}
		if (!active() || !pose.pos().equals(arrival.at())) {
			arrival = null;
			return;
		}
		var level = Minecraft.getInstance().level;
		BlockPos at = blockPos();
		// The level itself claims to have every chunk.
		if (!level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(at.getX()), SectionPos.blockToSectionCoord(at.getZ()))) {
			return;
		}
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
		Pos above = new Pos(pose.pos().x(), ground + ABOVE_GROUND, pose.pos().z());
		// The highest block under a ceiling is the ceiling.
		if (ground > level.getMinY() && !level.dimensionType().hasCeiling() && arrival.box().contains(above)) {
			setPose(new CameraPose(above, pose.yaw(), pose.pitch()));
		}
		arrival = null;
	}

	public void turnOff() {
		if (active()) {
			Minecraft minecraft = Minecraft.getInstance();
			minecraft.setCameraEntity(minecraft.player);
		}
	}

	/** Once per game tick. Respawning gives the camera away by itself, but the death screen comes first. */
	public void tick() {
		LocalPlayer body = Minecraft.getInstance().player;
		if (body != null && body.isDeadOrDying()) {
			turnOff();
		}
		if (target instanceof AbstractClientPlayer player) {
			hands.tick(player);
		}
		arrive();
	}

	/** Minecraft hands the camera to {@code next}. If that is not this rig's entity, the camera is off. */
	public void cameraGivenTo(@Nullable Entity next) {
		if (entity != null && next != entity) {
			entity = null;
			endDirection();
			unfollow();
			BodyInput.releaseKeys(Minecraft.getInstance().options);
		}
	}

	public CameraPose pose() {
		return pose;
	}

	/** The block the camera is in. */
	public BlockPos blockPos() {
		return BlockPos.containing(pose.pos().x(), pose.pos().y(), pose.pos().z());
	}

	/** A cut to a freecam shot: the camera is there at once and keeps no motion. */
	public void setPose(CameraPose pose) {
		endDirection();
		unfollow();
		glide = null;
		shotFov = null;
		this.pose = pose;
		flight.stop();
	}

	/**
	 * Shows a saved camera, turning this one on if needed. It is a cut, or with gliding on a glide if nothing
	 * between the two shots is hidden. A camera that looks at a target keeps the current one if that is in sight there.
	 */
	public void goTo(SavedCameras.Saved saved) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!saved.dimension().equals(CameraFile.dimension(minecraft))) {
			CameraFile.tell(Component.translatable("ghostcam.cameras.other_dimension", saved.number()));
			return;
		}
		boolean wasActive = active();
		turnOn();
		if (!active()) {
			return;
		}
		Camera camera = saved.camera();
		var to = new CameraPose(camera.pos(), camera.yaw(), camera.pitch());
		CameraPose from = pose;
		double fromFov = fov();
		Entity before = target;
		boolean glides = settings.on(Toggle.GLIDE) && wasActive && GhostView.get().sameSurroundings(from.pos(), to.pos());
		setPose(glides ? from : to);
		arrival = null;
		shotFov = camera.fov();
		if (glides) {
			glide = new Glide(from, fromFov, to, fov(), settings.glideSeconds());
			glideSeconds = 0;
			stillFlying = true;
		}
		if (camera.kind() == CameraKind.LOOK_AT_TARGET && before != null && GhostView.get().shows(to.pos(), eyes(before))) {
			film(before);
			mode = FollowMode.LOOK_AT;
		}
		GhostView.get().state().askAgain();
	}

	/** Takes over changed settings at once. */
	public void apply(ClientSettings settings) {
		this.settings = settings;
		flight.setStartSpeed(settings.startSpeed());
		flight.setSmoothing(settings.smoothing());
		follow.setStartDistance(settings.followDistance());
		follow.setSmoothing(settings.smoothing());
	}

	/** What the picture shows: the shot, as the director's operator frames it. */
	public CameraPose picture() {
		return look.yaw() == 0 && look.pitch() == 0 ? pose : new CameraPose(pose.pos(), (float) (pose.yaw() + look.yaw()), (float) (pose.pitch() + look.pitch()));
	}

	/** The field of view of the picture, as {@link #fov()} is of the shot. */
	public double pictureFov() {
		return fov() * look.fovScale();
	}

	/** The field of view of the shot in degrees: the saved camera's own, or the player's setting. */
	public double fov() {
		if (glide != null) {
			return glide.fov(glideSeconds);
		}
		return shotFov != null ? shotFov : Minecraft.getInstance().options.fov().get();
	}

	/** Whether {@link #fov()} is not simply the player's setting. */
	public boolean hasOwnFov() {
		return active() && (glide != null || shotFov != null || look.fovScale() != 1);
	}

	/** Films this entity from the next frame on, turning the camera on if needed. */
	public void follow(Entity entity) {
		boolean forDirector = control != Control.USER;
		turnOn();
		if (!active()) {
			return;
		}
		setPose(pose);
		arrival = null;
		film(entity);
		control = forDirector ? Control.NEW_TARGET : Control.USER;
	}

	/**
	 * Cuts to a shot of the director, turning the camera on if needed.
	 *
	 * @param entity whom to follow: in a hunter's shot the hunter
	 * @param camera the saved camera of the shot, if it has one
	 * @param way which way it goes, for a shot that moves along with it; null for where it looks
	 */
	public void direct(Shot shot, Entity entity, @Nullable Camera camera, @Nullable Way way) {
		direct(shot, entity, camera, way, null);
	}

	/** As the other, for a camera that goes its own way while it looks at the entity. */
	public void direct(Shot shot, Entity entity, @Nullable Camera camera, @Nullable Way way, Reveal.@Nullable Track track) {
		turnOn();
		if (!active()) {
			return;
		}
		double yaw = (way == null ? entity.getViewYRot(1) : way.yaw(1)) + shot.yawOffset();
		setPose(camera != null ? new CameraPose(camera.pos(), camera.yaw(), camera.pitch())
				: new CameraPose(track != null ? track.from() : pose.pos(), (float) yaw, (float) Framing.pitch(shot)));
		arrival = null;
		shotFov = camera == null ? null : camera.fov();
		film(entity);
		this.way = way;
		mode = switch (shot.kind()) {
			case CHASE, SIDE, PURSUIT, HERO, STAIRS, FACE, LOW, PASS_OVER -> FollowMode.CHASE;
			case ORBIT, SURPRISE, HIGH, TOP, CRANE, MONSTER, TOGETHER, SILHOUETTE -> FollowMode.ORBIT;
			case CAMERA, REVEAL, HAND, FLY_BY, DOORWAY -> FollowMode.LOOK_AT;
			case FIRST_PERSON, HUNTER -> FollowMode.FIRST_PERSON;
		};
		follow.setStyle(style(shot));
		level.cut();
		this.track = track;
		standing = track != null && shot.kind() == Shot.Kind.FLY_BY ? track.from() : null;
		stepsAside.reset();
		shown = 0;
		farewell = null;
		directed = shot;
		control = Control.DIRECTOR;
	}

	/** Goes on into this shot of the same target without a cut. */
	public void goOn(Shot shot, @Nullable Way way) {
		directed = shot;
		this.way = way;
		shown = 0;
	}

	/** The way the target came, for a chase to keep to. See {@link Follow#setTrail}. */
	public void trail(Trail trail, double part, double sight, double lift) {
		follow.setTrail(trail, part, sight, lift);
	}

	/** How high the eyes of the target are without its jumps, for every camera that is not in them; NaN for just where they are. */
	public void level(double height) {
		levelled = !Double.isNaN(height);
		if (levelled) {
			level.tick(height, true);
		}
	}

	/** Turns the camera to a place at once, as right after a cut. */
	public void lookAt(Pos at) {
		double x = at.x() - pose.pos().x();
		double z = at.z() - pose.pos().z();
		pose = new CameraPose(pose.pos(), (float) Math.toDegrees(Math.atan2(-x, z)), (float) -Math.toDegrees(Math.atan2(at.y() - pose.pos().y(), Math.hypot(x, z))));
	}

	/** Draws the camera back from somebody who died, from where it is to {@code to}. */
	public void farewell(Pos body, Pos to) {
		farewell = new Farewell(pose, body, to);
		farewellSeconds = 0;
		if (mode == FollowMode.FIRST_PERSON) {
			// Its body is drawn again.
			mode = FollowMode.ORBIT;
		}
	}

	private static Follow.@Nullable Style style(Shot shot) {
		return switch (shot.kind()) {
			case CHASE, SIDE, PURSUIT, HERO, SURPRISE, STAIRS, TOGETHER, FACE, LOW, PASS_OVER -> new Follow.Style(shot.yawOffset(), shot.distance(), shot.height());
			case ORBIT, HIGH, TOP, CRANE, MONSTER, SILHOUETTE -> new Follow.Style(shot.yawOffset(), Framing.distance(shot), shot.height());
			case CAMERA, FIRST_PERSON, HUNTER, REVEAL, HAND, FLY_BY, DOORWAY -> null;
		};
	}

	/** Moves the camera of a shot that does not keep its place. */
	private void move(Shot shot, double seconds) {
		shown += seconds;
		follow.orbit(shot.turn() * seconds, 0);
		if (shot.end() != null || shot.turn() != 0 && style(shot) != null || shot.kind() == Shot.Kind.CHASE) {
			Shot now = shot.after(shown);
			Follow.Style style = style(now);
			follow.setStyle(style == null || shot.kind() != Shot.Kind.CHASE ? style : new Follow.Style(style.yaw(), style.distance(), Math.min(style.height(), ducked)));
			follow.tilt(Framing.pitch(now));
		}
		if (track != null) {
			pose = new CameraPose(standing != null ? standing : track.at(shown / shot.seconds()), pose.yaw(), pose.pitch());
		}
	}

	/** Has the camera of a directed chase go no higher above the eyes than this from now on. It gets there gently. */
	public void duck(double height) {
		ducked = height;
	}

	/** Seconds since the director's last cut. */
	public double shown() {
		return shown;
	}

	/** Whether the camera cannot follow where the target went: a cut now is better than the hop that comes. */
	public boolean lost() {
		return follow.lost();
	}

	/** Who decided on the shot shown now. */
	public Control control() {
		return control;
	}

	/** Leaves the shot to the user. */
	public void endDirection() {
		control = Control.USER;
		directed = null;
		way = null;
		track = null;
		standing = null;
		farewell = null;
		look = Operator.Look.NONE;
		levelled = false;
		follow.setStyle(null);
		follow.setTrail(null, 0, 0, 0);
	}

	/** A direction that changes from tick to tick. */
	public interface Way {
		/** Minecraft's angle, between the last tick (0) and this one (1). */
		float yaw(float partialTick);
	}

	private void film(Entity entity) {
		follow.reset();
		exact.reset();
		target = entity;
		targetLost = false;
		eyeHeight = -1;
		stillFlying = true;
	}

	/** Back to freecam, from the current shot. */
	public void unfollow() {
		target = null;
		targetLost = false;
		hands.forget();
	}

	/**
	 * Whether a zone the camera gets into may be entered. A camera that only trails a target, or waits for a lost one,
	 * leaves zones without it alone: their view would hide the target.
	 */
	public boolean mayEnter(ZoneInfo zone) {
		return target == null || mode != FollowMode.CHASE && mode != FollowMode.ORBIT || zone.contains(eyes(target));
	}

	private static Pos eyes(Entity entity) {
		var eyes = entity.getEyePosition();
		return new Pos(eyes.x, eyes.y, eyes.z);
	}

	/** What is followed. While it is lost, this is how it was last known. */
	public Optional<Entity> target() {
		return Optional.ofNullable(target);
	}

	/** Whether the user hears what the followed player hears. */
	public boolean hearsTarget() {
		return active() && settings.on(Toggle.HEAR_TARGET) && target instanceof Player && !targetLost;
	}

	/** Whose effects change the picture, if not the body's: the player it is seen through. */
	public Optional<LivingEntity> sight() {
		return active() && mode == FollowMode.FIRST_PERSON && target instanceof Player player && !targetLost ? Optional.of(player) : Optional.empty();
	}

	/** Where the user hears from, if that is not the camera. */
	public Optional<Vec3> ears() {
		return hearsTarget() ? Optional.of(target.getEyePosition()) : Optional.empty();
	}

	/** Whether the target is dead, gone or outside the zone, so that the shot is held. */
	public boolean targetLost() {
		return targetLost;
	}

	/** Whether the camera sits in this entity's head, so that drawing it would fill the picture. */
	public boolean inHeadOf(Entity entity) {
		// One that left the zone alive has left the camera behind.
		return entity == target && mode == FollowMode.FIRST_PERSON && !(targetLost && entity.isAlive());
	}

	/** Whether the camera looks out through flames. */
	public boolean inBurningHead() {
		return target != null && inHeadOf(target) && target.isAlive() && target.isOnFire();
	}

	/** Whether the camera is inside the player's own body, as when it was just turned on. Drawing it would fill the picture. */
	public boolean inOwnBody() {
		LocalPlayer body = Minecraft.getInstance().player;
		return active() && body != null && body.getBoundingBox().inflate(HEAD_MARGIN).contains(pose.pos().x(), pose.pos().y(), pose.pos().z());
	}

	//? if >=26.3 {
	/** In first person, adds the hands of a living player to what is drawn. */
	public void extractHands(DeltaTracker time, PlayerRenderState out) {
		if (target instanceof AbstractClientPlayer player && inHeadOf(player) && player.isAlive()) {
			hands.extract(player, partialTick(player, time), out);
		}
	}
	//?} else {
	/*/^* The living player in whose head the camera sits, whose hands are drawn. ^/
	public @Nullable AbstractClientPlayer handsOf() {
		return target instanceof AbstractClientPlayer player && inHeadOf(player) && player.isAlive() ? player : null;
	}

	public TargetHands hands() {
		return hands;
	}
	*///?}

	/** How a target is followed. It stays the same from one target to the next. */
	public FollowMode mode() {
		return mode;
	}

	/** Goes to the next follow mode. Does nothing without a target, as nothing would show it. */
	public void nextMode() {
		if (target != null) {
			endDirection();
			mode = MODES[(mode.ordinal() + 1) % MODES.length];
			stillFlying = true;
			stopGlide();
			// Else the motion comes back in the next freecam.
			flight.stop();
		}
	}

	/** Normal flying speed in blocks a second. */
	public double speed() {
		return flight.speed();
	}

	/** Scroll-wheel notches, positive away from the user: closer to the target in a chase or orbit, else faster. */
	public void wheel(int notches) {
		if (directed != null) {
			return;
		}
		if (target != null && (mode == FollowMode.CHASE || mode == FollowMode.ORBIT)) {
			follow.zoom(notches);
		} else {
			flight.changeSpeed(notches);
		}
	}

	/** The user takes over on the way to a saved camera, with the picture as it is. */
	private void stopGlide() {
		if (glide != null) {
			shotFov = glide.fov(glideSeconds);
			glide = null;
		}
	}

	/** Turns by a mouse movement, measured as Minecraft measures it for the player. A target decides where the camera looks, but not from where it is orbited. Does nothing during a glide. */
	public void turn(double x, double y) {
		if (glide != null || directed != null) {
			// A hand on the mouse must not spoil the shot.
			return;
		}
		if (target == null || targetLost && mode == FollowMode.LOOK_AT) {
			pose = new CameraPose(pose.pos(), (float) (pose.yaw() + x * TURN), (float) (pose.pitch() + y * TURN));
		} else if (!targetLost && mode == FollowMode.ORBIT) {
			follow.orbit(x * TURN, y * TURN);
		}
	}

	/** Once per rendered frame, before the picture is placed. */
	public void frame(DeltaTracker time) {
		// Minecraft still draws after it has left the world.
		if (entity == null || Minecraft.getInstance().level == null) {
			return;
		}
		double seconds = time.getRealtimeDeltaTicks() / TICKS_PER_SECOND;
		Minecraft minecraft = Minecraft.getInstance();
		var input = CameraInput.read(minecraft.options);
		boolean moving = input.forward() != 0 || input.left() != 0 || input.up() != 0;
		// A screen lets go of all keys, and those still held come back when it closes.
		stillFlying &= moving || minecraft.gui.screen() != null;
		if (moving && !stillFlying) {
			endDirection();
			stopGlide();
			if (mode != FollowMode.LOOK_AT) {
				unfollow();
			}
		}
		if (glide != null) {
			glideSeconds += seconds;
			CameraPose next = glide.pose(glideSeconds);
			// A target decides where the camera looks.
			pose = target == null ? next : new CameraPose(next.pos(), pose.yaw(), pose.pitch());
			if (glideSeconds >= glide.seconds()) {
				glide = null;
			}
		} else if (target == null || mode == FollowMode.LOOK_AT) {
			Pos to = flight.step(pose, input, seconds);
			pose = new CameraPose(GhostView.get().limit(pose.pos(), to), pose.yaw(), pose.pitch());
		}
		if (directed != null && !minecraft.isPaused()) {
			move(directed, seconds);
		}
		if (target != null) {
			followTarget(target, seconds, time);
			if (targetLost && farewell != null && !minecraft.isPaused()) {
				farewellSeconds += seconds;
				pose = farewell.at(farewellSeconds);
			}
		}
		if (directed != null && !minecraft.isPaused()) {
			look = AutoDirector.get().operate(this, seconds, time.getGameTimeDeltaPartialTick(false), settings.cameraMotion());
		}
		entity.moveTo(pose);
	}

	/** What the server sees of the target. */
	public void targetView(TargetViewPayload view) {
		if (target != null && target.getId() == view.entityId()) {
			exact.add(new ExactView.Sample(view.tick(), new Pos(view.x(), view.y(), view.z()), view.eyeHeight(), view.yaw(), view.pitch()));
		}
	}

	private void followTarget(Entity known, double seconds, DeltaTracker time) {
		var level = Minecraft.getInstance().level;
		// After a respawn, or once its chunk is sent again, it is a new entity.
		Entity now = Objects.requireNonNullElse(level.getEntity(known.getUUID()), known);
		if (now != known) {
			exact.reset();
		}
		target = now;
		targetLost = !Targets.canFollow(now);
		if (targetLost) {
			exact.reset();
			return;
		}
		float partialTick = partialTick(now, time);
		double height = now.getEyeHeight();
		eyeHeight = mode == FollowMode.FIRST_PERSON && eyeHeight >= 0 ? height + (eyeHeight - height) * Math.exp(-seconds / SNEAK_EASE) : height;
		var eyes = now.getEyePosition(partialTick).add(0, eyeHeight - height, 0);
		if (standing != null) {
			standing = stepsAside.frame(standing, new Pos(eyes.x, eyes.y, eyes.z), Minecraft.getInstance().isPaused() ? 0 : seconds, (from, to) -> clearDistance(now, from, to));
			pose = new CameraPose(standing, pose.yaw(), pose.pitch());
		}
		boolean firstPerson = mode == FollowMode.FIRST_PERSON;
		double eyeY = levelled && !firstPerson ? this.level.frame(seconds, partialTick) : eyes.y;
		CameraPose next = follow.frame(mode, firstPerson ? coarse : pose, new Follow.Target(new Pos(eyes.x, eyeY, eyes.z), way == null ? now.getViewYRot(partialTick) : way.yaw(partialTick), now.getViewXRot(partialTick), new Pos(eyes.x, eyes.y, eyes.z)),
				seconds, (from, to) -> clearDistance(now, from, to));
		// The server waits too while the game is paused.
		double played = Minecraft.getInstance().isPaused() ? 0 : seconds;
		double ticks = played * level.tickRateManager().tickrate();
		if (firstPerson) {
			coarse = next;
			next = exact.frame(next, ticks, played);
		} else {
			exact.skip(ticks);
		}
		pose = next;
	}

	/** The same moment between two ticks as Minecraft draws it at. */
	/** How far an entity is between two ticks. */
	public static float partialTick(Entity entity, DeltaTracker time) {
		return time.getGameTimeDeltaPartialTick(!entity.level().tickRateManager().isEntityFrozen(entity));
	}

	private static double clearDistance(Entity target, Pos from, Pos to) {
		Vec3 start = new Vec3(from.x(), from.y(), from.z());
		var hit = target.level().clip(new SightLine(start, new Vec3(to.x(), to.y(), to.z()), target));
		return Math.min(hit.getLocation().distanceTo(start), GhostView.get().reach(from, to));
	}
}
