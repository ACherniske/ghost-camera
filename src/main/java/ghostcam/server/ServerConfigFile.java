package ghostcam.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import ghostcam.GhostCam;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.Access;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.UUID;

/**
 * Reads the server config. A missing file is created with the defaults. A file with any mistake is
 * left as it is and the mod fails closed: defaults with ghost viewing turned off, so a typo never
 * opens access an admin meant to restrict.
 */
public final class ServerConfigFile {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private ServerConfigFile() {}

	/** What a broken config file gives: the defaults with ghost viewing off. */
	public static ServerConfig failClosed() {
		ServerConfig d = ServerConfig.defaults();
		return new ServerConfig(false, d.createZones(), d.useGhost(), d.maxZoneChunks(), d.wholeZoneMaxChunks(),
				d.maxGhostViewers());
	}

	public static ServerConfig load(Path file) {
		ServerConfig defaults = ServerConfig.defaults();
		if (!Files.exists(file)) {
			try {
				if (file.getParent() != null) {
					Files.createDirectories(file.getParent());
				}
				Files.writeString(file, GSON.toJson(toJson(defaults)) + "\n");
			} catch (IOException e) {
				GhostCam.LOGGER.warn("Could not write default config {}: {}", file, e.toString());
			}
			return defaults;
		}
		try {
			JsonElement root = JsonParser.parseString(Files.readString(file));
			if (!root.isJsonObject()) {
				throw new IllegalArgumentException("the file must hold one JSON object");
			}
			JsonObject o = root.getAsJsonObject();
			return new ServerConfig(
					o.has("enabled") ? bool(o, "enabled") : defaults.enabled(),
					o.has("createZones") ? access(o, "createZones") : defaults.createZones(),
					o.has("useGhost") ? access(o, "useGhost") : defaults.useGhost(),
					o.has("maxZoneChunks") ? positiveInt(o, "maxZoneChunks") : defaults.maxZoneChunks(),
					o.has("wholeZoneMaxChunks") ? positiveInt(o, "wholeZoneMaxChunks") : defaults.wholeZoneMaxChunks(),
					o.has("maxGhostViewers") ? positiveInt(o, "maxGhostViewers") : defaults.maxGhostViewers());
		} catch (IOException | RuntimeException e) {
			GhostCam.LOGGER.warn("Config {} is invalid ({}); ghost viewing is OFF until it is fixed", file, e.getMessage());
			return failClosed();
		}
	}

	private static boolean bool(JsonObject o, String key) {
		if (o.get(key) instanceof JsonPrimitive p && p.isBoolean()) {
			return p.getAsBoolean();
		}
		throw new IllegalArgumentException(key + " must be true or false");
	}

	private static int positiveInt(JsonObject o, String key) {
		if (o.get(key) instanceof JsonPrimitive p && p.isNumber()) {
			try {
				int value = new BigDecimal(p.getAsString()).intValueExact();
				if (value > 0) {
					return value;
				}
			} catch (ArithmeticException | NumberFormatException e) {
				// fall through
			}
		}
		throw new IllegalArgumentException(key + " must be a whole number above 0");
	}

	private static Access access(JsonObject o, String key) {
		JsonElement e = o.get(key);
		if (e instanceof JsonPrimitive p && p.isString() && p.getAsString().equals("everyone")) {
			return new Access.Everyone();
		}
		if (e instanceof JsonArray arr) {
			var players = new HashSet<UUID>();
			for (JsonElement item : arr) {
				if (!(item instanceof JsonPrimitive p && p.isString())) {
					throw new IllegalArgumentException(key + " must list player UUIDs as strings");
				}
				try {
					players.add(UUID.fromString(p.getAsString()));
				} catch (IllegalArgumentException bad) {
					throw new IllegalArgumentException(key + " has a bad UUID: " + p.getAsString());
				}
			}
			return new Access.Listed(players);
		}
		throw new IllegalArgumentException(key + " must be \"everyone\" or a list of player UUIDs");
	}

	private static JsonObject toJson(ServerConfig c) {
		var o = new JsonObject();
		o.addProperty("enabled", c.enabled());
		o.add("createZones", toJson(c.createZones()));
		o.add("useGhost", toJson(c.useGhost()));
		o.addProperty("maxZoneChunks", c.maxZoneChunks());
		o.addProperty("wholeZoneMaxChunks", c.wholeZoneMaxChunks());
		o.addProperty("maxGhostViewers", c.maxGhostViewers());
		return o;
	}

	private static JsonElement toJson(Access a) {
		return switch (a) {
			case Access.Everyone e -> new JsonPrimitive("everyone");
			case Access.Listed l -> {
				var arr = new JsonArray();
				l.players().stream().map(UUID::toString).sorted().forEach(arr::add);
				yield arr;
			}
		};
	}
}
