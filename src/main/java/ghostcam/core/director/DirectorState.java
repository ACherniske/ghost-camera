package ghostcam.core.director;

import ghostcam.core.zone.Camera;
import java.util.Optional;

/**
 * @param current        the camera being shown
 * @param since          when (seconds) the current camera was cut to
 * @param manualOverride true while the viewer has taken manual control
 */
public record DirectorState(Optional<Camera> current, double since, boolean manualOverride) {
	public static DirectorState initial() {
		return new DirectorState(Optional.empty(), 0, false);
	}
}
