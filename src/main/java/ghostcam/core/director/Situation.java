package ghostcam.core.director;

import java.util.List;

/**
 * What the picker knows about the target.
 *
 * @param speed blocks a second over the ground
 * @param hunted whether a mob that is after the target can show its view
 * @param cameras the numbers of the saved cameras that see the target now
 * @param spoiled whether the current shot shows nothing useful any more
 */
public record Situation(double speed, boolean danger, boolean hunted, List<Integer> cameras, boolean spoiled) {
	public Situation {
		cameras = List.copyOf(cameras);
	}
}
