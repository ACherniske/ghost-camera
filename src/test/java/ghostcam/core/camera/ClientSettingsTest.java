package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.camera.ClientSettings.Panel;
import ghostcam.core.camera.ClientSettings.Part;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.director.Shot.Kind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClientSettingsTest {
	private static final ClientSettings OTHER = new ClientSettings(25, 3, 8, 0.5, 0.5, 0.2, 9, ClientSettings.Look.NOIR, ClientSettings.Pace.CALM, ClientSettings.Effects.BRIEF, ClientSettings.HeldMap.LOWER_LEFT,
			new ClientSettings.Markers(ClientSettings.ZonesShown.ALWAYS, 64), EnumSet.complementOf(EnumSet.copyOf(ClientSettings.DEFAULTS.on())), Set.of(Kind.HUNTER, Kind.TOP), Map.of(Part.CHESTS, Panel.SIMPLE, Part.POPUPS, Panel.PARCHMENT, Part.DEATH_CARD, Panel.SIMPLE, Part.MAP, Panel.INVENTORY), ClientSettings.TimerLook.BOSS_BAR, ClientSettings.SignWood.PALE_OAK);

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
		assertEquals(ClientSettings.DEFAULTS, loaded.settings());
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
		assertEquals(ClientSettings.DEFAULTS.withFollowDistance(9), read("{\"followDistance\": 9}"));
		assertTrue(ClientSettings.load(file).problem().isEmpty());
	}

	@Test
	void valuesOutOfRangeAreClamped() throws IOException {
		assertEquals(ClientSettings.DEFAULTS.withStartSpeed(100).with(Toggle.GLIDE, true).withGlideSeconds(10).withFollowDistance(32).withSmoothing(3),
				read("{\"startSpeed\":1e9,\"glide\":true,\"glideSeconds\":99,\"followDistance\":99,\"smoothing\":99}"));
		assertTrue(ClientSettings.load(file).problem().isEmpty());
		assertEquals(ClientSettings.DEFAULTS.withStartSpeed(1).withGlideSeconds(0.5).withFollowDistance(2).withSmoothing(0),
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
		assertEquals(ClientSettings.HeldMap.UPPER_LEFT, read("{\"heldMap\": \"upper_left\"}").heldMap());
		assertEquals(ClientSettings.DEFAULTS, read("{\"heldMap\": \"middle\"}"));
		assertTrue(ClientSettings.load(file).problem().orElseThrow().contains("heldMap must be off, upper_left"));
	}

	@Test
	void quietPopupsAndMinecraftsOwnLookAtFirst() {
		var first = ClientSettings.DEFAULTS;
		assertEquals(EnumSet.of(Toggle.GLIDE, Toggle.CAMERA_TEXTS, Toggle.CINEMA_BARS, Toggle.FOLLOW_ACTION, Toggle.OPPONENT, Toggle.RARE_FINDS, Toggle.BIG_KILLS, Toggle.TOOLS, Toggle.ADVANCEMENTS), EnumSet.complementOf(EnumSet.copyOf(first.on())));
		assertEquals(3, first.heartsSeconds());
		assertEquals(ClientSettings.Effects.BRIEF, first.effects());
		assertEquals(ClientSettings.HeldMap.UPPER_LEFT, first.heldMap());
		for (Part part : Part.values()) {
			assertEquals(part == Part.MAP ? Panel.PARCHMENT : Panel.INVENTORY, first.style(part), part.name());
		}
		assertEquals(Set.of(), first.shotsOff());
	}

	@Test
	void unknownPanelIsAProblem() throws IOException {
		assertEquals(Panel.INVENTORY, read("{\"panel\": \"inventory\"}").style(Part.CHESTS));
		assertEquals(ClientSettings.DEFAULTS, read("{\"panel\": \"wood\"}"));
		assertTrue(ClientSettings.load(file).problem().orElseThrow().contains("panel must be parchment, inventory or simple"));
	}

	/** What was one switch and is two now stays off. */
	@Test
	void olderFilesKeepTheirMeaning() throws IOException {
		var old = read("{\"moments\": false, \"pickups\": false, \"effects\": false, \"panel\": \"simple\"}");
		for (Toggle off : List.of(Toggle.TOOLS, Toggle.TOTEM, Toggle.PICKUPS, Toggle.RARE_FINDS)) {
			assertFalse(old.on(off), off.name());
		}
		assertEquals(ClientSettings.Effects.OFF, old.effects());
		assertEquals(Optional.of(Panel.SIMPLE), old.style());
		assertEquals(ClientSettings.Effects.ALWAYS, read("{\"effects\": true}").effects());
		assertTrue(read("{\"pickups\": false, \"rareFinds\": true}").on(Toggle.RARE_FINDS));
	}

	/** The timer was drawn like the panels. */
	@Test
	void timerOfAnOlderFileIsASign() throws IOException {
		for (String panel : List.of("parchment", "Inventory", "simple")) {
			assertEquals(ClientSettings.TimerLook.SIGN, read("{\"timerStyle\": \"" + panel + "\"}").timerLook());
			assertEquals(Optional.empty(), ClientSettings.load(file).problem());
		}
		assertEquals(ClientSettings.TimerLook.BOSS_BAR, read("{\"timerStyle\": \"boss_bar\"}").timerLook());
		assertEquals(ClientSettings.DEFAULTS, read("{\"timerStyle\": \"wood\"}"));
		assertTrue(ClientSettings.load(file).problem().orElseThrow().contains("timerStyle must be sign"));
	}

	@Test
	void signHasAWood() throws IOException {
		assertEquals(ClientSettings.SignWood.MANGROVE, ClientSettings.DEFAULTS.timerWood());
		assertEquals(ClientSettings.SignWood.DARK_OAK, read("{\"timerWood\": \"dark_oak\"}").timerWood());
		assertEquals(ClientSettings.DEFAULTS, read("{\"timerWood\": \"stone\"}"));
		assertTrue(ClientSettings.load(file).problem().orElseThrow().contains("timerWood must be a wood"));
	}

	@Test
	void styleOfTheRestLeavesTheTimer() {
		assertEquals(ClientSettings.TimerLook.SCULK, ClientSettings.DEFAULTS.withTimerLook(ClientSettings.TimerLook.SCULK).withStyle(Panel.SIMPLE).timerLook());
	}

	@Test
	void styleIsOneOnlyIfAllAreTheSame() {
		var mixed = ClientSettings.DEFAULTS.withStyle(Part.DEATH_CARD, Panel.SIMPLE);
		assertEquals(Optional.of(Panel.PARCHMENT), ClientSettings.DEFAULTS.withStyle(Panel.PARCHMENT).style());
		assertEquals(Optional.empty(), mixed.style());
		assertEquals(Panel.SIMPLE, mixed.style(Part.DEATH_CARD));
		assertEquals(Panel.INVENTORY, mixed.style(Part.POPUPS));
		assertEquals(Optional.of(Panel.INVENTORY), mixed.withStyle(Panel.INVENTORY).style());
	}

	@Test
	void chaseIsAlwaysThere() throws IOException {
		assertTrue(ClientSettings.DEFAULTS.withShot(Kind.CHASE, false).shot(Kind.CHASE));
		assertFalse(ClientSettings.DEFAULTS.withShot(Kind.TOP, false).shot(Kind.TOP));
		assertEquals(ClientSettings.DEFAULTS, ClientSettings.DEFAULTS.withShot(Kind.TOP, false).withShot(Kind.TOP, true));
		assertEquals(Set.of(Kind.HUNTER), read("{\"shotsOff\": [\"hunter\", \"chase\"]}").shotsOff());
		read("{\"shotsOff\": [\"selfie\"]}");
		assertTrue(ClientSettings.load(file).problem().orElseThrow().contains("selfie"));
	}

	@Test
	void markersAreKept() throws IOException {
		var markers = ClientSettings.DEFAULTS.markers();
		assertEquals(ClientSettings.ZonesShown.EDITING, markers.zones());
		var other = ClientSettings.DEFAULTS.withMarkers(markers.withZones(ClientSettings.ZonesShown.ALWAYS).withDistance(40));
		assertEquals(other, ClientSettings.parse(other.text()));
		assertEquals(ClientSettings.MAX_MARKER_DISTANCE, read("{\"markerDistance\": 9999}").markers().distance());
		assertTrue(read("{\"showCameras\": true}").on(Toggle.SHOW_CAMERAS));
	}

	@Test
	void nothingIsShownWithoutPlayerInfo() {
		assertTrue(ClientSettings.DEFAULTS.shows(Toggle.HEARTS));
		assertFalse(ClientSettings.DEFAULTS.with(Toggle.PLAYER_INFO, false).shows(Toggle.HEARTS));
		assertFalse(ClientSettings.DEFAULTS.with(Toggle.HEARTS, false).shows(Toggle.HEARTS));
	}

	@Test
	void exportedTextCanBeImported() {
		assertEquals(OTHER, ClientSettings.parse(OTHER.text()));
		for (String wrong : List.of("", "hello", "{}", "[1]", "{\"name\": 3}", "{\"startSpeed\": 20", "null")) {
			assertEquals("no settings", assertThrows(IllegalArgumentException.class, () -> ClientSettings.parse(wrong), wrong).getMessage());
		}
		assertEquals("glide must be true or false", assertThrows(IllegalArgumentException.class, () -> ClientSettings.parse("{\"glide\": 3}")).getMessage());
	}
}
