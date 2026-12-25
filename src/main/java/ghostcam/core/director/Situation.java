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
 * @param newPlace whether the target has come to a place that no {@link Shot.Kind#HIGH} shot has shown
 * @param ruined whether the current shot is so bad that it cannot wait
 * @param entrance a big mob that has not been shown yet, or null
 */
public record Situation(double speed, boolean danger, boolean hunted, List<Integer> cameras, boolean spoiled, @Nullable Surprise surprise, boolean ruined, boolean newPlace,
		@Nullable Entrance entrance) {
	public Situation {
		cameras = List.copyOf(cameras);
	}

	public Situation(double speed, boolean danger, boolean hunted, List<Integer> cameras, boolean spoiled, @Nullable Surprise surprise, boolean ruined, boolean newPlace) {
		this(speed, danger, hunted, cameras, spoiled, surprise, ruined, newPlace, null);
	}

	public Situation(double speed, boolean danger, boolean hunted, List<Integer> cameras, boolean spoiled, @Nullable Surprise surprise) {
		this(speed, danger, hunted, cameras, spoiled, surprise, false, false);
	}

	public Situation(double speed, boolean danger, boolean hunted, List<Integer> cameras, boolean spoiled) {
		this(speed, danger, hunted, cameras, spoiled, null);
	}
}
