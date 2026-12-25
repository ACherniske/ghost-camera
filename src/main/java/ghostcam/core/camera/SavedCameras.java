package ghostcam.core.camera;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.core.zone.ZoneJson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeMap;

/**
 * One player's saved shots on one server, numbered 1 to 9, kept as {@code {"version":1,"cameras":[...]}}.
 * A file that could not be read in full is copied first, so that saving never loses what was in it.
 */
public final class SavedCameras {
	private static final int MAX = 9;
	private static final int VERSION = 1;
	/** What Minecraft's own slider allows. */
	private static final double MIN_FOV = 30;
	private static final double MAX_FOV = 110;
	private static final int MAX_NAME_IN_FILE = 64;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public record Saved(int number, String dimension, Camera camera) {
	}

	/** {@code problem} tells the player what could not be read. */
	public record Loaded(SavedCameras cameras, Optional<String> problem) {
	}

	private final TreeMap<Integer, Saved> byNumber = new TreeMap<>();
	/** Whether the file holds something that could not be read or copied, and so must not be replaced. */
	private boolean fileIsPrecious;

	/** The file for a server address or world folder. Its hash keeps apart names that look alike once cleaned. */
	public static String fileName(String server) {
		String lower = server.toLowerCase(Locale.ROOT);
		String clean = lower.replaceAll("[^a-z0-9.-]", "_");
		return clean.substring(0, Math.min(clean.length(), MAX_NAME_IN_FILE)) + "-" + hash(lower) + ".json";
	}

	private static String hash(String text) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash, 0, 4);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("every Java has SHA-256", e);
		}
	}

	public static Loaded load(Path file) {
		var cameras = new SavedCameras();
		var problems = new ArrayList<String>();
		try {
			cameras.read(Files.readString(file), problems);
		} catch (NoSuchFileException e) {
			return new Loaded(cameras, Optional.empty());
		} catch (IOException | RuntimeException e) {
			problems.add(e.toString());
		}
		if (problems.isEmpty()) {
			return new Loaded(cameras, Optional.empty());
		}
		String kept;
		try {
			kept = "The old file is kept as " + backUp(file).getFileName();
		} catch (IOException e) {
			cameras.fileIsPrecious = true;
			kept = "It could not be copied, so nothing will be saved";
		}
		return new Loaded(cameras, Optional.of("Problem in " + file.getFileName() + ": " + String.join("; ", problems) + ". " + kept));
	}

	private void read(String text, List<String> problems) {
		JsonObject root = JsonParser.parseString(text).getAsJsonObject();
		int version = root.get("version").getAsInt();
		if (version != VERSION) {
			throw new IllegalArgumentException("unsupported version " + version);
		}
		int index = 0;
		for (JsonElement e : root.getAsJsonArray("cameras")) {
			index++;
			try {
				Saved saved = saved(e.getAsJsonObject());
				if (byNumber.putIfAbsent(saved.number(), saved) != null) {
					throw new IllegalArgumentException("number " + saved.number() + " is used twice");
				}
			} catch (RuntimeException ex) {
				problems.add("camera entry " + index + " skipped (" + ex.getMessage() + ")");
			}
		}
	}

	private static Saved saved(JsonObject o) {
		int number = o.get("number").getAsInt();
		if (number < 1 || number > MAX) {
			throw new IllegalArgumentException("no number " + number);
		}
		Camera camera = ZoneJson.camera(o);
		if (!camera.pos().isFinite() || !Float.isFinite(camera.yaw()) || !Float.isFinite(camera.pitch())) {
			throw new IllegalArgumentException("no such place");
		}
		if (camera.fov() != null && !(camera.fov() >= MIN_FOV && camera.fov() <= MAX_FOV)) {
			throw new IllegalArgumentException("no such FOV");
		}
		return new Saved(number, o.get("dimension").getAsString(), camera);
	}

	/** Copies the file next to itself, unless an earlier copy has the same bytes. */
	private static Path backUp(Path file) throws IOException {
		if (!Files.isRegularFile(file)) {
			throw new IOException("not a file: " + file);
		}
		for (int i = 1; ; i++) {
			Path copy = file.resolveSibling(file.getFileName() + ".broken" + (i == 1 ? "" : i));
			if (!Files.exists(copy)) {
				return Files.copy(file, copy);
			}
			if (Files.mismatch(file, copy) < 0) {
				return copy;
			}
		}
	}

	/** Writes a second file and swaps it in, so a crash never leaves half a file. */
	public void save(Path file) throws IOException {
		if (fileIsPrecious) {
			throw new IOException(file + " could not be read or copied, and is left alone");
		}
		var root = new JsonObject();
		root.addProperty("version", VERSION);
		var cameras = new JsonArray();
		for (Saved saved : byNumber.values()) {
			var o = new JsonObject();
			o.addProperty("number", saved.number());
			o.addProperty("dimension", saved.dimension());
			ZoneJson.camera(saved.camera()).entrySet().forEach(e -> o.add(e.getKey(), e.getValue()));
			cameras.add(o);
		}
		root.add("cameras", cameras);
		Files.createDirectories(file.getParent());
		Path next = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(next, GSON.toJson(root) + "\n");
		Files.move(next, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	/** The number the next camera gets, or empty if all are used. */
	public Optional<Integer> freeNumber() {
		for (int i = 1; i <= MAX; i++) {
			if (!byNumber.containsKey(i)) {
				return Optional.of(i);
			}
		}
		return Optional.empty();
	}

	/** Gives the shot the lowest free number. Empty if there is none. {@code fov} is null to use the viewer's own. */
	public Optional<Saved> add(String name, String dimension, CameraPose pose, Double fov, CameraKind kind) {
		return freeNumber().map(number -> {
			var saved = new Saved(number, dimension, new Camera(String.valueOf(number), name, pose.pos(), pose.yaw(), pose.pitch(), fov, kind));
			byNumber.put(number, saved);
			return saved;
		});
	}

	public Optional<Saved> get(int number) {
		return Optional.ofNullable(byNumber.get(number));
	}

	/** By number. */
	public List<Saved> all() {
		return List.copyOf(byNumber.values());
	}

	public void rename(int number, String name) {
		byNumber.computeIfPresent(number, (n, s) -> {
			Camera c = s.camera();
			return new Saved(n, s.dimension(), new Camera(c.id(), name, c.pos(), c.yaw(), c.pitch(), c.fov(), c.kind()));
		});
	}

	public void remove(int number) {
		byNumber.remove(number);
	}

	/** The camera with the lowest number in this zone. */
	public Optional<Saved> firstIn(ZoneInfo zone) {
		return byNumber.values().stream().filter(s -> s.dimension().equals(zone.dimension()) && zone.contains(s.camera().pos())).findFirst();
	}
}
