package ghostcam.server;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import ghostcam.GhostCam;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneJson;
import ghostcam.core.zone.ZoneOverlapException;
import ghostcam.core.zone.ZoneRegistry;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;

/**
 * All zones, saved in the world's server-wide data folder (world/data/ghostcam/zones.dat, or world/data/ghostcam_zones.dat before 26.1) as compact
 * ZoneJson text in a byte array (an NBT string tag cannot hold more than 64 KiB). Callers setDirty()
 * after every edit.
 *
 * <p>Zones are never lost silently: a zone that fails to load is skipped and logged, and whenever the
 * file could not be loaded in full, it is copied to zones.dat.broken-&lt;time&gt; before the next save
 * can overwrite it.
 */
public class ZoneStore extends SavedData {
	private static final Codec<ZoneStore> CODEC = Codec.BYTE_BUFFER.comapFlatMap(ZoneStore::fromBytes, ZoneStore::toBytes);

	/** No data fixer (null is allowed by Fabric API): ZoneJson carries its own version. */
	public static final SavedDataType<ZoneStore> TYPE = new SavedDataType<>(
			//? if >=26 {
			Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "zones"),
			//?} else
			//"ghostcam_zones",
			ZoneStore::new, CODEC, null);

	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

	private final ZoneRegistry registry = new ZoneRegistry();
	private List<String> loadProblems = List.of();

	public static ZoneStore get(MinecraftServer server) {
		var storage = server.getDataStorage();
		//? if >=26 {
		Path file = server.getWorldPath(LevelResource.DATA).resolve(GhostCam.MOD_ID).resolve("zones.dat");
		//?} else
		//Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("ghostcam_zones.dat");
		return resolve(() -> storage.get(TYPE), () -> storage.computeIfAbsent(TYPE), file, Instant.now());
	}

	/**
	 * Picks the store to use and keeps a copy of zones.dat whenever it was not loaded in full: read is
	 * null when the file is missing or unreadable, create makes (and registers) an empty store.
	 */
	static ZoneStore resolve(Supplier<ZoneStore> read, Supplier<ZoneStore> create, Path file, Instant now) {
		ZoneStore store = read.get();
		if (store == null) {
			if (Files.exists(file)) {
				GhostCam.LOGGER.error("Could not read {}; starting with no zones. The old file is kept as {}", file,
						backUpOrLog(file, now));
			}
			return create.get();
		}
		if (!store.loadProblems.isEmpty()) {
			store.loadProblems.forEach(p -> GhostCam.LOGGER.error("Zone load problem: {}", p));
			GhostCam.LOGGER.error("Some zones were skipped; the full old file is kept as {}", backUpOrLog(file, now));
			store.loadProblems = List.of();
		}
		return store;
	}

	public ZoneRegistry registry() {
		return registry;
	}

	/** Why zones were skipped while loading; empty when everything loaded. */
	public List<String> loadProblems() {
		return loadProblems;
	}

	/** Copies file to file.broken-&lt;UTC time&gt; next to it and returns the copy's path. */
	static Path backUp(Path file, Instant now) throws IOException {
		Path copy = file.resolveSibling(file.getFileName() + ".broken-" + STAMP.format(now));
		return Files.copy(file, copy);
	}

	private static Object backUpOrLog(Path file, Instant now) {
		try {
			return backUp(file, now);
		} catch (IOException e) {
			return "(backup failed: " + e + ")";
		}
	}

	private static ByteBuffer toBytes(ZoneStore store) {
		String compact = JsonParser.parseString(ZoneJson.toJson(store.registry.all())).toString();
		return ByteBuffer.wrap(compact.getBytes(StandardCharsets.UTF_8));
	}

	private static DataResult<ZoneStore> fromBytes(ByteBuffer bytes) {
		try {
			var parsed = ZoneJson.fromJsonSkippingBad(StandardCharsets.UTF_8.decode(bytes.duplicate()).toString());
			var store = new ZoneStore();
			var problems = new ArrayList<>(parsed.problems());
			for (Zone zone : parsed.zones()) {
				try {
					store.registry.put(zone);
				} catch (ZoneOverlapException e) {
					problems.add("zone " + zone.id() + " skipped: overlaps " + e.otherZoneId());
				}
			}
			store.loadProblems = List.copyOf(problems);
			return DataResult.success(store);
		} catch (RuntimeException e) {
			return DataResult.error(() -> "unreadable ghostcam zones: " + e);
		}
	}
}
