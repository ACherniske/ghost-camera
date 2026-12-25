package ghostcam.core.director;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What the picker knows about the target.
 *
 * @param speed blocks a second over the ground
 * @param hunted whether a mob that is after the target can show its view
 * @param cameras the numbers of the saved cameras that see the target now
 * @param spoiled whether the current shot shows nothing useful any more
 * @param surprise a mob that the target has not noticed, or null
 */
public record Situation(double speed, boolean danger, boolean hunted, List<Integer> cameras, boolean spoiled, @Nullable Surprise surprise) {
	public Situation {
		cameras = List.copyOf(cameras);
	}

	public Situation(double speed, boolean danger, boolean hunted, List<Integer> cameras, boolean spoiled) {
		this(speed, danger, hunted, cameras, spoiled, null);
	}
}
