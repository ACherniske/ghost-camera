package ghostcam.test.client;

import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.SettingsFile;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.locale.Language;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs named checks in a real client and reports every failure, not only the first. */
final class ClientTestKit {
	private static final Logger LOGGER = LoggerFactory.getLogger("ghostcam-client-test");

	/** All there is to say about a player, on parchment: what is tested must not hang on what is on at first. */
	static final ClientSettings EVERYTHING = ClientSettings.DEFAULTS.withHeartsSeconds(4).withEffects(ClientSettings.Effects.ALWAYS).withHeldMap(ClientSettings.HeldMap.OFF).withStyle(ClientSettings.Panel.PARCHMENT)
			.withTimerWood(ClientSettings.SignWood.WARPED).with(Toggle.RARE_FINDS, true).with(Toggle.BIG_KILLS, true).with(Toggle.TOOLS, true).with(Toggle.ADVANCEMENTS, true)
			.with(Toggle.CAMERA_TEXTS, true).with(Toggle.SHOW_CAMERAS, false).with(Toggle.MARKERS_THROUGH_WALLS, false);

	private static IntSupplier pictures = () -> 0;

	private final List<String> failed = new ArrayList<>();
	private int run;

	/** Opens a flat single-player world, and closes it afterwards. */
	static void inWorld(ClientGameTestContext context, Consumer<TestSingleplayerContext> body) {
		// Not what the run before this one has left.
		context.runOnClient(mc -> SettingsFile.get().set(ClientSettings.DEFAULTS));
		context.runOnClient(ClientTestKit::drawEnough);
		pictures = () -> context.computeOnClient(Minecraft::getFps);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			body.accept(world);
		}
	}

	/** Four pictures a tick at least, however fast the clock goes: with three some checks went wrong. */
	private static void drawEnough(Minecraft mc) {
		mc.options.enableVsync().set(false);
		mc.options.framerateLimit().set(TestClock.SPEED == 1 ? 120 : 250);
		mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
	}

	/** {@code after} always runs, so one failed test does not disturb the next. */
	void test(String name, Runnable body, Runnable after) {
		run++;
		try {
			body.run();
			LOGGER.info("PASSED {}", name);
		} catch (AssertionError | RuntimeException e) {
			failed.add(name);
			// By the game's own clock, so 20 is one a tick. Too few of them may be the reason.
			LOGGER.error("FAILED {}: {}, at {} pictures a second", name, e.toString(), pictures.getAsInt(), e);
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
		file.set(file.settings().with(Toggle.GLIDE, on));
	}

	/** Shows a tab of the open list: players, cameras, zones or mobs. */
	static void tab(ClientGameTestContext context, String name) {
		String key = "ghostcam.picker.tab." + name;
		String label = context.computeOnClient(mc -> Language.getInstance().getOrDefault(key));
		double[] at = context.computeOnClient(mc -> {
			var button = mc.gui.screen().children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals(label))
					.map(Button.class::cast).findFirst().orElseThrow(() -> new AssertionError("expected: a tab " + label));
			double scale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
			return new double[] {(button.getX() + button.getWidth() / 2.0) * scale, (button.getY() + button.getHeight() / 2.0) * scale};
		});
		// A real click, which also moves the focus.
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	static void check(boolean ok, String expected) {
		if (!ok) {
			throw new AssertionError("expected: " + expected);
		}
	}
}
