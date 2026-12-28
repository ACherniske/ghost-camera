package ghostcam.core.zone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Zone storage format: {@code {"version":1,"zones":[...]}}. */
public final class ZoneJson {
	public static final int VERSION = 1;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private ZoneJson() {
	}

	public static String toJson(List<Zone> zones) {
		JsonObject root = new JsonObject();
		root.addProperty("version", VERSION);
		JsonArray arr = new JsonArray();
		zones.forEach(z -> arr.add(zone(z)));
		root.add("zones", arr);
		return GSON.toJson(root);
	}

	public static List<Zone> fromJson(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		int version = root.get("version").getAsInt();
		if (version != VERSION) {
			throw new IllegalArgumentException("unsupported zone file version " + version);
		}
		List<Zone> zones = new ArrayList<>();
		root.getAsJsonArray("zones").forEach(e -> zones.add(zone(e.getAsJsonObject())));
		return zones;
	}

	/** Zones that parsed, plus one message per zone that did not. */
	public record Parsed(List<Zone> zones, List<String> problems) {
	}

	/**
	 * Like {@link #fromJson} but a zone that fails to parse is skipped and reported instead of failing
	 * the whole file. A bad root or an unknown version still throws.
	 */
	public static Parsed fromJsonSkippingBad(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		int version = root.get("version").getAsInt();
		if (version != VERSION) {
			throw new IllegalArgumentException("unsupported zone file version " + version);
		}
		List<Zone> zones = new ArrayList<>();
		List<String> problems = new ArrayList<>();
		int index = 0;
		for (JsonElement e : root.getAsJsonArray("zones")) {
			try {
				zones.add(zone(e.getAsJsonObject()));
			} catch (RuntimeException ex) {
				problems.add("zone #" + index + " skipped: " + ex);
			}
			index++;
		}
		return new Parsed(zones, problems);
	}

	private static JsonObject zone(Zone z) {
		JsonObject o = new JsonObject();
		o.addProperty("id", z.id());
		o.addProperty("name", z.name());
		o.addProperty("dimension", z.dimension());
		o.add("boxes", boxes(z.boxes()));
		o.add("owners", uuids(z.owners()));
		o.add("viewers", access(z.viewers()));
		JsonArray areas = new JsonArray();
		for (Area a : z.areas()) {
			JsonObject ao = new JsonObject();
			ao.addProperty("id", a.id());
			ao.addProperty("name", a.name());
			ao.add("boxes", boxes(a.boxes()));
			JsonArray ids = new JsonArray();
			a.cameraIds().forEach(ids::add);
			ao.add("cameraIds", ids);
			areas.add(ao);
		}
		o.add("areas", areas);
		JsonArray cams = new JsonArray();
		for (Camera c : z.cameras()) {
			cams.add(camera(c));
		}
		o.add("cameras", cams);
		JsonObject s = new JsonObject();
		s.addProperty("holdSeconds", z.settings().holdSeconds());
		s.addProperty("defaultAudioMode", z.settings().defaultAudioMode().name());
		z.settings().broadcastGroup().ifPresent(g -> s.addProperty("broadcastGroup", g));
		RunTimer timer = z.settings().timer();
		if (!timer.equals(RunTimer.OFF)) {
			JsonObject t = new JsonObject();
			t.addProperty("everywhere", timer.everywhere());
			JsonArray timed = new JsonArray();
			timer.areas().stream().sorted().forEach(timed::add);
			t.add("areas", timed);
			s.add("timer", t);
		}
		o.add("settings", s);
		return o;
	}

