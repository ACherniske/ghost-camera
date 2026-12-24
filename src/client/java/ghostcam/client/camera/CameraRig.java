package ghostcam.client.camera;

import ghostcam.client.view.GhostView;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.Flight;
import ghostcam.core.geom.Pos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/** The player's own camera: while it is on, the picture is taken from {@link #pose()} and not from the body. */
public final class CameraRig {
	private static final CameraRig INSTANCE = new CameraRig();

	/** Degrees per unit of mouse movement, as Minecraft turns a player. */
	private static final double TURN = 0.15;

	private final Flight flight = new Flight();
	/** Null while the camera is off. */
	private @Nullable CameraEntity entity;
	private CameraPose pose = new CameraPose(new Pos(0, 0, 0), 0, 0);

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
