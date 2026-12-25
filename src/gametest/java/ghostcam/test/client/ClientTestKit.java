package ghostcam.test.client;

import ghostcam.client.camera.SettingsFile;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs named checks in a real client and reports every failure, not only the first. */
final class ClientTestKit {
	private static final Logger LOGGER = LoggerFactory.getLogger("ghostcam-client-test");

	private final List<String> failed = new ArrayList<>();
	private int run;

	/** Opens a flat single-player world, and closes it afterwards. */
	static void inWorld(ClientGameTestContext context, Consumer<TestSingleplayerContext> body) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			body.accept(world);
		}
	}

	/** {@code after} always runs, so one failed test does not disturb the next. */
	void test(String name, Runnable body, Runnable after) {
		run++;
		try {
			body.run();
			LOGGER.info("PASSED {}", name);
		} catch (AssertionError | RuntimeException e) {
			failed.add(name);
			LOGGER.error("FAILED {}: {}", name, e.toString(), e);
		} finally {
			after.run();
		}
	}

	void finish() {
		if (!failed.isEmpty()) {
			throw new AssertionError(failed.size() + " of " + run + " client tests failed: " + String.join(", ", failed));
		}
		LOGGER.info("All {} client tests passed", run);
	}

	/** Whether saved cameras are glided to. */
	static void glide(boolean on) {
		var file = SettingsFile.get();
		file.set(file.settings().withGlide(on));
	}

	static void check(boolean ok, String expected) {
		if (!ok) {
			throw new AssertionError("expected: " + expected);
		}
	}
}
