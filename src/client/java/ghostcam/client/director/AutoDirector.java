package ghostcam.client.director;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.target.Targets;
import ghostcam.client.view.GhostView;
import ghostcam.core.director.Danger;
import ghostcam.core.director.Shot;
import ghostcam.core.director.ShotPicker;
import ghostcam.core.director.Situation;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Camera;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.random.RandomGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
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
	/** How far a hunter may fall back in its own shot. */
	private static final double HUNTER_FAR = 24;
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
	/** Who the film is about, or null while the director is off. Not always who the camera follows: a hunter's view is about its prey. */
	private @Nullable Entity subject;
	private @Nullable Shot shot;
	private @Nullable Entity hunter;
	private long ticks;
	private double lastSeen;
	private double speed;

	private AutoDirector() {
	}

	public static AutoDirector get() {
		return INSTANCE;
	}

	public void setRandomForTest(RandomGenerator random) {
		picker = new ShotPicker(random);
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
		tick();
	}

	private void film(Entity entity) {
		subject = entity;
		shot = null;
		hunter = null;
		speed = 0;
		lastSeen = now();
		picker.reset();
		danger.reset();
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
				case NEW_TARGET -> film(rig.target().orElseThrow());
				case USER -> {
					off();
					return;
				}
			}
		}
		Entity known = level.getEntity(subject.getUUID());
		subject = known == null ? subject : known;
		if (!Targets.canFollow(subject)) {
			waitForSubject();
			return;
		}
		lastSeen = now();
		Situation situation = look(rig);
		Shot next = picker.step(situation, now());
		if (next != shot) {
			show(rig, next);
		}
	}

	/** The camera holds the last shot of it. After a while the next player's film begins. */
	private void waitForSubject() {
		if (now() - lastSeen < PATIENCE) {
			return;
		}
		lastSeen = now();
		Targets.players().stream().findFirst().ifPresent(this::film);
	}

	private Situation look(CameraRig rig) {
		Entity target = subject;
		double step = Math.hypot(target.getX() - target.xo, target.getZ() - target.zo) * TICKS_PER_SECOND;
		speed = speed * SPEED_KEPT + step * (1 - SPEED_KEPT);
		Entity after = hunterOf(target);
		if (shot == null || shot.kind() != Shot.Kind.HUNTER) {
			hunter = after;
		}
		boolean hurt = target instanceof LivingEntity living && living.hurtTime > 0;
		boolean inDanger = danger.step(after != null || hurt, now());
		findCameras(target);
		return new Situation(speed, inDanger, after != null, List.copyOf(cameras.keySet()), shot != null && spoiled(rig, target));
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
			double before = new Vec3(mob.xo, mob.yo, mob.zo).distanceTo(new Vec3(target.xo, target.yo, target.zo));
			double facing = mob.getViewVector(1).dot(target.getEyePosition().subtract(mob.getEyePosition()).normalize());
			if (distance < least && Danger.hunts(distance, facing, mob.isAggressive(), (before - distance) * TICKS_PER_SECOND)) {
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
		Pos at = new Pos(eyes.x, eyes.y, eyes.z);
		GhostView.get().state().zones().stream().filter(z -> z.dimension().equals(dimension) && z.contains(at)).findFirst()
				.ifPresent(zone -> zone.camerasFor(at).forEach(c -> offer(SHARED + zone.cameras().indexOf(c), c, target)));
		CameraFile.get().cameras().all().stream().filter(c -> c.dimension().equals(dimension)).forEach(c -> offer(c.number(), c.camera(), target));
	}

	private void offer(int number, Camera camera, Entity target) {
		if (sees(camera.pos(), target, CAMERA_NEAR)) {
			cameras.put(number, camera);
		}
	}

	private static boolean sees(Pos camera, Entity target, double range) {
		Vec3 eyes = target.getEyePosition();
		Vec3 from = new Vec3(camera.x(), camera.y(), camera.z());
		return from.distanceTo(eyes) <= range && GhostView.get().shows(camera, new Pos(eyes.x, eyes.y, eyes.z))
				&& target.level().clip(new ClipContext(from, eyes, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target)).getType() == HitResult.Type.MISS;
	}

	private boolean spoiled(CameraRig rig, Entity target) {
		Pos camera = rig.pose().pos();
		return switch (shot.kind()) {
			case CAMERA -> !sees(camera, target, CAMERA_FAR);
			case HUNTER -> rig.targetLost() || hunter == null || hunter.distanceTo(target) > HUNTER_FAR;
			case FIRST_PERSON -> false;
			case CHASE, SIDE, ORBIT -> new Vec3(camera.x(), camera.y(), camera.z()).distanceTo(target.getEyePosition()) < CRAMPED;
		};
	}

	private void show(CameraRig rig, Shot next) {
		shot = next;
		var camera = next.kind() == Shot.Kind.CAMERA ? cameras.get(next.camera()) : null;
		rig.direct(next, next.kind() == Shot.Kind.HUNTER ? hunter : subject, camera);
	}
}
