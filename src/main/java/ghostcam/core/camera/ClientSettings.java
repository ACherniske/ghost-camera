package ghostcam.core.camera;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * How one player's camera moves. Values out of range are moved to the nearest that is allowed.
 *
 * @param startSpeed flying speed in blocks a second, until the wheel changes it
 * @param glide whether saved cameras are glided to instead of cut to
 * @param followDistance blocks from a target, until the wheel changes it
 * @param smoothing how softly the camera moves: 1 is normal, 0 is not at all
 * @param hearTarget whether to hear what a followed player hears, instead of what is around the camera
 * @param cameraMotion how much the hand on the director's camera sways and shakes: 1 is normal, 0 is a tripod
 * @param playerInfo whether to show what matters about the followed player: hearts, effects, an open chest
 * @param cinemaBars whether the director's picture is as wide as in the cinema
 * @param look the colours of the director's picture
 * @param brightenDark how much the director lifts dark places: 1 is much, 0 is not at all
 * @param followAction whether the director moves to whichever player has the most going on
 * @param panel how open chests and workstations look
 * @param info what of all that there is to say about the followed player is shown
 */
public record ClientSettings(double startSpeed, boolean glide, double glideSeconds, double followDistance, double smoothing, boolean hearTarget, double cameraMotion, boolean playerInfo, boolean cinemaBars, Look look, double brightenDark, boolean followAction, Panel panel, Info info) {
	/** {@link #NATURAL} only darkens the corners a little. */
	public enum Look {
		OFF, NATURAL, WARM, COLD, NOIR
	}

	/** {@link #INVENTORY} is like Minecraft's own windows. */
	public enum Panel {
		PARCHMENT, INVENTORY, SIMPLE
	}

	/** Where the map is that a followed player holds, seen from outside. */
	public enum HeldMap {
		OFF, UPPER_LEFT, UPPER_RIGHT, LOWER_LEFT, LOWER_RIGHT
	}

	/**
	 * Counts only with {@link #playerInfo}.
	 *
	 * @param moments a totem that saves them, a tool that breaks or soon will
	 * @param pickups what they pick up from the ground
	 * @param opponent the health of what they fight
	 * @param clicks the sounds that their own screen makes
	 * @param runTimer the time of a run through a zone that wants it
	 */
	public record Info(boolean hearts, boolean effects, boolean airAndHunger, boolean moments, boolean pickups, boolean advancements, boolean deathCard, boolean opponent, boolean clicks, boolean runTimer, HeldMap heldMap) {
		public static final Info DEFAULTS = new Info(true, true, true, true, true, true, true, false, true, true, HeldMap.OFF);

		public Info withHearts(boolean hearts) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}

