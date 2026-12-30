package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.camera.SavedCameras.Saved;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.ZoneInfo;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SavedCamerasTest {
	private static final String OVERWORLD = "minecraft:overworld";
	private static final CameraPose POSE = new CameraPose(new Pos(1.25, 64.5, -1e6), 370.5f, -12.5f);

	@TempDir
	Path folder;

	private Path file() {
		return folder.resolve("cameras").resolve("server.json");
	}

	private static Saved add(SavedCameras cameras, String name) {
		return cameras.add(name, OVERWORLD, POSE, null, CameraKind.FIXED).orElseThrow();
	}

	private SavedCameras loadClean() {
		var loaded = SavedCameras.load(file());
		assertEquals(Optional.empty(), loaded.problem());
		return loaded.cameras();
	}

	private SavedCameras.Loaded loadText(String text) throws IOException {
		Files.createDirectories(file().getParent());
		Files.writeString(file(), text);
		return SavedCameras.load(file());
	}

	private List<String> files() throws IOException {
		try (Stream<Path> files = Files.list(file().getParent())) {
			return files.map(f -> f.getFileName().toString()).sorted().toList();
		}
	}

	private static List<Integer> numbers(SavedCameras cameras) {
		return cameras.all().stream().map(Saved::number).toList();
	}

	private static String camera(int number, String x) {
		return "{\"number\":" + number + ",\"dimension\":\"minecraft:overworld\",\"id\":\"" + number + "\",\"name\":\"n\",\"x\":" + x
				+ ",\"y\":64,\"z\":0,\"yaw\":0,\"pitch\":0,\"kind\":\"FIXED\"}";
	}

	private static String fileOf(String... cameras) {
		return "{\"version\":1,\"cameras\":[" + String.join(",", cameras) + "]}";
	}

	@Test
	void roundTrips() throws IOException {
		var cameras = new SavedCameras();
		cameras.add("Türm \"1\"", OVERWORLD, POSE, 42.5, CameraKind.FIXED);
		cameras.add("Hell", "minecraft:the_nether", new CameraPose(new Pos(0, 0, 0), 0, 0), null, CameraKind.LOOK_AT_TARGET);
		cameras.save(file());
		assertEquals(2, cameras.all().size());
		assertEquals(cameras.all(), loadClean().all());
		Saved first = cameras.get(1).orElseThrow();
		assertEquals(OVERWORLD, first.dimension());
		assertEquals("Türm \"1\"", first.camera().name());
		assertEquals(POSE.pos(), first.camera().pos());
		assertEquals(POSE.yaw(), first.camera().yaw());
		assertEquals(POSE.pitch(), first.camera().pitch());
		assertEquals(42.5, first.camera().fov());
	}

	@Test
	void savingReplacesTheFileAndLeavesNoOther() throws IOException {
		var cameras = new SavedCameras();
		add(cameras, "a");
		cameras.save(file());
		cameras.remove(1);
		cameras.save(file());
		assertEquals(List.of(), loadClean().all());
		assertEquals(List.of("server.json"), files());
	}

	@Test
	void missingFileIsEmpty() {
		assertEquals(List.of(), loadClean().all());
		assertFalse(Files.exists(file().getParent()), "looking makes nothing");
	}

	@Test
	void brokenFileIsBackedUp() throws IOException {
		for (String text : List.of("{\"version\":1,\"cam", "", "[]", "{\"version\":2,\"cameras\":[]}")) {
			var loaded = loadText(text);
			assertEquals(List.of(), loaded.cameras().all());
			assertTrue(loaded.problem().orElseThrow().contains("server.json.broken"), "names the copy, was " + loaded.problem());
			Path copy = file().resolveSibling("server.json.broken");
			assertEquals(text, Files.readString(copy));
			add(loaded.cameras(), "new");
			loaded.cameras().save(file());
			assertEquals(text, Files.readString(copy));
			Files.delete(copy);
		}
	}

	@Test
	void olderBackupIsKept() throws IOException {
		loadText("first");
		loadText("second");
		loadText("second");
		assertEquals(List.of("server.json", "server.json.broken", "server.json.broken2"), files());
		assertEquals("first", Files.readString(file().resolveSibling("server.json.broken")));
		assertEquals("second", Files.readString(file().resolveSibling("server.json.broken2")));
	}

	/** A folder where the copy should go makes copying fail. */
	@Test
	void withoutABackupNothingIsWritten() throws IOException {
		Files.createDirectories(file().resolveSibling("server.json.broken"));
		var loaded = loadText("precious");
		assertTrue(loaded.problem().isPresent());
		add(loaded.cameras(), "a");
		assertThrows(IOException.class, () -> loaded.cameras().save(file()));
		assertEquals("precious", Files.readString(file()));
	}

	@Test
	void oneBadCameraKeepsTheOthers() throws IOException {
		String text = fileOf(camera(1, "1"), camera(2, "\"NaN\""), "7", camera(0, "1"), camera(10, "1"), camera(3, "3"), camera(3, "4"),
				camera(4, "4").replace("FIXED", "SPINNING"), camera(5, "5").replace("\"kind\"", "\"fov\":0,\"kind\""));
		var loaded = loadText(text);
		assertEquals(List.of(1, 3), numbers(loaded.cameras()));
		assertEquals(3, loaded.cameras().get(3).orElseThrow().camera().pos().x());
		assertTrue(loaded.problem().isPresent());
		assertEquals(text, Files.readString(file().resolveSibling("server.json.broken")));
	}

	@Test
	void lowestFreeNumberIsUsed() {
		var cameras = new SavedCameras();
		assertEquals(Optional.of(1), cameras.freeNumber());
		for (int i = 1; i <= 4; i++) {
			assertEquals(i, add(cameras, "c" + i).number());
		}
		cameras.remove(3);
		cameras.remove(2);
		assertEquals(Optional.of(2), cameras.freeNumber());
		assertEquals(2, add(cameras, "new").number());
		assertEquals("new", cameras.get(2).orElseThrow().camera().name());
		assertEquals(Optional.empty(), cameras.get(3));
		assertEquals(List.of(1, 2, 4), numbers(cameras));
	}

	@Test
	void tenthIsRefused() {
		var cameras = new SavedCameras();
		for (int i = 1; i <= 9; i++) {
			add(cameras, "c" + i);
		}
		assertEquals(Optional.empty(), cameras.freeNumber());
		assertEquals(Optional.empty(), cameras.add("c10", OVERWORLD, POSE, null, CameraKind.FIXED));
		assertEquals(9, cameras.all().size());
	}

	@Test
	void renameChangesOnlyTheName() {
		var cameras = new SavedCameras();
		Saved before = cameras.add("old", OVERWORLD, POSE, 50.0, CameraKind.LOOK_AT_TARGET).orElseThrow();
		cameras.rename(1, "new");
		cameras.rename(5, "nobody");
		Saved after = cameras.get(1).orElseThrow();
		assertEquals("new", after.camera().name());
		assertEquals(before.camera().pos(), after.camera().pos());
		assertEquals(before.camera().yaw(), after.camera().yaw());
		assertEquals(before.camera().fov(), after.camera().fov());
		assertEquals(before.camera().kind(), after.camera().kind());
		assertEquals(List.of(1), numbers(cameras));
	}

	@Test
	void replacingKeepsNumberAndName() {
		var cameras = new SavedCameras();
		add(cameras, "a");
		add(cameras, "b");
		var pose = new CameraPose(new Pos(1, 2, 3), 4, 5);
		cameras.replace(2, "minecraft:the_nether", pose, 50.0, CameraKind.LOOK_AT_TARGET);
		cameras.replace(7, OVERWORLD, pose, null, CameraKind.FIXED);
		assertEquals(List.of(1, 2), numbers(cameras));
		assertEquals(POSE.pos(), cameras.get(1).orElseThrow().camera().pos());
		var changed = cameras.get(2).orElseThrow();
		assertEquals("minecraft:the_nether", changed.dimension());
		assertEquals("b", changed.camera().name());
		assertEquals(pose.pos(), changed.camera().pos());
		assertEquals(50.0, changed.camera().fov());
		assertEquals(CameraKind.LOOK_AT_TARGET, changed.camera().kind());
	}

	@Test
	void movingToAUsedNumberSwaps() {
		var cameras = new SavedCameras();
		add(cameras, "a");
		add(cameras, "b");
		cameras.move(1, 2);
		assertEquals("b", cameras.get(1).orElseThrow().camera().name());
		assertEquals("a", cameras.get(2).orElseThrow().camera().name());
		assertEquals(2, cameras.get(2).orElseThrow().number());
		cameras.move(2, 9);
		assertEquals(List.of(1, 9), numbers(cameras));
		cameras.move(1, 10);
		cameras.move(5, 6);
		assertEquals(List.of(1, 9), numbers(cameras));
	}

	@Test
	void firstInAZoneHasTheLowestNumber() {
		var cameras = new SavedCameras();
		var in = new CameraPose(new Pos(5, 5, 5), 0, 0);
		cameras.add("outside", OVERWORLD, new CameraPose(new Pos(50, 5, 5), 0, 0), null, CameraKind.FIXED);
		cameras.add("nether", "minecraft:the_nether", in, null, CameraKind.FIXED);
		cameras.add("inside", OVERWORLD, in, null, CameraKind.FIXED);
		cameras.add("inside too", OVERWORLD, in, null, CameraKind.FIXED);
		var box = new Box3i(0, 0, 0, 9, 9, 9);
		assertEquals(3, cameras.firstIn(new ZoneInfo("z", "z", OVERWORLD, List.of(box))).orElseThrow().number());
		assertEquals(Optional.empty(), cameras.firstIn(new ZoneInfo("z", "z", "minecraft:the_end", List.of(box))));
	}

	@Test
	void similarServerNamesGetDifferentFiles() {
		String name = SavedCameras.fileName("Play.Example.com:25565");
		assertTrue(name.matches("play\\.example\\.com_25565-[0-9a-f]{8}\\.json"), "was " + name);
		assertEquals(name, SavedCameras.fileName("play.example.COM:25565"));
		assertNotEquals(SavedCameras.fileName("my world"), SavedCameras.fileName("my_world"));
		assertTrue(SavedCameras.fileName("../..\\é").matches("[a-z0-9._-]+\\.json"));
		assertTrue(SavedCameras.fileName("x".repeat(400)).length() <= 100, "a file system takes it");
	}
}
