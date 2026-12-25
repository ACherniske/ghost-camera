package ghostcam.core.camera;

import ghostcam.core.geom.Pos;

/** Where the camera is and where it looks, with Minecraft's angles: yaw 0 looks along +z, pitch 90 looks down. */
public record CameraPose(Pos pos, float yaw, float pitch) {
	public CameraPose {
		pitch = Math.clamp(pitch, -90f, 90f);
	}
}