		public Info withEffects(boolean effects) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}

		public Info withAirAndHunger(boolean airAndHunger) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}

		public Info withMoments(boolean moments) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}

		public Info withPickups(boolean pickups) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}

		public Info withAdvancements(boolean advancements) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}

		public Info withDeathCard(boolean deathCard) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}

		public Info withOpponent(boolean opponent) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}

		public Info withClicks(boolean clicks) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}

		public Info withRunTimer(boolean runTimer) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}

		public Info withHeldMap(HeldMap heldMap) {
			return new Info(hearts, effects, airAndHunger, moments, pickups, advancements, deathCard, opponent, clicks, runTimer, heldMap);
		}
	}

	public static final double MIN_GLIDE_SECONDS = 0.5;
	public static final double MAX_GLIDE_SECONDS = 10;
	public static final double MAX_SMOOTHING = 3;
	public static final double MAX_CAMERA_MOTION = 2;
	public static final ClientSettings DEFAULTS = new ClientSettings(10, false, 1.5, 5, 1, true, 1, true, false, Look.NATURAL, 0.7, false, Panel.PARCHMENT, Info.DEFAULTS);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/**
	 * {@code problem} tells the player what is wrong with the file. {@code mayReplace} is false if it holds
	 * something that could be neither read nor copied.
	 */
	public record Loaded(ClientSettings settings, Optional<String> problem, boolean mayReplace) {
	}

	public ClientSettings {
		startSpeed = Math.clamp(startSpeed, Flight.MIN_SPEED, Flight.MAX_SPEED);
		glideSeconds = Math.clamp(glideSeconds, MIN_GLIDE_SECONDS, MAX_GLIDE_SECONDS);
		followDistance = Math.clamp(followDistance, Follow.MIN_DISTANCE, Follow.MAX_DISTANCE);
		smoothing = Math.clamp(smoothing, 0, MAX_SMOOTHING);
		cameraMotion = Math.clamp(cameraMotion, 0, MAX_CAMERA_MOTION);
		brightenDark = Math.clamp(brightenDark, 0, 1);
	}

	public ClientSettings withStartSpeed(double startSpeed) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withGlide(boolean glide) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withGlideSeconds(double glideSeconds) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withFollowDistance(double followDistance) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withSmoothing(double smoothing) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withHearTarget(boolean hearTarget) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withCameraMotion(double cameraMotion) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withPlayerInfo(boolean playerInfo) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withCinemaBars(boolean cinemaBars) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withLook(Look look) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withBrightenDark(double brightenDark) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withFollowAction(boolean followAction) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withPanel(Panel panel) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	public ClientSettings withInfo(Info info) {
		return new ClientSettings(startSpeed, glide, glideSeconds, followDistance, smoothing, hearTarget, cameraMotion, playerInfo, cinemaBars, look, brightenDark, followAction, panel, info);
	}

	/** A missing file or value gives the default. A file with a mistake is copied first and gives only defaults. */
	public static Loaded load(Path file) {
		String problem;
		try {
			return new Loaded(read(JsonParser.parseString(Files.readString(file)).getAsJsonObject()), Optional.empty(), true);
		} catch (NoSuchFileException e) {
			return new Loaded(DEFAULTS, Optional.empty(), true);
		} catch (IOException | RuntimeException e) {
			problem = "Problem in " + file.getFileName() + ": " + e.getMessage() + ". The defaults are used. ";
		}
		try {
			return new Loaded(DEFAULTS, Optional.of(problem + "The old file is kept as " + PlayerFile.backUp(file).getFileName()), true);
		} catch (IOException e) {
			return new Loaded(DEFAULTS, Optional.of(problem + "It could not be copied, so nothing will be saved"), false);
		}
	}

	private static ClientSettings read(JsonObject o) {
		return new ClientSettings(
				number(o, "startSpeed", DEFAULTS.startSpeed),
				bool(o, "glide", DEFAULTS.glide),
				number(o, "glideSeconds", DEFAULTS.glideSeconds),
				number(o, "followDistance", DEFAULTS.followDistance),
				number(o, "smoothing", DEFAULTS.smoothing),
				bool(o, "hearTarget", DEFAULTS.hearTarget),
				number(o, "cameraMotion", DEFAULTS.cameraMotion),
				bool(o, "playerInfo", DEFAULTS.playerInfo),
				bool(o, "cinemaBars", DEFAULTS.cinemaBars),
				choice(o, "look", Look.values(), DEFAULTS.look, "off, natural, warm, cold or noir"),
				number(o, "brightenDark", DEFAULTS.brightenDark),
				bool(o, "followAction", DEFAULTS.followAction),
				choice(o, "panel", Panel.values(), DEFAULTS.panel, "parchment, inventory or simple"),
				new Info(
						bool(o, "hearts", Info.DEFAULTS.hearts),
						bool(o, "effects", Info.DEFAULTS.effects),
						bool(o, "airAndHunger", Info.DEFAULTS.airAndHunger),
						bool(o, "moments", Info.DEFAULTS.moments),
						bool(o, "pickups", Info.DEFAULTS.pickups),
						bool(o, "advancements", Info.DEFAULTS.advancements),
						bool(o, "deathCard", Info.DEFAULTS.deathCard),
						bool(o, "opponent", Info.DEFAULTS.opponent),
						bool(o, "clicks", Info.DEFAULTS.clicks),
						bool(o, "runTimer", Info.DEFAULTS.runTimer),
						choice(o, "heldMap", HeldMap.values(), Info.DEFAULTS.heldMap, "off, upper_left, upper_right, lower_left or lower_right")));
	}

	private static <E extends Enum<E>> E choice(JsonObject o, String key, E[] values, E otherwise, String allowed) {
		if (!o.has(key)) {
			return otherwise;
		}
		for (E value : values) {
			if (o.get(key) instanceof JsonPrimitive p && p.isString() && p.getAsString().equalsIgnoreCase(value.name())) {
				return value;
			}
		}
		throw new IllegalArgumentException(key + " must be " + allowed);
	}

	private static double number(JsonObject o, String key, double otherwise) {
		if (!o.has(key)) {
			return otherwise;
		}
		if (o.get(key) instanceof JsonPrimitive p && p.isNumber()) {
			return p.getAsDouble();
		}
		throw new IllegalArgumentException(key + " must be a number");
	}

	private static boolean bool(JsonObject o, String key, boolean otherwise) {
		if (!o.has(key)) {
			return otherwise;
		}
		if (o.get(key) instanceof JsonPrimitive p && p.isBoolean()) {
			return p.getAsBoolean();
		}
		throw new IllegalArgumentException(key + " must be true or false");
	}

	public void save(Path file) throws IOException {
		var o = new JsonObject();
		o.addProperty("startSpeed", startSpeed);
		o.addProperty("glide", glide);
		o.addProperty("glideSeconds", glideSeconds);
		o.addProperty("followDistance", followDistance);
		o.addProperty("smoothing", smoothing);
		o.addProperty("hearTarget", hearTarget);
		o.addProperty("cameraMotion", cameraMotion);
		o.addProperty("playerInfo", playerInfo);
		o.addProperty("cinemaBars", cinemaBars);
		o.addProperty("look", look.name().toLowerCase(Locale.ROOT));
		o.addProperty("brightenDark", brightenDark);
		o.addProperty("followAction", followAction);
		o.addProperty("panel", panel.name().toLowerCase(Locale.ROOT));
		o.addProperty("hearts", info.hearts);
		o.addProperty("effects", info.effects);
		o.addProperty("airAndHunger", info.airAndHunger);
		o.addProperty("moments", info.moments);
		o.addProperty("pickups", info.pickups);
		o.addProperty("advancements", info.advancements);
		o.addProperty("deathCard", info.deathCard);
		o.addProperty("opponent", info.opponent);
		o.addProperty("clicks", info.clicks);
		o.addProperty("runTimer", info.runTimer);
		o.addProperty("heldMap", info.heldMap.name().toLowerCase(Locale.ROOT));
		PlayerFile.write(file, GSON.toJson(o) + "\n");
	}
}
