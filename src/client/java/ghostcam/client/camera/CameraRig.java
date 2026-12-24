package ghostcam.client.camera;

import ghostcam.core.camera.CameraPose;
import ghostcam.core.geom.Pos;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/** The player's own camera: while it is on, the picture is taken from {@link #pose()} and not from the body. */
public final class CameraRig {
	private static final CameraRig INSTANCE = new CameraRig();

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

	/** Starts at the body's eyes. Does nothing if the camera is already on, or outside a world. */
	public void turnOn() {
		Minecraft minecraft = Minecraft.getInstance();
		var body = minecraft.player;
		if (active() || body == null) {
			return;
		}
		var eyes = body.getEyePosition();
		pose = new CameraPose(new Pos(eyes.x, eyes.y, eyes.z), body.getYRot(), body.getXRot());
		entity = new CameraEntity(body.level());
		entity.moveTo(pose);
		minecraft.setCameraEntity(entity);
	}

	public void turnOff() {
		if (active()) {
			Minecraft minecraft = Minecraft.getInstance();
			minecraft.setCameraEntity(minecraft.player);
		}
	}

	/** Minecraft hands the camera to {@code next}. If that is not this rig's entity, the camera is off. */
	public void cameraGivenTo(@Nullable Entity next) {
		if (next != entity) {
			entity = null;
		}
	}

	public CameraPose pose() {
		return pose;
	}

	public void setPose(CameraPose pose) {
		this.pose = pose;
	}

	/** Once per rendered frame, before the picture is placed. */
	public void frame(double seconds) {
		if (entity != null) {
			entity.moveTo(pose);
		}
	}
}
