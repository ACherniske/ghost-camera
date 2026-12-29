package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.Keys;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.ui.PickerScreen;
import ghostcam.client.ui.SettingsScreen;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.director.Shot;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.CameraKind;
import ghostcam.test.client.mixin.ChatAccess;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.locale.Language;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** The camera settings, their screen and their file. */
public class SettingsClientTests implements FabricClientGameTest {
	private static final ClientSettings OTHER = ClientSettings.DEFAULTS.withStartSpeed(25).with(Toggle.GLIDE, true).withGlideSeconds(3).withFollowDistance(8).withSmoothing(0.5).with(Toggle.PLAYER_INFO, false)
			.withLook(ClientSettings.Look.NOIR).withStyle(ClientSettings.Panel.SIMPLE).withShot(Shot.Kind.SIDE, false).withHeldMap(ClientSettings.HeldMap.LOWER_LEFT);
	private static final int FOV = 70;

	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	private Vec3 start;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			start = context.computeOnClient(mc -> mc.player.position());
			context.runOnClient(mc -> {
				Keys.SETTINGS.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_F9));
				KeyMapping.resetMapping();
			});
			reset();
			kit.test("settingsSurviveARestart", this::settingsSurviveARestart, this::reset);
			kit.test("brokenSettingsGiveDefaultsAndABackup", this::brokenSettingsGiveDefaultsAndABackup, this::reset);
			kit.test("unreadableSettingsAreLeftAlone", this::unreadableSettingsAreLeftAlone, this::reset);
			kit.test("glideSettingChangesTheCut", this::glideSettingChangesTheCut, this::reset);
			kit.test("glideTimeIsUsed", this::glideTimeIsUsed, this::reset);
			kit.test("slidersCountAtOnce", this::slidersCountAtOnce, this::reset);
			kit.test("otherSettingsKeepTheWheelsSpeed", this::otherSettingsKeepTheWheelsSpeed, this::reset);
			kit.test("distanceAndSmoothingReachTheCamera", this::distanceAndSmoothingReachTheCamera, this::reset);
			kit.test("listOpensTheSettings", this::listOpensTheSettings, this::reset);
			kit.test("everythingHasRoomAndATip", this::everythingHasRoomAndATip, this::reset);
			kit.test("everyPopupHasAToggle", this::everyPopupHasAToggle, this::reset);
			kit.test("playerInfoGraysTheRest", this::playerInfoGraysTheRest, this::reset);
			kit.test("markersGrayWhatNeedsThem", this::markersGrayWhatNeedsThem, this::reset);
			kit.test("mapCanBeShown", this::mapCanBeShown, this::reset);
			kit.test("oneStyleMakesItCustom", this::oneStyleMakesItCustom, this::reset);
			kit.test("shotsCanBeOff", this::shotsCanBeOff, this::reset);
			kit.test("resetLeavesTheOtherTabs", this::resetLeavesTheOtherTabs, this::reset);
			kit.test("searchFindsInAllTabs", this::searchFindsInAllTabs, this::reset);
			kit.test("settingsCanBeCopied", this::settingsCanBeCopied, this::reset);
			kit.test("lookingWritesNothing", this::lookingWritesNothing, this::reset);
			kit.test("stoppedGlideKeepsItsFov", this::stoppedGlideKeepsItsFov, this::reset);
		});
		kit.test("problemIsToldOnJoin", this::problemIsToldOnJoin, () -> { });
		kit.finish();
	}

	private void reset() {
		context.setScreen(() -> null);
		context.runOnClient(mc -> {
			CameraRig rig = CameraRig.get();
			for (int i = 0; i < 4 && rig.target().isPresent() && rig.mode() != FollowMode.CHASE; i++) {
				rig.nextMode();
			}
			rig.turnOff();
			try {
				Path file = SettingsFile.get().path();
				Files.deleteIfExists(file);
				Files.deleteIfExists(backup());
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			SettingsFile.get().load();
			SettingsFile.get().set(OTHER);
			SettingsFile.get().set(ClientSettings.DEFAULTS);
			mc.options.fov().set(FOV);
			CameraFile.get().cameras().all().forEach(c -> CameraFile.get().cameras().remove(c.number()));
		});
		context.waitTicks(3);
	}

	private static Path backup() {
		return SettingsFile.get().path().resolveSibling("ghostcam-client.json.broken");
	}

	private ClientSettings settings() {
		return context.computeOnClient(mc -> SettingsFile.get().settings());
	}

	private ClientSettings onDisk() {
		return context.computeOnClient(mc -> ClientSettings.load(SettingsFile.get().path()).settings());
	}

	private void write(String text) {
		context.runOnClient(mc -> {
			try {
				Files.writeString(SettingsFile.get().path(), text);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
	}

	private void press(int key) {
		context.getInput().pressKey(key);
		context.waitTicks(2);
	}

	private void open() {
		press(InputConstants.KEY_F9);
		checkScreen(SettingsScreen.class);
		check(!context.computeOnClient(Minecraft::isPaused), "the world goes on");
	}

	/** The tab of the last time may be another one. */
	private void openCamera() {
		open();
		tab("Camera");
	}

	private void tab(String name) {
		click(mc -> mc.gui.screen().children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals(name)).map(AbstractWidget.class::cast).findFirst()
				.orElseThrow(() -> new AssertionError("expected: a tab " + name)), 0.5);
	}

	private void checkScreen(Class<?> wanted) {
		Object screen = context.computeOnClient(mc -> mc.gui.screen());
		check(wanted == null ? screen == null : wanted.isInstance(screen), "screen " + wanted + ", was " + screen);
	}

	private List<String> texts() {
		return context.computeOnClient(mc -> mc.gui.screen().children().stream().filter(AbstractWidget.class::isInstance)
				.map(c -> ((AbstractWidget) c).getMessage().getString()).toList());
	}

	/** Clicks the widget whose text starts with this, at a part of its width. */
	private void click(String text, double part) {
		click(mc -> widget(mc, text), part);
	}

	private void click(Function<Minecraft, AbstractWidget> which, double part) {
		double[] at = context.computeOnClient(mc -> {
			var widget = which.apply(mc);
			double scale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
			return new double[] {(widget.getX() + 1 + (widget.getWidth() - 2) * part) * scale, (widget.getY() + widget.getHeight() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private CameraPose camera() {
		return context.computeOnClient(mc -> CameraRig.get().pose());
	}

	private float fov() {
		//? if >=26 {
		return context.computeOnClient(mc -> mc.gameRenderer.mainCamera().getFov());
		//?} else
		//return context.computeOnClient(mc -> ((ghostcam.test.client.mixin.FovBefore261Access) mc.gameRenderer).ghostcam$fov(mc.gameRenderer.getMainCamera(), 1, true));
	}

	/** Camera 1, 10 blocks along x from where the camera is turned on. */
	private void cameraOnWithAShot(Double fov) {
		context.runOnClient(mc -> {
			CameraFile.get().cameras().add("one", "minecraft:overworld", new CameraPose(new Pos(start.x + 10, start.y + 5, start.z), 0, 0), fov, CameraKind.FIXED);
			CameraRig.get().turnOn();
			CameraRig.get().setPose(new CameraPose(new Pos(start.x, start.y + 5, start.z), 0, 0));
		});
		context.waitTicks(2);
	}

	private double gone() {
		return camera().pos().x() - start.x;
	}

	/** The next start reads the file, as load() does here. */
	private void settingsSurviveARestart() {
		openCamera();
		click("Glide to Cameras", 0.5);
		click("Glide Time", 1);
		click("Start Speed", 1);
		click("Follow Distance", 1);
		click("Smoothing", 0);
		click("Sound From", 0.5);
		press(InputConstants.KEY_ESCAPE);
		checkScreen(null);
		var wanted = ClientSettings.DEFAULTS.withStartSpeed(100).with(Toggle.GLIDE, true).withGlideSeconds(10).withFollowDistance(32).withSmoothing(0).with(Toggle.HEAR_TARGET, false);
		check(settings().equals(wanted), wanted + ", was " + settings());
		context.runOnClient(mc -> {
			SettingsFile.get().set(ClientSettings.DEFAULTS);
			SettingsFile.get().load();
		});
		check(settings().equals(wanted), "read again " + wanted + ", was " + settings());
		check(context.computeOnClient(mc -> CameraRig.get().speed()) == 100, "used by the camera");
	}

	private void brokenSettingsGiveDefaultsAndABackup() {
		context.runOnClient(mc -> SettingsFile.get().set(OTHER));
		write("{\"startSpeed\": 20,");
		context.runOnClient(mc -> SettingsFile.get().load());
		check(settings().equals(ClientSettings.DEFAULTS), "defaults, were " + settings());
		check(context.computeOnClient(mc -> Files.exists(backup())), "a backup");
		openCamera();
		click("Glide to Cameras", 0.5);
		press(InputConstants.KEY_ESCAPE);
		check(onDisk().equals(ClientSettings.DEFAULTS.with(Toggle.GLIDE, true)), "can be saved again, was " + onDisk());
	}

	/** A folder stands in for a file that can be neither read nor copied. */
	private void unreadableSettingsAreLeftAlone() {
		context.runOnClient(mc -> {
			try {
				Files.createDirectories(SettingsFile.get().path());
				SettingsFile.get().load();
				// Else saving would fail by itself.
				Files.delete(SettingsFile.get().path());
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
		openCamera();
		click("Glide to Cameras", 0.5);
		press(InputConstants.KEY_ESCAPE);
		check(settings().on(Toggle.GLIDE), "used until the game ends");
		check(!context.computeOnClient(mc -> Files.exists(SettingsFile.get().path())), "nothing written");
		check(context.computeOnClient(mc -> FrameProbe.overlayText).startsWith("Could not save the settings"), "it says so");
	}

	private void glideSettingChangesTheCut() {
		cameraOnWithAShot(null);
		press(InputConstants.KEY_1);
		check(Math.abs(gone() - 10) < 0.01, "a cut at first, was " + gone());
		context.runOnClient(mc -> CameraRig.get().setPose(new CameraPose(new Pos(start.x, start.y + 5, start.z), 0, 0)));
		openCamera();
		click("Glide to Cameras", 0.5);
		press(InputConstants.KEY_ESCAPE);
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(12);
		check(gone() > 0.5 && gone() < 9.5, "a glide, was " + gone());
	}

	private void glideTimeIsUsed() {
		context.runOnClient(mc -> SettingsFile.get().set(ClientSettings.DEFAULTS.with(Toggle.GLIDE, true).withGlideSeconds(4)));
		cameraOnWithAShot(null);
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(45);
		check(gone() > 1 && gone() < 9, "still on the way after 1.5 s, was " + gone());
		context.waitTicks(50);
		check(Math.abs(gone() - 10) < 0.01, "there after 4 s, was " + gone());
	}

	private void slidersCountAtOnce() {
		openCamera();
		check(texts().containsAll(List.of("Start Speed: 10 blocks/s", "Glide to Cameras: OFF", "Glide Time: 1.5 s", "Follow Distance: 5 blocks", "Smoothing: 100%")),
				"the settings, were " + texts());
		click("Start Speed", 1);
		check(context.computeOnClient(mc -> CameraRig.get().speed()) == 100, "speed 100 with the screen still open");
		click("Smoothing", 0);
		check(texts().containsAll(List.of("Start Speed: 100 blocks/s", "Smoothing: OFF")), "the new values, were " + texts());
	}

	private void otherSettingsKeepTheWheelsSpeed() {
		context.runOnClient(mc -> {
			CameraRig.get().turnOn();
			CameraRig.get().wheel(1);
		});
		openCamera();
		click("Glide to Cameras", 0.5);
		press(InputConstants.KEY_ESCAPE);
		double speed = context.computeOnClient(mc -> CameraRig.get().speed());
		check(Math.abs(speed - 12) < 1e-6, "speed 12, was " + speed);
	}

	private static Optional<Entity> pig(Minecraft mc) {
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (entity.getName().getString().equals("Pig")) {
				return Optional.of(entity);
			}
		}
		return Optional.empty();
	}

	private void distanceAndSmoothingReachTheCamera() {
		context.runOnClient(mc -> SettingsFile.get().set(ClientSettings.DEFAULTS.withFollowDistance(10).withSmoothing(0)));
		world.getServer().runCommand("summon pig %.3f %.3f %.3f {NoAI:1b,CustomName:\"Pig\"}".formatted(start.x, start.y, start.z + 8));
		context.waitFor(mc -> pig(mc).isPresent());
		context.runOnClient(mc -> {
			CameraRig.get().follow(pig(mc).orElseThrow());
			while (CameraRig.get().mode() != FollowMode.ORBIT) {
				CameraRig.get().nextMode();
			}
			CameraRig.get().turn(0, 200);
		});
		context.waitTicks(2);
		double distance = context.computeOnClient(mc -> {
			var at = CameraRig.get().pose().pos();
			return pig(mc).orElseThrow().getEyePosition().distanceTo(new Vec3(at.x(), at.y(), at.z()));
		});
		check(Math.abs(distance - 10) < 0.01, "10 blocks from the pig, was " + distance);
		float yaw = camera().yaw();
		context.runOnClient(mc -> CameraRig.get().turn(200, 0));
		context.waitTick();
		check(Math.abs(camera().yaw() - yaw - 30) < 0.01, "turned 30 degrees at once, was " + (camera().yaw() - yaw));

		context.runOnClient(mc -> {
			// The mode outlives the target, also for the tests that come next.
			while (CameraRig.get().mode() != FollowMode.CHASE) {
				CameraRig.get().nextMode();
			}
			CameraRig.get().unfollow();
		});
		var before = camera();
		context.getInput().holdKeyFor(o -> o.keyJump, 5);
		context.waitTick();
		var stopped = camera();
		context.waitTicks(5);
		check(stopped.pos().y() > before.pos().y() + 1, "it flew, from " + before + " to " + stopped);
		check(camera().equals(stopped), "stops at once at " + stopped + ", was " + camera());
	}

	private void listOpensTheSettings() {
		press(InputConstants.KEY_J);
		click("Settings", 0.5);
		checkScreen(SettingsScreen.class);
		click("Done", 0.5);
		checkScreen(PickerScreen.class);
	}

	private AbstractWidget widget(Minecraft mc, String text) {
		return mc.gui.screen().children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast).filter(w -> w.getMessage().getString().startsWith(text)).findFirst()
				.orElseThrow(() -> new AssertionError("expected: a widget " + text));
	}

	private boolean visible(String text) {
		return context.computeOnClient(mc -> Widgets.visible(widget(mc, text)));
	}

	private boolean active(String text) {
		return context.computeOnClient(mc -> widget(mc, text).active);
	}

	/** Every tab, with all there is in its place. */
	private void everythingHasRoomAndATip() {
		open();
		for (String name : List.of("Camera", "Director", "Shots", "Player", "Popups", "Style", "World")) {
			tab(name);
			context.runOnClient(mc -> {
				var widgets = mc.gui.screen().children().stream().map(AbstractWidget.class::cast).toList();
				for (var w : widgets) {
					String text = w.getMessage().getString();
					check(!text.contains("ghostcam."), "a text for " + text);
					check(w.getX() >= 0 && w.getY() >= 0 && w.getRight() <= mc.gui.screen().width && w.getBottom() <= mc.gui.screen().height, text + " is on the screen");
					if (!(w instanceof Checkbox) && !(w instanceof StringWidget)) {
						check(mc.font.width(text) <= w.getWidth() - 4, text + " has room");
					}
					for (var other : widgets) {
						check(w == other || w.getWidth() == 0 || other.getWidth() == 0 || !w.getRectangle().overlaps(other.getRectangle()), text + " is not over " + other.getMessage().getString());
					}
				}
			});
			context.takeScreenshot("settings-" + name.toLowerCase(Locale.ROOT));
		}
	}

	private void everyPopupHasAToggle() {
		open();
		var wanted = ClientSettings.DEFAULTS;
		for (var t : Map.of("Player", List.of(Toggle.HEARTS, Toggle.AIR_AND_HUNGER, Toggle.OPPONENT, Toggle.HOTBAR, Toggle.CLICKS, Toggle.LOW_HEALTH_EDGE, Toggle.EFFECT_EDGE),
				"Popups", List.of(Toggle.RARE_FINDS, Toggle.PICKUPS, Toggle.BIG_KILLS, Toggle.TOOLS, Toggle.TOTEM, Toggle.ADVANCEMENTS, Toggle.DEATH_CARD, Toggle.RUN_TIMER, Toggle.CHESTS, Toggle.PLAYER_NAME)).entrySet()) {
			tab(t.getKey());
			for (Toggle toggle : t.getValue()) {
				String name = Language.getInstance().getOrDefault("ghostcam.settings." + toggle.name().toLowerCase(Locale.ROOT));
				boolean on = ClientSettings.DEFAULTS.on(toggle);
				check(texts().contains(name + (on ? ": ON" : ": OFF")), name + " at first, were " + texts());
				click(name + ":", 0.5);
				wanted = wanted.with(toggle, !on);
				check(settings().equals(wanted), name + " after a click, was " + settings());
			}
		}
		press(InputConstants.KEY_ESCAPE);
		check(onDisk().equals(wanted), "saved, was " + onDisk());
	}

	private void playerInfoGraysTheRest() {
		open();
		for (String tab : List.of("Player", "Popups")) {
			tab(tab);
			String other = tab.equals("Player") ? "Effects" : "Pickups";
			check(active(other), other + " at first");
			click("Player Info", 0.5);
			check(!active(other) && active("Player Info"), "only the others are gray");
			context.takeScreenshot("settings-gray-" + tab.toLowerCase(Locale.ROOT));
			click("Player Info", 0.5);
			check(active(other), other + " again");
		}
		tab("Player");
		click("Hearts:", 0.5);
		check(!active("Hearts Shown For"), "nothing to show for a time");
		click("Hearts:", 0.5);
		click("Hearts Shown For", 1);
		check(texts().contains("Hearts Shown For: Always") && settings().heartsSeconds() == ClientSettings.ALWAYS, "always, was " + settings());
	}

	private void markersGrayWhatNeedsThem() {
		context.runOnClient(mc -> SettingsFile.get().set(ClientSettings.DEFAULTS.with(Toggle.SHOW_CAMERAS, false)));
		open();
		tab("World");
		check(active("Areas") && !active("Camera Views") && active("Names"), "zones are shown while editing");
		click("Show Zones", 0.5);
		click("Show Zones", 0.5);
		check(texts().contains("Show Zones: OFF") && !active("Areas") && !active("Names"), "nothing is shown, were " + texts());
		click("Show Cameras", 0.5);
		check(texts().contains("Show Cameras: ON") && active("Camera Views") && active("Names"), "cameras are, were " + texts());
	}

	private void mapCanBeShown() {
		context.runOnClient(mc -> SettingsFile.get().set(ClientSettings.DEFAULTS.withHeldMap(ClientSettings.HeldMap.OFF)));
		open();
		tab("Player");
		check(texts().contains("Map Preview: OFF"), "off, were " + texts());
		click("Map Preview", 0.5);
		check(texts().contains("Map Preview: Upper Left"), "the first place, were " + texts());
		press(InputConstants.KEY_ESCAPE);
		check(onDisk().heldMap() == ClientSettings.HeldMap.UPPER_LEFT, "saved, was " + onDisk());
	}

	private void oneStyleMakesItCustom() {
		context.runOnClient(mc -> SettingsFile.get().set(ClientSettings.DEFAULTS.withStyle(ClientSettings.Panel.PARCHMENT).withTimerWood(ClientSettings.SignWood.WARPED)));
		open();
		tab("Style");
		for (String name : List.of("Chests", "Popups:", "Death Card", "Map Preview")) {
			click(name, 0.5);
			for (int i = 0; i < 3; i++) {
				context.waitTicks(2);
				context.takeScreenshot("style-" + name.toLowerCase(Locale.ROOT).replaceAll("\\W+", "-") + "-" + i);
				click(name, 0.5);
			}
			check(texts().contains("Style: Custom"), "they differ, were " + texts());
			click(name, 0.5);
			click(name, 0.5);
			check(texts().contains("Style: Parchment"), "all the same again, were " + texts());
		}
		check(visible("Sign Wood"), "it is a sign");
		for (var wood : ClientSettings.SignWood.values()) {
			check(settings().timerWood() == wood, wood + ", was " + settings());
			click("Sign Wood", 0.5);
			context.waitTicks(2);
			context.takeScreenshot("style-wood-" + wood.name().toLowerCase(Locale.ROOT));
		}
		for (var look : ClientSettings.TimerLook.values()) {
			check(settings().timerLook() == look, look + ", was " + settings());
			context.waitTicks(2);
			context.takeScreenshot("style-timer-" + look.name().toLowerCase(Locale.ROOT));
			check(visible("Sign Wood") == (look == ClientSettings.TimerLook.SIGN), "wood only of a sign, not of " + look);
			click("Run Timer", 0.5);
		}
		check(visible("Sign Wood"), "a sign again");
		check(texts().contains("Style: Parchment"), "the timer has its own, were " + texts());
		click("Death Card", 0.5);
		check(settings().style(ClientSettings.Part.DEATH_CARD) == ClientSettings.Panel.INVENTORY && settings().style(ClientSettings.Part.POPUPS) == ClientSettings.Panel.PARCHMENT, "only the card, was " + settings());
		click("Style: Custom", 0.5);
		check(settings().style().isPresent(), "all the same, was " + settings());
	}

	private void shotsCanBeOff() {
		open();
		tab("Shots");
		check(!active("Chase"), "always there");
		click("Mob's View", 0.05);
		check(settings().equals(ClientSettings.DEFAULTS.withShot(Shot.Kind.HUNTER, false)), "only that one, was " + settings());
		press(InputConstants.KEY_ESCAPE);
		check(onDisk().equals(settings()), "saved, was " + onDisk());
		open();
		check(!active("Shots"), "the tab of the last time");
		click("Reset Tab", 0.5);
		check(settings().equals(ClientSettings.DEFAULTS), "as at first, was " + settings());
	}

	private void resetLeavesTheOtherTabs() {
		context.runOnClient(mc -> SettingsFile.get().set(OTHER));
		openCamera();
		click("Reset Tab", 0.5);
		check(settings().startSpeed() == ClientSettings.DEFAULTS.startSpeed() && !settings().on(Toggle.GLIDE) && settings().look() == ClientSettings.Look.NOIR && !settings().shot(Shot.Kind.SIDE),
				"only the camera, was " + settings());
	}

	private void type(String text) {
		context.getInput().typeChars(text);
		context.waitTicks(2);
	}

	/** One can type as soon as it is open. */
	private void searchFindsInAllTabs() {
		openCamera();
		click("Search", 0.5);
		press(InputConstants.KEY_ESCAPE);
		open();
		type("hearts");
		check(texts().stream().anyMatch(t -> t.startsWith("Hearts:")) && texts().stream().anyMatch(t -> t.startsWith("Hearts Shown For")) && texts().stream().noneMatch(t -> t.startsWith("Start Speed")),
				"those with hearts, were " + texts());
		check(texts().stream().filter(t -> t.startsWith("Player Info")).count() == 1, "once, were " + texts());
		context.takeScreenshot("settings-search");
		click("Hearts:", 0.5);
		check(!settings().on(Toggle.HEARTS), "it can be changed here");
		click("Shots", 0.5);
		check(texts().contains("Silhouette") && !texts().contains("hearts"), "a tab ends the search, were " + texts());
		type("silhou");
		check(texts().contains("Silhouette") && !texts().contains("Chase"), "a shot, were " + texts());
		type("xyz");
		check(texts().contains("No setting matches"), "nothing, were " + texts());
		for (int i = 0; i < 9; i++) {
			press(InputConstants.KEY_BACKSPACE);
		}
		check(texts().contains("Chase"), "the tab again, were " + texts());
	}

	private void settingsCanBeCopied() {
		context.runOnClient(mc -> SettingsFile.get().set(OTHER));
		openCamera();
		click("Export", 0.5);
		check(texts().contains("Copied!"), "it says so, were " + texts());
		context.runOnClient(mc -> SettingsFile.get().set(ClientSettings.DEFAULTS.withStartSpeed(33)));
		click("Import", 0.5);
		check(texts().contains("Imported!") && texts().contains("Start Speed: 25 blocks/s"), "shown at once, were " + texts());
		check(settings().equals(OTHER), "all of them, was " + settings());
		check(context.computeOnClient(mc -> ClientSettings.load(SettingsFile.get().path().resolveSibling("ghostcam-client.before-import.json")).settings().startSpeed()) == 33, "the old ones are kept");
		context.runOnClient(mc -> mc.keyboardHandler.setClipboard("https://example.com"));
		click("Import", 0.5);
		check(texts().contains("Not Imported") && settings().equals(OTHER), "nothing changed, was " + settings());
	}

	private void lookingWritesNothing() {
		open();
		press(InputConstants.KEY_ESCAPE);
		checkScreen(null);
		check(!context.computeOnClient(mc -> Files.exists(SettingsFile.get().path())), "no file for untouched settings");
	}

	private void stoppedGlideKeepsItsFov() {
		context.runOnClient(mc -> SettingsFile.get().set(ClientSettings.DEFAULTS.with(Toggle.GLIDE, true).withGlideSeconds(4)));
		cameraOnWithAShot(40.0);
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(40);
		context.getInput().holdKeyFor(o -> o.keyJump, 3);
		context.waitTicks(2);
		float stopped = fov();
		check(stopped > 42 && stopped < 68, "as it was on the way, was " + stopped);
		context.waitTicks(50);
		check(fov() == stopped, "it stays, was " + stopped + " and is " + fov());
	}

	/** The file is read when the game starts, before there is a chat. */
	private void problemIsToldOnJoin() {
		write("nonsense");
		context.runOnClient(mc -> SettingsFile.get().load());
		ClientTestKit.inWorld(context, world -> check(problems() == 1, "one message, were " + problems()));
		ClientTestKit.inWorld(context, world -> check(problems() == 0, "not again, were " + problems()));
	}

	private long problems() {
		return context.computeOnClient(mc -> ((ChatAccess) mc.gui.hud.getChat()).getAllMessages().stream()
				.filter(m -> m.content().getString().startsWith("Camera settings: ")).count());
	}
}
