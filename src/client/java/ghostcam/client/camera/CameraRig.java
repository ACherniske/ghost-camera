package ghostcam.client.camera;

import ghostcam.client.view.GhostView;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.Flight;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.ZoneInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/** The player's own camera: while it is on, the picture is taken from {@link #pose()} and not from the body. */
public final class CameraRig {
	private static final CameraRig INSTANCE = new CameraRig();

	/** Degrees per unit of mouse movement, as Minecraft turns a player. */
	private static final double TURN = 0.15;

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
	 * Shows a zone the user chose, turning the camera on if needed. It starts in the middle of the first box,
	 * and moves above the ground once the client knows where that is.
	 */
	public void enterZone(ZoneInfo zone) {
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
		arrive();
	}

	/** Minecraft hands the camera to {@code next}. If that is not this rig's entity, the camera is off. */
	public void cameraGivenTo(@Nullable Entity next) {
		if (entity != null && next != entity) {
			entity = null;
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

	/** A cut: the camera is there at once and keeps no motion. */
	public void setPose(CameraPose pose) {
		this.pose = pose;
		flight.stop();
	}

	/** Normal flying speed in blocks a second. */
	public double speed() {
		return flight.speed();
	}

	public void changeSpeed(int notches) {
		flight.changeSpeed(notches);
	}

	/** Turns by a mouse movement, measured as Minecraft measures it for the player. */
	public void turn(double x, double y) {
		pose = new CameraPose(pose.pos(), (float) (pose.yaw() + x * TURN), (float) (pose.pitch() + y * TURN));
	}

	/** Once per rendered frame, before the picture is placed. */
	public void frame(double seconds) {
		if (entity != null) {
			Pos to = flight.step(pose, CameraInput.read(Minecraft.getInstance().options), seconds);
			pose = new CameraPose(GhostView.get().limit(pose.pos(), to), pose.yaw(), pose.pitch());
			entity.moveTo(pose);
		}
	}
}
