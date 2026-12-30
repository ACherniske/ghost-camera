package ghostcam.core.director;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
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
 * @param climb blocks a second up stairs or ladders, less than 0 down
 * @param events what has just happened
 * @param spotted a mob that the target has just seen but the viewer has not, or null
 * @param point what makes the target do what it does and is not in the picture, or null
 * @param near whether something may hurt the target at any moment
 * @param lost whether the camera cannot follow the target at once: anything but its eyes is better
 * @param falls whether the target goes up or down so fast that only a camera behind it keeps up
 * @param backlit degrees from right behind the target to where a camera sees it dark before a light, or null
 */
public record Situation(double speed, boolean danger, boolean hunted, List<Integer> cameras, boolean spoiled, @Nullable Surprise surprise, boolean ruined, boolean newPlace,
		@Nullable Entrance entrance, double climb, Set<Event> events, @Nullable Surprise spotted,
		@Nullable Point point, boolean near, @Nullable Double backlit, boolean lost, boolean falls) {
	public Situation {
		cameras = List.copyOf(cameras);
		events = Set.copyOf(events);
	}

	public Situation(double speed, boolean danger, boolean hunted, List<Integer> cameras, boolean spoiled, @Nullable Surprise surprise, boolean ruined, boolean newPlace, @Nullable Entrance entrance) {
		this(speed, danger, hunted, cameras, spoiled, surprise, ruined, newPlace, entrance, 0, Set.of(), null, null, false, null, false, false);
	}

	/** The same on stairs. */
	public Situation climbing(double climb) {
		return new Situation(speed, danger, hunted, cameras, spoiled, surprise, ruined, newPlace, entrance, climb, events, spotted, point, near, backlit, lost, falls);
	}

	/** The same when the target has just seen a mob. */
	public Situation spotting(@Nullable Surprise spotted) {
		return new Situation(speed, danger, hunted, cameras, spoiled, surprise, ruined, newPlace, entrance, climb, events, spotted, point, near, backlit, lost, falls);
	}

	/** The same with something that the viewer must see. */
	public Situation at(@Nullable Point point) {
		return new Situation(speed, danger, hunted, cameras, spoiled, surprise, ruined, newPlace, entrance, climb, events, spotted, point, near, backlit, lost, falls);
	}

	/** The same if something may hurt the target at any moment. */
	public Situation near(boolean near) {
		return new Situation(speed, danger, hunted, cameras, spoiled, surprise, ruined, newPlace, entrance, climb, events, spotted, point, near, backlit, lost, falls);
	}

	/** The same if the camera cannot follow. */
	public Situation lost(boolean lost) {
		return new Situation(speed, danger, hunted, cameras, spoiled, surprise, ruined, newPlace, entrance, climb, events, spotted, point, near, backlit, lost, falls);
	}

	/** The same if the target falls, or rides up or down a steep track. */
	public Situation falling(boolean falls) {
		return new Situation(speed, danger, hunted, cameras, spoiled, surprise, ruined, newPlace, entrance, climb, events, spotted, point, near, backlit, lost, falls);
	}

	/** The same before a light. */
	public Situation backlit(@Nullable Double backlit) {
		return new Situation(speed, danger, hunted, cameras, spoiled, surprise, ruined, newPlace, entrance, climb, events, spotted, point, near, backlit, lost, falls);
	}

	/** The same when this has happened too. */
	public Situation with(Event event) {
		var all = EnumSet.of(event);
		all.addAll(events);
		return new Situation(speed, danger, hunted, cameras, spoiled, surprise, ruined, newPlace, entrance, climb, all, spotted, point, near, backlit, lost, falls);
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
