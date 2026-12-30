package ghostcam.core.camera;

import ghostcam.core.rules.GhostSessionPolicy;
import ghostcam.core.zone.ZoneInfo;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** The client's side of a ghost view: when to ask the server, and what its answers mean. */
public final class ViewState {
	/** The server's answer to our own exit, which is no news. */
	public static final String CLIENT_EXIT = "client exit";
	public static final String UNSAFE_BODY = "Stand on solid ground first";
	private static final double SECONDS_BETWEEN_UPDATES = 0.05;

	/** What to tell the server. */
	public sealed interface Update {
		record Active(CameraPose pose) implements Update {
		}

		record Exit() implements Update {
		}
	}

	private List<ZoneInfo> zones = List.of();
	/** The zone asked for or viewed, or null. */
	private ZoneInfo asked;
	private boolean granted;
	/** The zone whose view was denied or ended by the server, and is not asked for again by itself. */
	private String refused;
	private String endReason;
	/** The end reason until it is taken, or null. */
	private String news;
	/** Whether the next revoke is the first since asking, and so the one with the real reason. */
	private boolean reasonOpen;
	/** Updates on their way during a revoke may open the view again, so the server is told that it is over. */
	private boolean exitDue;
	private boolean cameraOn;
	private CameraPose lastSent;
	private double lastSentAt = Double.NEGATIVE_INFINITY;

	/** Replaces the zones the player may view. The server also sends lists in which nothing changed. */
	public void zones(List<ZoneInfo> zones) {
		if (zones.equals(this.zones)) {
			return;
		}
		this.zones = List.copyOf(zones);
		refused = null;
		if (asked != null) {
			String id = asked.id();
			asked = find(id).orElse(asked);
		}
	}

	/** The zones the player may view, in every dimension. */
	public List<ZoneInfo> zones() {
		return zones;
	}

	/**
	 * Once per game tick with the camera on. A zone that is not {@code wanted} is not entered, but a view of it
	 * stays open. {@code bodyIsSafe} tells whether a zone may take the body's surroundings away.
	 */
	public Optional<Update> tick(CameraPose pose, String dimension, Predicate<ZoneInfo> wanted, Predicate<ZoneInfo> bodyIsSafe, double nowSeconds) {
		if (!cameraOn) {
			cameraOn = true;
			endReason = null;
		}
		if (exitDue) {
			return exit();
		}
		ZoneInfo zone = zoneAt(pose, dimension, wanted);
		if (zone == null) {
			if (UNSAFE_BODY.equals(endReason)) {
				endReason = null;
			}
			return asked == null ? Optional.empty() : exit();
		}
		if (asked == null || !asked.id().equals(zone.id())) {
			if (asked != null && (serverStaysIn(asked, pose) || !bodyIsSafe.test(zone))) {
				return exit();
			}
			if (zone.id().equals(refused)) {
				return Optional.empty();
			}
			if (!bodyIsSafe.test(zone)) {
				end(UNSAFE_BODY);
				reasonOpen = false;
				return Optional.empty();
			}
		} else if (pose.equals(lastSent)) {
			return Optional.empty();
		}
		if (nowSeconds - lastSentAt < SECONDS_BETWEEN_UPDATES) {
			return Optional.empty();
		}
		if (asked == null || !asked.id().equals(zone.id())) {
			asked = zone;
			granted = false;
			refused = null;
			endReason = null;
			reasonOpen = true;
		}
		lastSent = pose;
		lastSentAt = nowSeconds;
		return Optional.of(new Update.Active(pose));
	}

	/** Something else that the server is told has changed: the next update goes out although the camera is still. */
	public void resend() {
		lastSent = null;
	}

	public void granted(String zoneId) {
		// Else it answers a question from before the camera went elsewhere.
		if (asked != null && asked.id().equals(zoneId)) {
			granted = true;
		}
	}

	/** {@code zoneId} is the zone whose view ended, or empty if none was opened. */
	public void revoked(String zoneId, String reason) {
		if (reason.equals(CLIENT_EXIT)) {
			return;
		}
		if (!zoneId.isEmpty() && asked != null && !asked.id().equals(zoneId)) {
			// The camera has gone on to another zone, which the server has not seen yet.
			return;
		}
		if (reasonOpen) {
			end(reason);
			reasonOpen = false;
		}
		if (asked != null) {
			refused = asked.id();
			asked = null;
			granted = false;
			exitDue = true;
		}
	}

	/** The camera is off: the exit to send, if the server may still have a view open. */
	public Optional<Update> cameraOff() {
		cameraOn = false;
		refused = null;
		return asked != null || exitDue ? exit() : Optional.empty();
	}

	/** The user wants the zone the camera is in, whatever the server said before. */
	public void askAgain() {
		refused = null;
		endReason = null;
	}

	/** The zone whose view is open. */
	public Optional<ZoneInfo> viewing() {
		return granted ? Optional.of(asked) : Optional.empty();
	}

	/** Whether nothing is asked for or viewed. */
	public boolean idle() {
		return asked == null;
	}

	/** Why the last view ended or never began. */
	public Optional<String> endReason() {
		return Optional.ofNullable(endReason);
	}

	/** An end reason the user has not been told yet. Each is given once. */
	public Optional<String> takeNews() {
		var taken = Optional.ofNullable(news);
		news = null;
		return taken;
	}

	private void end(String reason) {
		if (!reason.equals(endReason)) {
			news = reason;
		}
		endReason = reason;
	}

	private Optional<Update> exit() {
		asked = null;
		granted = false;
		exitDue = false;
		return Optional.of(new Update.Exit());
	}

	/** The zone asked for goes first, as on the server, and lasts a little past its edge if no other begins there. */
	private ZoneInfo zoneAt(CameraPose pose, String dimension, Predicate<ZoneInfo> wanted) {
		ZoneInfo current = asked != null && asked.dimension().equals(dimension) ? asked : null;
		if (current != null && current.contains(pose.pos())) {
			return current;
		}
		return zones.stream().filter(z -> z.dimension().equals(dimension) && z.contains(pose.pos()) && wanted.test(z)).findFirst()
				.orElse(current != null && serverStaysIn(current, pose) ? current : null);
	}

	/** The server keeps a view this far outside its zone, and would not open the next one. */
	private static boolean serverStaysIn(ZoneInfo zone, CameraPose pose) {
		return zone.boxes().stream().anyMatch(b -> b.containsWithMargin(pose.pos(), GhostSessionPolicy.EXIT_MARGIN));
	}

	private Optional<ZoneInfo> find(String id) {
		return zones.stream().filter(z -> z.id().equals(id)).findFirst();
	}
}
