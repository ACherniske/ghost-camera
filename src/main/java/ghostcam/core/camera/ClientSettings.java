package ghostcam.core.camera;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import ghostcam.core.director.Shot;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * How one player's camera moves, and what is shown with it. Values out of range are moved to the nearest that is allowed.
 *
 * @param startSpeed flying speed in blocks a second, until the wheel changes it
 * @param followDistance blocks from a target, until the wheel changes it
 * @param smoothing how softly the camera moves: 1 is normal, 0 is not at all
 * @param cameraMotion how much the hand on the director's camera sways and shakes: 1 is normal, 0 is a tripod
 * @param brightenDark how much the director lifts dark places: 1 is much, 0 is not at all
 * @param heartsSeconds how long hearts stay after the last change; {@link #ALWAYS} is for ever, and then food does too
 * @param look the colours of the director's picture
 * @param markers what is shown of zones and cameras in the world
 * @param on what is switched on
 * @param shotsOff what the director does not show; there is always a chase
 * @param styles how each part looks
 * @param timerLook how the clock of a run looks
 * @param timerWood what it is made of if it is a sign
 */
public record ClientSettings(double startSpeed, double glideSeconds, double followDistance, double smoothing, double cameraMotion, double brightenDark, double heartsSeconds, Look look, Pace pace, Effects effects, HeldMap heldMap, Markers markers, Set<Toggle> on, Set<Shot.Kind> shotsOff, Map<Part, Panel> styles, TimerLook timerLook, SignWood timerWood) {
	/** {@link #NATURAL} only darkens the corners a little. */
	public enum Look {
		OFF, NATURAL, WARM, COLD, NOIR
	}

	/** {@link #INVENTORY} is like Minecraft's own windows. */
	public enum Panel {
		PARCHMENT, INVENTORY, SIMPLE
	}

	/** What has a style of its own. A file without it has that of the chests, which once was the only one. */
	public enum Part {
		CHESTS("panel"), POPUPS("popupStyle"), DEATH_CARD("deathCardStyle"), MAP("mapStyle");

		private final String key;

		Part(String key) {
			this.key = key;
		}
	}

	/** {@link #SIGN} hangs from the edge of the picture. {@link #BOSS_BAR} is full after every minute. */
	public enum TimerLook {
		SIGN, NUMBERS, CLOCK, BOSS_BAR, COUNTER, SCULK
	}

	/** By their names in Minecraft. */
	public enum SignWood {
		WARPED, OAK, SPRUCE, BIRCH, JUNGLE, ACACIA, DARK_OAK, MANGROVE, CHERRY, PALE_OAK, CRIMSON
	}

	/** Where the map is that a followed player holds, seen from outside. */
	public enum HeldMap {
		OFF, UPPER_LEFT, UPPER_RIGHT, LOWER_LEFT, LOWER_RIGHT
	}

	/** {@link #BRIEF} is only when they begin and soon end. */
	public enum Effects {
		ALWAYS, BRIEF, OFF
	}

	/** How often the director cuts. */
	public enum Pace {
		CALM(1.5), NORMAL(1), FAST(0.65);

		/** How long shots are, of the normal length. */
		public final double length;

		Pace(double length) {
			this.length = length;
		}
	}

	/** {@link #EDITING} is while a box is marked, or one zone whose outlines are on. */
	public enum ZonesShown {
		OFF, EDITING, ALWAYS
	}

	/** @param distance how many blocks away one still sees them */
	public record Markers(ZonesShown zones, double distance) {
		public Markers {
			distance = Math.clamp(distance, MIN_MARKER_DISTANCE, MAX_MARKER_DISTANCE);
		}

		public Markers withZones(ZonesShown zones) {
			return new Markers(zones, distance);
		}

		public Markers withDistance(double distance) {
			return new Markers(zones, distance);
		}
	}

	/** What can be on or off. */
	public enum Toggle {
		/** Saved cameras are glided to instead of cut to. */
		GLIDE("glide", false),
		/** One hears what a followed player hears, instead of what is around the camera. */
		HEAR_TARGET("hearTarget", true),
		/** The camera's own lines at the upper left, and all else that Clean View hides. */
		CAMERA_TEXTS("cameraTexts", true),
		/** The warning when the own body is hurt. */
		BODY_HURT("bodyHurt", true),
		CINEMA_BARS("cinemaBars", false),
		/** The director moves to whichever player has the most going on. */
		FOLLOW_ACTION("followAction", false),
		/** Without it there is nothing of all that follows. */
		PLAYER_INFO("playerInfo", true),
		HEARTS("hearts", true),
		AIR_AND_HUNGER("airAndHunger", true),
		/** The health of what they fight. */
		OPPONENT("opponent", false),
		/** Hotbar, hearts and food in first person. */
		HOTBAR("hotbar", true),
		/** The sounds that their own screen makes. */
		CLICKS("clicks", true),
		LOW_HEALTH_EDGE("lowHealthEdge", true),
		/** The colour of poison, wither and frost. */
		EFFECT_EDGE("effectEdge", true),
		/** What they pick up from the ground. */
		PICKUPS("pickups", true),
		RARE_FINDS("rareFinds", false, "pickups"),
		BIG_KILLS("bigKills", false),
		/** A tool that breaks or soon will. */
		TOOLS("tools", false, "moments"),
		TOTEM("totem", true, "moments"),
		ADVANCEMENTS("advancements", false),
		DEATH_CARD("deathCard", true),
		/** The time of a run through a zone that wants it. */
		RUN_TIMER("runTimer", true),
		/** What they have open: chests, workstations, their inventory. */
		CHESTS("chests", true),
		PLAYER_NAME("playerName", true),
		/** The areas in the zones that are shown. */
		AREAS("showAreas", true),
		/** Saved and shared cameras stand in the world, as the head of the player. */
		SHOW_CAMERAS("showCameras", true),
		/** Of the zones and cameras that are shown. */
		MARKER_NAMES("markerNames", true),
		/** What a camera that is shown sees. */
		CAMERA_VIEWS("cameraViews", true),
		/** The lines and names of zones and cameras through walls. */
		MARKERS_THROUGH_WALLS("markersThroughWalls", true);

		private final String key;
		private final boolean byDefault;
		/** What stood for it too in older files. */
		private final @Nullable String before;

		Toggle(String key, boolean byDefault) {
			this(key, byDefault, null);
		}

		Toggle(String key, boolean byDefault, @Nullable String before) {
			this.key = key;
			this.byDefault = byDefault;
			this.before = before;
		}
	}

	public static final double MIN_GLIDE_SECONDS = 0.5;
	public static final double MAX_GLIDE_SECONDS = 10;
	public static final double MAX_SMOOTHING = 3;
	public static final double MAX_CAMERA_MOTION = 2;
	public static final double MIN_HEARTS_SECONDS = 1;
	public static final double MIN_MARKER_DISTANCE = 16;
	public static final double MAX_MARKER_DISTANCE = 256;
	/** More than any number of seconds that can be chosen. */
	public static final double ALWAYS = 31;
	public static final ClientSettings DEFAULTS = new ClientSettings(10, 1.5, 5, 1, 1, 0.7, 3, Look.NATURAL, Pace.NORMAL, Effects.BRIEF, HeldMap.UPPER_LEFT, new Markers(ZonesShown.EDITING, 128),
			Arrays.stream(Toggle.values()).filter(t -> t.byDefault).collect(Collectors.toSet()), Set.of(),
			Map.of(Part.CHESTS, Panel.INVENTORY, Part.POPUPS, Panel.INVENTORY, Part.DEATH_CARD, Panel.INVENTORY, Part.MAP, Panel.PARCHMENT), TimerLook.SIGN, SignWood.MANGROVE);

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
		heartsSeconds = Math.clamp(heartsSeconds, MIN_HEARTS_SECONDS, ALWAYS);
		on = Set.copyOf(on);
		shotsOff = shotsOff.stream().filter(k -> k != Shot.Kind.CHASE).collect(Collectors.toUnmodifiableSet());
		styles = Map.copyOf(styles);
	}

	private static Map<Part, Panel> all(Panel panel) {
		return Arrays.stream(Part.values()).collect(Collectors.toMap(p -> p, p -> panel));
	}

	public boolean on(Toggle toggle) {
		return on.contains(toggle);
	}

	/** Whether this part of what there is to say about the followed player is wanted. */
	public boolean shows(Toggle toggle) {
		return on(Toggle.PLAYER_INFO) && on(toggle);
	}

	public ClientSettings with(Toggle toggle, boolean wanted) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, changed(Toggle.class, on, toggle, wanted), shotsOff, styles, timerLook, timerWood);
	}

	public boolean shot(Shot.Kind kind) {
		return !shotsOff.contains(kind);
	}

	public ClientSettings withShot(Shot.Kind kind, boolean wanted) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, changed(Shot.Kind.class, shotsOff, kind, !wanted), styles, timerLook, timerWood);
	}

	private static <E extends Enum<E>> Set<E> changed(Class<E> type, Set<E> before, E value, boolean in) {
		var after = EnumSet.noneOf(type);
		after.addAll(before);
		if (in) {
			after.add(value);
		} else {
			after.remove(value);
		}
		return after;
	}

	public Panel style(Part part) {
		return styles.get(part);
	}

	/** The style of all parts, if it is the same. */
	public Optional<Panel> style() {
		return styles.values().stream().distinct().count() == 1 ? Optional.of(style(Part.CHESTS)) : Optional.empty();
	}

	public ClientSettings withStyle(Part part, Panel panel) {
		var changed = new EnumMap<>(styles);
		changed.put(part, panel);
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, changed, timerLook, timerWood);
	}

	public ClientSettings withStyle(Panel panel) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, all(panel), timerLook, timerWood);
	}

	public ClientSettings withStartSpeed(double startSpeed) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withGlideSeconds(double glideSeconds) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withFollowDistance(double followDistance) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withSmoothing(double smoothing) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withCameraMotion(double cameraMotion) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withBrightenDark(double brightenDark) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withHeartsSeconds(double heartsSeconds) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withLook(Look look) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withPace(Pace pace) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withEffects(Effects effects) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withHeldMap(HeldMap heldMap) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withMarkers(Markers markers) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withTimerLook(TimerLook timerLook) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
	}

	public ClientSettings withTimerWood(SignWood timerWood) {
		return new ClientSettings(startSpeed, glideSeconds, followDistance, smoothing, cameraMotion, brightenDark, heartsSeconds, look, pace, effects, heldMap, markers, on, shotsOff, styles, timerLook, timerWood);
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

	/** From {@link #text}, or an exception that tells what is wrong with it. */
	public static ClientSettings parse(String text) {
		JsonElement json;
		try {
			json = JsonParser.parseString(text);
		} catch (RuntimeException e) {
			throw new IllegalArgumentException("no settings", e);
		}
		// Anything else would only bring back the defaults.
		if (!(json instanceof JsonObject o) || Collections.disjoint(o.keySet(), DEFAULTS.json().keySet())) {
			throw new IllegalArgumentException("no settings");
		}
		return read(o);
	}

	/** All of it, as in the file. */
	public String text() {
		return GSON.toJson(json());
	}

	private static ClientSettings read(JsonObject o) {
		var on = EnumSet.noneOf(Toggle.class);
		for (Toggle toggle : Toggle.values()) {
			if (bool(o, toggle.key, toggle.before == null ? toggle.byDefault : bool(o, toggle.before, toggle.byDefault))) {
				on.add(toggle);
			}
		}
		var styles = new EnumMap<Part, Panel>(Part.class);
		@Nullable Panel chests = choice(o, Part.CHESTS.key, Panel.values(), null, "parchment, inventory or simple");
		for (Part part : Part.values()) {
			styles.put(part, choice(o, part.key, Panel.values(), chests == null ? DEFAULTS.style(part) : chests, "parchment, inventory or simple"));
		}
		return new ClientSettings(
				number(o, "startSpeed", DEFAULTS.startSpeed),
				number(o, "glideSeconds", DEFAULTS.glideSeconds),
				number(o, "followDistance", DEFAULTS.followDistance),
				number(o, "smoothing", DEFAULTS.smoothing),
				number(o, "cameraMotion", DEFAULTS.cameraMotion),
				number(o, "brightenDark", DEFAULTS.brightenDark),
				number(o, "heartsSeconds", DEFAULTS.heartsSeconds),
				choice(o, "look", Look.values(), DEFAULTS.look, "off, natural, warm, cold or noir"),
				choice(o, "pace", Pace.values(), DEFAULTS.pace, "calm, normal or fast"),
				effects(o),
				choice(o, "heldMap", HeldMap.values(), DEFAULTS.heldMap, "off, upper_left, upper_right, lower_left or lower_right"),
				new Markers(choice(o, "showZones", ZonesShown.values(), DEFAULTS.markers.zones, "off, editing or always"),
						number(o, "markerDistance", DEFAULTS.markers.distance)),
				on, shotsOff(o), styles, timerLook(o),
				choice(o, "timerWood", SignWood.values(), DEFAULTS.timerWood, "a wood, like oak or dark_oak"));
	}

	/** Once they were only on or off. */
	private static Effects effects(JsonObject o) {
		if (o.get("effects") instanceof JsonPrimitive p && p.isBoolean()) {
			return p.getAsBoolean() ? Effects.ALWAYS : Effects.OFF;
		}
		return choice(o, "effects", Effects.values(), DEFAULTS.effects, "always, brief or off");
	}

	/** Once it was drawn like the panels. */
	private static TimerLook timerLook(JsonObject o) {
		if (o.get("timerStyle") instanceof JsonPrimitive p && Arrays.stream(Panel.values()).anyMatch(panel -> panel.name().equalsIgnoreCase(p.getAsString()))) {
			return DEFAULTS.timerLook;
		}
		return choice(o, "timerStyle", TimerLook.values(), DEFAULTS.timerLook, "sign, numbers, clock, boss_bar, counter or sculk");
	}

	private static Set<Shot.Kind> shotsOff(JsonObject o) {
		var off = EnumSet.noneOf(Shot.Kind.class);
		if (!o.has("shotsOff")) {
			return off;
		}
		if (!(o.get("shotsOff") instanceof JsonArray names)) {
			throw new IllegalArgumentException("shotsOff must be a list of shots");
		}
		for (JsonElement name : names) {
			off.add(Arrays.stream(Shot.Kind.values()).filter(k -> name.isJsonPrimitive() && k.name().equalsIgnoreCase(name.getAsString())).findFirst()
					.orElseThrow(() -> new IllegalArgumentException("shotsOff has an unknown shot, " + name)));
		}
		return off;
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

	private JsonObject json() {
		var o = new JsonObject();
		o.addProperty("startSpeed", startSpeed);
		o.addProperty("glideSeconds", glideSeconds);
		o.addProperty("followDistance", followDistance);
		o.addProperty("smoothing", smoothing);
		o.addProperty("cameraMotion", cameraMotion);
		o.addProperty("brightenDark", brightenDark);
		o.addProperty("heartsSeconds", heartsSeconds);
		o.addProperty("look", name(look));
		o.addProperty("pace", name(pace));
		o.addProperty("effects", name(effects));
		o.addProperty("heldMap", name(heldMap));
		o.addProperty("showZones", name(markers.zones));
		o.addProperty("markerDistance", markers.distance);
		for (Toggle toggle : Toggle.values()) {
			o.addProperty(toggle.key, on(toggle));
		}
		var off = new JsonArray();
		shotsOff.stream().sorted().forEach(k -> off.add(name(k)));
		o.add("shotsOff", off);
		for (Part part : Part.values()) {
			o.addProperty(part.key, name(style(part)));
		}
		o.addProperty("timerStyle", name(timerLook));
		o.addProperty("timerWood", name(timerWood));
		return o;
	}

	private static String name(Enum<?> value) {
		return value.name().toLowerCase(Locale.ROOT);
	}

	public void save(Path file) throws IOException {
		PlayerFile.write(file, text() + "\n");
	}
}
