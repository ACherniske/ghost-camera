package ghostcam.server;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.Area;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneJson;
import ghostcam.core.zone.ZoneOverlapException;
import ghostcam.core.zone.ZoneSettings;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ZoneStoreTest {
	private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");

	private static Zone zone(String id, String dim, Box3i box, int cameras) {
		var cams = new ArrayList<Camera>();
		var ids = new ArrayList<String>();
		for (int i = 0; i < cameras; i++) {
			cams.add(new Camera("c" + i, "Camera number " + i + " looking at the town square", new Pos(i + 0.5, 64, -i - 0.25),
					i, -12.5f, 70.0, CameraKind.FIXED));
			ids.add("c" + i);
		}
		var areas = cameras == 0 ? List.<Area>of() : List.of(new Area("square", "Graywick Town Square", List.of(box), ids));
		return new Zone(id, id + " name", dim, List.of(box), Set.of(A), new Access.Everyone(), areas, cams, ZoneSettings.defaults());
	}

	private static Tag encode(ZoneStore store) {
		return ZoneStore.TYPE.codec().encodeStart(NbtOps.INSTANCE, store).getOrThrow();
	}

	private static ZoneStore decode(Tag tag) {
		return ZoneStore.TYPE.codec().parse(NbtOps.INSTANCE, tag).getOrThrow();
	}

	private static Tag bytes(String json) {
		return new ByteArrayTag(json.getBytes(StandardCharsets.UTF_8));
	}

	@Test
	void codecRoundTripsZones() throws ZoneOverlapException {
		var z1 = zone("do3", "minecraft:overworld", Box3i.of(-20, 0, -20, 20, 100, 20), 1);
		var z2 = new Zone("arena", "arena", "minecraft:the_nether", List.of(Box3i.of(0, 0, 0, 5, 5, 5)), Set.of(A),
				new Access.Listed(Set.of(A)), List.of(), List.of(), ZoneSettings.defaults());
		var store = new ZoneStore();
		store.registry().put(z1);
		store.registry().put(z2);

		assertEquals(List.of(z1, z2), decode(encode(store)).registry().all());
		//? if >=26
		assertEquals("ghostcam:zones", ZoneStore.TYPE.id().toString());
	}

	@Test
	void storeLargerThan64KiBSurvivesNbtWriteAndRead() throws Exception {
		var store = new ZoneStore();
		for (int i = 0; i < 20; i++) {
			store.registry().put(zone("z" + i, "minecraft:overworld", Box3i.of(i * 100, 0, 0, i * 100 + 50, 100, 50), 40));
		}
		String compact = com.google.gson.JsonParser.parseString(ZoneJson.toJson(store.registry().all())).toString();
		assertTrue(compact.getBytes(StandardCharsets.UTF_8).length > 65_535, "test data must exceed the 64 KiB string limit");
		var root = new CompoundTag();
		root.put("data", encode(store));
		var out = new ByteArrayOutputStream();
		NbtIo.write(root, new DataOutputStream(out));

		CompoundTag read = NbtIo.read(new DataInputStream(new ByteArrayInputStream(out.toByteArray())));
		assertEquals(store.registry().all(), decode(read.get("data")).registry().all());
	}

	@Test
	void overlappingZoneIsSkippedAndReported() {
		var a = zone("a", "minecraft:overworld", Box3i.of(0, 0, 0, 10, 10, 10), 0);
		var b = zone("b", "minecraft:overworld", Box3i.of(5, 5, 5, 20, 20, 20), 0);
		var c = zone("c", "minecraft:overworld", Box3i.of(100, 0, 100, 110, 10, 110), 0);
		ZoneStore store = decode(bytes(ZoneJson.toJson(List.of(a, b, c))));
		assertEquals(List.of(a, c), store.registry().all());
		assertEquals(1, store.loadProblems().size());
		assertTrue(store.loadProblems().get(0).contains("b"), store.loadProblems().get(0));
	}

	@Test
	void malformedZoneIsSkippedAndReported() {
		var a = zone("a", "minecraft:overworld", Box3i.of(0, 0, 0, 10, 10, 10), 0);
		String json = ZoneJson.toJson(List.of(a)).replaceFirst("\"zones\": \\[", "\"zones\": [{\"id\": \"broken\"},");
		ZoneStore store = decode(bytes(json));
		assertEquals(List.of(a), store.registry().all());
		assertEquals(1, store.loadProblems().size());
	}

	@Test
	void unreadableFileIsAnError() {
		assertTrue(ZoneStore.TYPE.codec().parse(NbtOps.INSTANCE, bytes("{\"version\": 99, \"zones\": []}")).isError());
		assertTrue(ZoneStore.TYPE.codec().parse(NbtOps.INSTANCE, bytes("not json")).isError());
	}

	@Test
	void backUpCopiesFileNextToIt(@TempDir Path dir) throws IOException {
		Path file = Files.writeString(dir.resolve("zones.dat"), "old zones");
		Path copy = ZoneStore.backUp(file, Instant.parse("2026-12-13T16:05:09Z"));
		assertEquals(dir.resolve("zones.dat.broken-20261213-160509"), copy);
		assertEquals("old zones", Files.readString(copy));
		assertEquals("old zones", Files.readString(file));
	}

	private static final Instant NOW = Instant.parse("2026-12-13T16:05:09Z");

	@Test
	void resolveBacksUpUnreadableFileAndStartsEmpty(@TempDir Path dir) throws IOException {
		Path file = Files.writeString(dir.resolve("zones.dat"), "garbage");
		var fresh = new ZoneStore();
		assertSame(fresh, ZoneStore.resolve(() -> null, () -> fresh, file, NOW));
		assertEquals("garbage", Files.readString(dir.resolve("zones.dat.broken-20261213-160509")));
	}

	@Test
	void resolveBacksUpWhenZonesWereSkipped(@TempDir Path dir) throws IOException {
		var a = zone("a", "minecraft:overworld", Box3i.of(0, 0, 0, 10, 10, 10), 0);
		var b = zone("b", "minecraft:overworld", Box3i.of(5, 5, 5, 20, 20, 20), 0);
		Path file = Files.writeString(dir.resolve("zones.dat"), "original");
		ZoneStore loaded = decode(bytes(ZoneJson.toJson(List.of(a, b))));
		assertSame(loaded, ZoneStore.resolve(() -> loaded, () -> fail("must not create"), file, NOW));
		assertTrue(Files.exists(dir.resolve("zones.dat.broken-20261213-160509")));
		assertTrue(loaded.loadProblems().isEmpty(), "problems are reported once");
	}

	@Test
	void resolveLeavesCleanLoadAlone(@TempDir Path dir) throws IOException {
		Path file = Files.writeString(dir.resolve("zones.dat"), "fine");
		var clean = new ZoneStore();
		assertSame(clean, ZoneStore.resolve(() -> clean, () -> fail("must not create"), file, NOW));
		try (var files = Files.list(dir)) {
			assertEquals(1, files.count());
		}
	}
}
