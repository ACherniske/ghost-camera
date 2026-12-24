package ghostcam.client.camera;

import ghostcam.core.camera.CameraPose;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.Level;

/**
 * Stands in for the body as "the camera", so Minecraft draws the body and stops steering it.
 * It is never added to the level and never sent.
 */
final class CameraEntity extends Marker {
	/** Servers count ids up from 1. Without an id, comparing entities throws. */
	private static final int ID = -7340;

	CameraEntity(Level level) {
		super(EntityTypes.MARKER, level);
		setId(ID);
	}

	void moveTo(CameraPose pose) {
		snapTo(pose.pos().x(), pose.pos().y(), pose.pos().z(), pose.yaw(), pose.pitch());
	}
}
