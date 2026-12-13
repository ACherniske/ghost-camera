package ghostcam.core.zone;

import ghostcam.core.geom.Pos;

/** A saved camera shot. {@code fov} is null to use the viewer's own FOV. */
public record Camera(String id, String name, Pos pos, float yaw, float pitch, Double fov, CameraKind kind) {
}