	private static Zone zone(JsonObject o) {
		List<Area> areas = new ArrayList<>();
		for (JsonElement e : o.getAsJsonArray("areas")) {
			JsonObject ao = e.getAsJsonObject();
			List<String> ids = new ArrayList<>();
			ao.getAsJsonArray("cameraIds").forEach(i -> ids.add(i.getAsString()));
			areas.add(new Area(ao.get("id").getAsString(), ao.get("name").getAsString(), boxes(ao.getAsJsonArray("boxes")), ids));
		}
		List<Camera> cams = new ArrayList<>();
		for (JsonElement e : o.getAsJsonArray("cameras")) {
			cams.add(camera(e.getAsJsonObject()));
		}
		JsonObject s = o.getAsJsonObject("settings");
		ZoneSettings settings = new ZoneSettings(s.get("holdSeconds").getAsDouble(),
				AudioMode.valueOf(s.get("defaultAudioMode").getAsString()),
				s.has("broadcastGroup") ? Optional.of(s.get("broadcastGroup").getAsString()) : Optional.empty(),
				s.has("timer") ? timer(s.getAsJsonObject("timer")) : RunTimer.OFF);
		return new Zone(o.get("id").getAsString(), o.get("name").getAsString(), o.get("dimension").getAsString(),
				boxes(o.getAsJsonArray("boxes")), uuids(o.getAsJsonArray("owners")), access(o.getAsJsonObject("viewers")),
				areas, cams, settings);
	}

	private static RunTimer timer(JsonObject o) {
		Set<String> areas = new HashSet<>();
		o.getAsJsonArray("areas").forEach(a -> areas.add(a.getAsString()));
		return new RunTimer(o.get("everywhere").getAsBoolean(), areas);
	}

	public static JsonObject camera(Camera c) {
		JsonObject o = new JsonObject();
		o.addProperty("id", c.id());
		o.addProperty("name", c.name());
		o.addProperty("x", c.pos().x());
		o.addProperty("y", c.pos().y());
		o.addProperty("z", c.pos().z());
		o.addProperty("yaw", c.yaw());
		o.addProperty("pitch", c.pitch());
		if (c.fov() != null) {
			o.addProperty("fov", c.fov());
		}
		o.addProperty("kind", c.kind().name());
		return o;
	}

	/** Throws a RuntimeException if anything but the FOV is missing or of the wrong type. */
	public static Camera camera(JsonObject o) {
		return new Camera(o.get("id").getAsString(), o.get("name").getAsString(),
				new Pos(o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble()),
				o.get("yaw").getAsFloat(), o.get("pitch").getAsFloat(),
				o.has("fov") ? o.get("fov").getAsDouble() : null,
				CameraKind.valueOf(o.get("kind").getAsString()));
	}

	private static JsonArray boxes(List<Box3i> boxes) {
		JsonArray arr = new JsonArray();
		for (Box3i b : boxes) {
			JsonArray a = new JsonArray();
			a.add(b.minX());
			a.add(b.minY());
			a.add(b.minZ());
			a.add(b.maxX());
			a.add(b.maxY());
			a.add(b.maxZ());
			arr.add(a);
		}
		return arr;
	}

	private static List<Box3i> boxes(JsonArray arr) {
		List<Box3i> out = new ArrayList<>();
		for (JsonElement e : arr) {
			JsonArray a = e.getAsJsonArray();
			out.add(new Box3i(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(),
					a.get(3).getAsInt(), a.get(4).getAsInt(), a.get(5).getAsInt()));
		}
		return out;
	}

	private static JsonArray uuids(Set<UUID> ids) {
		JsonArray arr = new JsonArray();
		ids.stream().map(UUID::toString).sorted().forEach(arr::add);
		return arr;
	}

	private static Set<UUID> uuids(JsonArray arr) {
		Set<UUID> out = new HashSet<>();
		arr.forEach(e -> out.add(UUID.fromString(e.getAsString())));
		return out;
	}

	private static JsonObject access(Access a) {
		JsonObject o = new JsonObject();
		switch (a) {
			case Access.Everyone e -> o.addProperty("type", "everyone");
			case Access.Listed l -> {
				o.addProperty("type", "listed");
				o.add("players", uuids(l.players()));
			}
		}
		return o;
	}

	private static Access access(JsonObject o) {
		return switch (o.get("type").getAsString()) {
			case "everyone" -> new Access.Everyone();
			case "listed" -> new Access.Listed(uuids(o.getAsJsonArray("players")));
			default -> throw new IllegalArgumentException("unknown access type " + o.get("type"));
		};
	}
}
