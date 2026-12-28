package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClientSettingsTest {
	private static final ClientSettings OTHER = new ClientSettings(25, true, 3, 8, 0.5, false, 0.5, false, true, ClientSettings.Look.NOIR, 0.2, true, ClientSettings.Panel.SIMPLE,
			new ClientSettings.Info(false, false, false, false, false, false, false, true, false, false, ClientSettings.HeldMap.LOWER_LEFT));

	@TempDir
	private Path folder;
	private Path file;

	@BeforeEach
	void setUp() {
		file = folder.resolve("config").resolve("ghostcam-client.json");
	}

	private ClientSettings read(String text) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
		return ClientSettings.load(file).settings();
	}

	private List<String> files() throws IOException {
		try (Stream<Path> files = Files.list(file.getParent())) {
			return files.map(f -> f.getFileName().toString()).sorted().toList();
		}
	}

	@Test
	void missingFileGivesDefaults() {
		var loaded = ClientSettings.load(file);
		assertEquals(new ClientSettings(10, false, 1.5, 5, 1.0, true, 1, true, false, ClientSettings.Look.NATURAL, 0.7, false, ClientSettings.Panel.PARCHMENT, ClientSettings.Info.DEFAULTS), loaded.settings());
		assertTrue(loaded.problem().isEmpty());
		assertTrue(loaded.mayReplace());
	}

	@Test
	void savedSettingsComeBack() throws IOException {
		OTHER.save(file);
		var loaded = ClientSettings.load(file);
		assertEquals(OTHER, loaded.settings());
		assertTrue(loaded.problem().isEmpty());
		assertEquals(List.of("ghostcam-client.json"), files());
	}

	@Test
	void leftOutValuesAreDefaults() throws IOException {
		assertEquals(new ClientSettings(10, false, 1.5, 9, 1, true, 1, true, false, ClientSettings.Look.NATURAL, 0.7, false, ClientSettings.Panel.PARCHMENT, ClientSettings.Info.DEFAULTS), read("{\"followDistance\": 9}"));
		assertTrue(ClientSettings.load(file).problem().isEmpty());
	}

	@Test
	void valuesOutOfRangeAreClamped() throws IOException {
		assertEquals(new ClientSettings(100, true, 10, 32, 3, true, 1, true, false, ClientSettings.Look.NATURAL, 0.7, false, ClientSettings.Panel.PARCHMENT, ClientSettings.Info.DEFAULTS),
				read("{\"startSpeed\":1e9,\"glide\":true,\"glideSeconds\":99,\"followDistance\":99,\"smoothing\":99}"));
		assertTrue(ClientSettings.load(file).problem().isEmpty());
		assertEquals(new ClientSettings(1, false, 0.5, 2, 0, true, 1, true, false, ClientSettings.Look.NATURAL, 0.7, false, ClientSettings.Panel.PARCHMENT, ClientSettings.Info.DEFAULTS),
				read("{\"startSpeed\":-1,\"glide\":false,\"glideSeconds\":0,\"followDistance\":0,\"smoothing\":-1}"));
	}

	@Test
	void brokenFileIsBackedUp() throws IOException {
		for (String broken : List.of("{\"startSpeed\": 20,", "[]", "", "{\"startSpeed\":20,\"glide\":\"yes\"}", "{\"smoothing\":\"2\"}",
				"{\"startSpeed\":NaN}", "{\"glideSeconds\":null}")) {
			assertEquals(ClientSettings.DEFAULTS, read(broken), broken);
			var loaded = ClientSettings.load(file);
			assertTrue(loaded.mayReplace());
			assertTrue(loaded.problem().orElseThrow().contains("ghostcam-client.json.broken"), loaded.problem().get());
			assertEquals(List.of("ghostcam-client.json", "ghostcam-client.json.broken"), files());
			assertEquals(broken, Files.readString(file.resolveSibling("ghostcam-client.json.broken")));
			Files.delete(file.resolveSibling("ghostcam-client.json.broken"));
		}
	}

	@Test
	void whatCannotBeCopiedMayNotBeReplaced() throws IOException {
		Files.createDirectories(file);
		var loaded = ClientSettings.load(file);
		assertEquals(ClientSettings.DEFAULTS, loaded.settings());
		assertFalse(loaded.mayReplace());
		assertTrue(loaded.problem().isPresent());
	}

	@Test
	void brighteningIsBetweenNothingAndAll() throws IOException {
		assertEquals(1, read("{\"brightenDark\": 7}").brightenDark());
		assertEquals(0, read("{\"brightenDark\": -1}").brightenDark());
	}

	@Test
	void mapPositionIsRead() throws IOException {
		assertEquals(ClientSettings.HeldMap.UPPER_LEFT, read("{\"heldMap\": \"upper_left\"}").info().heldMap());
		assertEquals(ClientSettings.DEFAULTS, read("{\"heldMap\": \"middle\"}"));
		assertTrue(ClientSettings.load(file).problem().orElseThrow().contains("heldMap must be off, upper_left"));
	}

	@Test
	void opponentIsOffUntilWanted() {
		assertEquals(new ClientSettings.Info(true, true, true, true, true, true, true, false, true, true, ClientSettings.HeldMap.OFF), ClientSettings.DEFAULTS.info());
	}

	@Test
	void unknownPanelIsAProblem() throws IOException {
		assertEquals(ClientSettings.Panel.INVENTORY, read("{\"panel\": \"inventory\"}").panel());
		assertEquals(ClientSettings.DEFAULTS, read("{\"panel\": \"wood\"}"));
		assertTrue(ClientSettings.load(file).problem().orElseThrow().contains("panel must be parchment, inventory or simple"));
	}
}
