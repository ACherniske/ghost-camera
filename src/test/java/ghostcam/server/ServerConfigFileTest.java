package ghostcam.server;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.Access;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServerConfigFileTest {
	@TempDir
	Path dir;

	@Test
	void missingFileWritesDefaults() throws IOException {
		Path file = dir.resolve("ghostcam-server.json");
		assertEquals(ServerConfig.defaults(), ServerConfigFile.load(file));
		assertTrue(Files.exists(file));
		assertTrue(Files.readString(file).contains("\n"), "pretty JSON");
		assertEquals(ServerConfig.defaults(), ServerConfigFile.load(file));
	}

	@Test
	void partialFileFillsDefaults() throws IOException {
		Path file = Files.writeString(dir.resolve("c.json"), "{\"maxGhostViewers\": 1}");
		var d = ServerConfig.defaults();
		assertEquals(new ServerConfig(d.enabled(), d.createZones(), d.useGhost(), d.maxZoneChunks(), d.wholeZoneMaxChunks(), 1),
				ServerConfigFile.load(file));
	}

	@Test
	void listedAccessParses() throws IOException {
		UUID a = UUID.fromString("00000000-0000-0000-0000-00000000000a");
		Path file = Files.writeString(dir.resolve("c.json"),
				"{\"enabled\": false, \"createZones\": [\"" + a + "\"], \"useGhost\": \"everyone\"}");
		ServerConfig cfg = ServerConfigFile.load(file);
		assertFalse(cfg.enabled());
		assertEquals(new Access.Listed(Set.of(a)), cfg.createZones());
		assertEquals(new Access.Everyone(), cfg.useGhost());
	}

	@Test
	void invalidJsonGivesDefaultsAndKeepsFile() throws IOException {
		String broken = "{\"maxGhostViewers\": 1,,";
		Path file = Files.writeString(dir.resolve("c.json"), broken);
		assertEquals(ServerConfigFile.failClosed(), ServerConfigFile.load(file));
		assertEquals(broken, Files.readString(file));
	}

	@Test
	void failClosedIsDefaultsWithGhostViewOff() {
		var d = ServerConfig.defaults();
		assertEquals(new ServerConfig(false, d.createZones(), d.useGhost(), d.maxZoneChunks(), d.wholeZoneMaxChunks(), d.maxGhostViewers()),
				ServerConfigFile.failClosed());
	}

	@Test
	void badValuesFailClosed() throws IOException {
		for (String json : java.util.List.of(
				"{\"enabled\": \"yes\"}",
				"{\"enabled\": \"true\"}",
				"{\"enabled\": null}",
				"{\"maxGhostViewers\": 0}",
				"{\"maxZoneChunks\": -5}",
				"{\"maxZoneChunks\": 1.5}",
				"{\"maxZoneChunks\": 1e20}",
				"{\"wholeZoneMaxChunks\": \"4096\"}",
				"{\"createZones\": \"Everyone\"}",
				"{\"useGhost\": [\"not-a-uuid\"]}",
				"{\"useGhost\": null}",
				"[]")) {
			Path file = Files.writeString(dir.resolve("c.json"), json);
			assertEquals(ServerConfigFile.failClosed(), ServerConfigFile.load(file), json);
		}
	}
}
