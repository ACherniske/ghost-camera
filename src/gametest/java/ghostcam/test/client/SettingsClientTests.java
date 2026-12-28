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
import ghostcam.core.camera.FollowMode;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.CameraKind;
import ghostcam.test.client.mixin.ChatAccess;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** The camera settings, their screen and their file. */
public class SettingsClientTests implements FabricClientGameTest {
	private static final ClientSettings OTHER = new ClientSettings(25, true, 3, 8, 0.5, false, 0.5, false, true, ClientSettings.Look.NOIR, 0.2, true, ClientSettings.Panel.SIMPLE,
			new ClientSettings.Info(false, false, false, false, false, false, false, true, false, false, ClientSettings.HeldMap.LOWER_LEFT));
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
			kit.test("panelsCanBeChanged", this::panelsCanBeChanged, this::reset);
			kit.test("everyPopupHasAToggle", this::everyPopupHasAToggle, this::reset);
			kit.test("heldMapCanBeShown", this::heldMapCanBeShown, this::reset);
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
		double[] at = context.computeOnClient(mc -> {
			var widget = mc.gui.screen().children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
					.filter(w -> w.getMessage().getString().startsWith(text)).findFirst()
					.orElseThrow(() -> new AssertionError("expected: a widget " + text));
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
		return context.computeOnClient(mc -> mc.gameRenderer.mainCamera().getFov());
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
		open();
		click("Glide to Cameras", 0.5);
		click("Glide Time", 1);
		click("Start Speed", 1);
		click("Follow Distance", 1);
		click("Smoothing", 0);
		click("Hear What the Player Hears", 0.5);
		press(InputConstants.KEY_ESCAPE);
		checkScreen(null);
		var wanted = new ClientSettings(100, true, 10, 32, 0, false, 1, true, false, ClientSettings.Look.NATURAL, 0.7, false, ClientSettings.Panel.PARCHMENT, ClientSettings.Info.DEFAULTS);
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
		open();
		click("Glide to Cameras", 0.5);
		press(InputConstants.KEY_ESCAPE);
		check(onDisk().equals(ClientSettings.DEFAULTS.withGlide(true)), "can be saved again, was " + onDisk());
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
		open();
		click("Glide to Cameras", 0.5);
		press(InputConstants.KEY_ESCAPE);
		check(settings().glide(), "used until the game ends");
		check(!context.computeOnClient(mc -> Files.exists(SettingsFile.get().path())), "nothing written");
		check(context.computeOnClient(mc -> FrameProbe.overlayText).startsWith("Could not save the settings"), "it says so");
	}

	private void glideSettingChangesTheCut() {
		cameraOnWithAShot(null);
		press(InputConstants.KEY_1);
		check(Math.abs(gone() - 10) < 0.01, "a cut at first, was " + gone());
		context.runOnClient(mc -> CameraRig.get().setPose(new CameraPose(new Pos(start.x, start.y + 5, start.z), 0, 0)));
		open();
		click("Glide to Cameras", 0.5);
		press(InputConstants.KEY_ESCAPE);
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(12);
		check(gone() > 0.5 && gone() < 9.5, "a glide, was " + gone());
	}

	private void glideTimeIsUsed() {
		context.runOnClient(mc -> SettingsFile.get().set(new ClientSettings(10, true, 4, 5, 1, true, 1, true, false, ClientSettings.Look.NATURAL, 0.7, false, ClientSettings.Panel.PARCHMENT, ClientSettings.Info.DEFAULTS)));
		cameraOnWithAShot(null);
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(45);
		check(gone() > 1 && gone() < 9, "still on the way after 1.5 s, was " + gone());
		context.waitTicks(50);
		check(Math.abs(gone() - 10) < 0.01, "there after 4 s, was " + gone());
	}

	private void slidersCountAtOnce() {
		open();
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
		open();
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
		context.runOnClient(mc -> SettingsFile.get().set(new ClientSettings(10, false, 1.5, 10, 0, true, 1, true, false, ClientSettings.Look.NATURAL, 0.7, false, ClientSettings.Panel.PARCHMENT, ClientSettings.Info.DEFAULTS)));
		world.getServer().runCommand("summon pig %.3f %.3f %.3f {NoAI:1b,CustomName:\"Pig\"}".formatted(start.x, start.y, start.z + 8));
		context.waitFor(mc -> pig(mc).isPresent());
		context.runOnClient(mc -> {
			CameraRig.get().follow(pig(mc).orElseThrow());
			CameraRig.get().nextMode();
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

		context.runOnClient(mc -> CameraRig.get().unfollow());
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

	private void panelsCanBeChanged() {
		open();
		click("Info", 0.5);
		check(texts().contains("Panels: Parchment"), "parchment at first, were " + texts());
		click("Panels", 0.5);
		check(texts().contains("Panels: Normal Inventory"), "the next one, were " + texts());
		context.takeScreenshot("settings-panels");
		click("Done", 0.5);
		press(InputConstants.KEY_ESCAPE);
		check(onDisk().panel() == ClientSettings.Panel.INVENTORY, "saved, was " + onDisk());
	}

	private void heldMapCanBeShown() {
		open();
		click("Info", 0.5);
		check(texts().contains("Held Map: OFF"), "off at first, were " + texts());
		click("Held Map", 0.5);
		check(texts().contains("Held Map: Upper Left"), "the first place, were " + texts());
		context.takeScreenshot("settings-info");
		click("Done", 0.5);
		press(InputConstants.KEY_ESCAPE);
		check(onDisk().info().heldMap() == ClientSettings.HeldMap.UPPER_LEFT, "saved, was " + onDisk());
	}

	private void everyPopupHasAToggle() {
		open();
		context.takeScreenshot("settings-main");
		click("Info", 0.5);
		for (String name : List.of("Hearts", "Effects", "Air and Hunger", "Totems and Tools", "Pickups", "Advancements", "Death Card", "Opponent's Health", "Screen Clicks", "Run Timer")) {
			boolean on = !name.equals("Opponent's Health");
			check(texts().contains(name + (on ? ": ON" : ": OFF")), name + " at first, were " + texts());
			click(name, 0.5);
			check(texts().contains(name + (on ? ": OFF" : ": ON")), name + " after a click, were " + texts());
		}
		click("Done", 0.5);
		press(InputConstants.KEY_ESCAPE);
		check(onDisk().info().equals(new ClientSettings.Info(false, false, false, false, false, false, false, true, false, false, ClientSettings.HeldMap.OFF)), "saved, was " + onDisk());
	}


	private void lookingWritesNothing() {
		open();
		press(InputConstants.KEY_ESCAPE);
		checkScreen(null);
		check(!context.computeOnClient(mc -> Files.exists(SettingsFile.get().path())), "no file for untouched settings");
	}

	private void stoppedGlideKeepsItsFov() {
		context.runOnClient(mc -> SettingsFile.get().set(new ClientSettings(10, true, 4, 5, 1, true, 1, true, false, ClientSettings.Look.NATURAL, 0.7, false, ClientSettings.Panel.PARCHMENT, ClientSettings.Info.DEFAULTS)));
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
