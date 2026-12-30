package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.ui.NameScreen;
import ghostcam.client.ui.PickerScreen;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.camera.SavedCameras;
import ghostcam.core.camera.SavedCameras.Saved;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneBroadcast;
import ghostcam.server.ZoneStore;
import ghostcam.test.client.mixin.ChatAccess;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Shots saved under the keys 1 to 9, in the file of this world. */
public class SavedCameraClientTests implements FabricClientGameTest {
	private static final double SAME = 1e-3;
	private static final String OVERWORLD = "minecraft:overworld";
	private static final int FOV = 70;

	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	/** Where every test starts: on the ground, in the middle of a chunk. */
	private Vec3 start;
	/** The middle of a loaded zone, far from the body. */
	private Vec3 far;
	/** The middle of another. */
	private Vec3 other;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			Vec3 spawn = context.computeOnClient(mc -> mc.player.position());
			start = new Vec3(SectionPos.blockToSectionCoord(spawn.x) * 16 + 8.5, spawn.y, SectionPos.blockToSectionCoord(spawn.z) * 16 + 8.5);
			far = start.add(608, 0, 0);
			other = start.add(0, 0, 608);
			command("gamerule spawn_mobs false");
			command("kill @e[type=!player]");
			config(ServerConfig.defaults());
			makeZone("far", far);
			makeZone("other", other);
			context.waitTicks(20);
			reset();
			kit.test("numberKeyCutsToTheCamera", this::numberKeyCutsToTheCamera, this::reset);
			kit.test("numberKeyEndsFollowing", this::numberKeyEndsFollowing, this::reset);
			kit.test("numberKeyLeavesTheHotbarAlone", this::numberKeyLeavesTheHotbarAlone, this::reset);
			kit.test("numberKeyIsTheHotbarsWithoutTheCamera", this::numberKeyIsTheHotbarsWithoutTheCamera, this::reset);
			kit.test("heldNumberKeyCutsOnce", this::heldNumberKeyCutsOnce, this::reset);
			kit.test("unusedNumberSaysSo", this::unusedNumberSaysSo, this::reset);
			kit.test("otherDimensionIsRefused", this::otherDimensionIsRefused, this::reset);
			kit.test("enteringAZoneUsesItsFirstCamera", this::enteringAZoneUsesItsFirstCamera, this::reset);
			kit.test("cutToAnotherZoneMovesTheView", this::cutToAnotherZoneMovesTheView, this::reset);
			kit.test("numberKeyAsksForARefusedZoneAgain", this::numberKeyAsksForARefusedZoneAgain, this::reset);
			kit.test("savedFovIsUsedForThatShotOnly", this::savedFovIsUsedForThatShotOnly, this::reset);
			kit.test("lookAtCameraKeepsTheTarget", this::lookAtCameraKeepsTheTarget, this::reset);
			kit.test("saveKeyKeepsTheShotOfThatMoment", this::saveKeyKeepsTheShotOfThatMoment, this::reset);
			kit.test("savedLookAtIsALookAtCamera", this::savedLookAtIsALookAtCamera, this::reset);
			kit.test("saveKeyNeedsTheCameraAndRoom", this::saveKeyNeedsTheCameraAndRoom, this::reset);
			kit.test("savingCanBeCancelled", this::savingCanBeCancelled, this::reset);
			kit.test("glideTakesItsTime", this::glideTakesItsTime, this::reset);
			kit.test("movingEndsAGlide", this::movingEndsAGlide, this::reset);
			kit.test("mouseLeavesAGlideAlone", this::mouseLeavesAGlideAlone, this::reset);
			kit.test("keyHeldFromBeforeKeepsTheGlide", this::keyHeldFromBeforeKeepsTheGlide, this::reset);
			kit.test("glideToAnotherZoneIsACut", this::glideToAnotherZoneIsACut, this::reset);
			kit.test("newModeEndsAGlide", this::newModeEndsAGlide, this::reset);
			kit.test("newModeForgetsTheFlight", this::newModeForgetsTheFlight, this::reset);
			kit.test("listGoesToTheCamera", this::listGoesToTheCamera, this::reset);
			kit.test("listRenames", this::listRenames, this::reset);
			kit.test("cameraCanBeChanged", this::cameraCanBeChanged, this::reset);
			kit.test("cameraGetsAnotherShot", this::cameraGetsAnotherShot, this::reset);
			kit.test("cameraGetsAnotherKey", this::cameraGetsAnotherKey, this::reset);
			kit.test("listRemovesOnceConfirmed", this::listRemovesOnceConfirmed, this::reset);
			kit.test("brokenFileIsReported", this::brokenFileIsReported, this::reset);
			kit.test("lookAtCameraElsewhereKeepsItsDirection", this::lookAtCameraElsewhereKeepsItsDirection, this::reset);
			kit.test("glideAcrossAZoneIsACut", this::glideAcrossAZoneIsACut, this::reset);
			kit.test("glideOverUnloadedLandIsACut", this::glideOverUnloadedLandIsACut, this::reset);
		});
		kit.test("camerasAreLoadedOnJoin", this::camerasAreLoadedOnJoin, () -> { });
		kit.test("sameNameOfAnotherKindIsAnotherFile", this::sameNameOfAnotherKindIsAnotherFile, () -> { });
		kit.finish();
	}

	private void config(ServerConfig config) {
		world.getServer().runOnServer(s -> GhostSessions.get(s).setConfigForTest(() -> config));
	}

	private void makeZone(String id, Vec3 middle) {
		int x = (int) Math.floor(middle.x);
		int z = (int) Math.floor(middle.z);
		command("forceload add %d %d %d %d".formatted(x - 40, z - 40, x + 40, z + 40));
		world.getServer().runOnServer(s -> {
			var made = ZoneEdits.create(ZoneStore.get(s).registry(), ServerConfig.defaults(), UUID.randomUUID(), id,
					OVERWORLD, Box3i.of(x - 24, -64, z - 24, x + 23, 100, z + 23));
			check(made instanceof ZoneEdits.Result.Ok, "zone made, was " + made);
			ZoneBroadcast.sendToAll(s);
		});
	}

	private void reset() {
		context.setScreen(() -> null);
		context.runOnClient(mc -> {
			CameraRig rig = CameraRig.get();
			ClientTestKit.glide(false);
			for (int i = 0; i < 4 && rig.target().isPresent() && rig.mode() != FollowMode.CHASE; i++) {
				rig.nextMode();
			}
			rig.turnOff();
			mc.options.fov().set(FOV);
			mc.player.getInventory().setSelectedSlot(0);
			var file = CameraFile.get();
			clear(file.path().getParent());
			file.load(mc);
			mc.gui.hud.getChat().clearMessages(false);
			mc.gui.hud.setOverlayMessage(Component.empty(), false);
			FrameProbe.resetCounts();
		});
		world.getServer().runOnServer(s -> {
			GhostSessions.get(s).exit(s.getPlayerList().getPlayers().getFirst(), "test over");
			ZoneEdits.removeAny(ZoneStore.get(s).registry(), "between");
			ZoneBroadcast.sendToAll(s);
		});
		config(ServerConfig.defaults());
		command("gamemode survival @a");
		command("kill @e[type=!player]");
		command("tp @a ~ ~ ~ 0 0");
		context.waitFor(mc -> mc.level.dimension() == Level.OVERWORLD && mc.player.position().distanceTo(start) < 0.1 && mc.player.onGround()
				&& entity(mc, "Pig").isEmpty());
		context.waitTicks(5);
	}

	private static void clear(Path folder) {
		if (!Files.isDirectory(folder)) {
			return;
		}
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.toList()) {
				Files.delete(file);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void command(String command) {
		world.getServer().runCommand("execute positioned %.3f %.3f %.3f run %s".formatted(start.x, start.y, start.z, command));
	}

	private void waitUntil(Predicate<Minecraft> what, String expected) {
		for (int i = 0; i < 100; i++) {
			if (context.computeOnClient(what::test)) {
				return;
			}
			context.waitTick();
		}
		check(false, expected);
	}

	private static Optional<Entity> entity(Minecraft mc, String name) {
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (entity.getName().getString().equals(name)) {
				return Optional.of(entity);
			}
		}
		return Optional.empty();
	}

	/** Follows a pig that stands still in front of the body. */
	private void followPig() {
		command("summon pig ~ ~ ~8 {NoAI:1b,CustomName:\"Pig\"}");
		waitUntil(mc -> entity(mc, "Pig").isPresent(), "pig in sight");
		context.runOnClient(mc -> CameraRig.get().follow(entity(mc, "Pig").orElseThrow()));
		context.waitTicks(2);
	}

	private void cameraOn() {
		context.runOnClient(mc -> CameraRig.get().turnOn());
	}

	private static CameraPose pose(Vec3 at, float yaw, float pitch) {
		return new CameraPose(new Pos(at.x, at.y, at.z), yaw, pitch);
	}

	private void add(String name, String dimension, CameraPose pose, Double fov, CameraKind kind) {
		context.runOnClient(mc -> CameraFile.get().cameras().add(name, dimension, pose, fov, kind));
	}

	private void add(String name, CameraPose pose) {
		add(name, OVERWORLD, pose, null, CameraKind.FIXED);
	}

	private List<Saved> saved() {
		return context.computeOnClient(mc -> CameraFile.get().cameras().all());
	}

	/** What a new start of the game would find. */
	private List<Saved> onDisk() {
		return context.computeOnClient(mc -> SavedCameras.load(CameraFile.get().path()).cameras().all());
	}

	private void press(int key) {
		context.getInput().pressKey(key);
		context.waitTicks(2);
	}

	private void pressNumber(int number) {
		press(InputConstants.KEY_1 + number - 1);
	}

	private CameraPose camera() {
		return context.computeOnClient(mc -> CameraRig.get().pose());
	}

	private static boolean at(CameraPose wanted, CameraPose is) {
		return distance(wanted.pos(), is.pos()) < SAME && Math.abs(Math.IEEEremainder(wanted.yaw() - is.yaw(), 360)) < SAME && Math.abs(wanted.pitch() - is.pitch()) < SAME;
	}

	private static double distance(Pos a, Pos b) {
		return Math.sqrt(Math.pow(a.x() - b.x(), 2) + Math.pow(a.y() - b.y(), 2) + Math.pow(a.z() - b.z(), 2));
	}

	private void checkCamera(CameraPose wanted) {
		check(context.computeOnClient(mc -> CameraRig.get().active()), "camera on");
		check(at(wanted, camera()), "camera at " + wanted + ", was " + camera());
	}

	private float fov() {
		//? if >=26 {
		return context.computeOnClient(mc -> mc.gameRenderer.mainCamera().getFov());
		//?} else
		//return context.computeOnClient(mc -> ((ghostcam.test.client.mixin.FovBefore261Access) mc.gameRenderer).ghostcam$fov(mc.gameRenderer.getMainCamera(), 1, true));
	}

	private void checkFov(double wanted) {
		check(Math.abs(fov() - wanted) < 0.01, "FOV " + wanted + ", was " + fov());
	}

	private void checkMessage(String wanted) {
		String shown = context.computeOnClient(mc -> FrameProbe.overlayText);
		check(shown.equals(wanted), "message \"" + wanted + "\", was \"" + shown + "\"");
	}

	private void waitForView(String zone) {
		waitUntil(mc -> GhostView.get().state().viewing().filter(z -> z.id().equals(zone)).isPresent(), "viewing " + zone);
	}

	private void enter(String zone) {
		context.runOnClient(mc -> CameraRig.get().enterZone(GhostView.get().state().zones().stream().filter(z -> z.id().equals(zone)).findFirst().orElseThrow()));
	}

	private void checkScreen(Class<?> wanted) {
		Object screen = context.computeOnClient(mc -> mc.gui.screen());
		check(wanted == null ? screen == null : wanted.isInstance(screen), "screen " + wanted + ", was " + screen);
	}

	private void typeName(String name) {
		context.getInput().typeChars(name);
		context.waitTick();
	}

	private String nameInBox() {
		return context.computeOnClient(mc -> mc.gui.screen().children().stream().filter(EditBox.class::isInstance)
				.map(c -> ((EditBox) c).getValue()).findFirst().orElse("no box"));
	}

	private static List<? extends ObjectSelectionList.Entry<?>> rows(Minecraft mc) {
		for (var child : mc.gui.screen().children()) {
			if (child instanceof ObjectSelectionList<?> list) {
				return list.children();
			}
		}
		return List.of();
	}

	private static String label(ObjectSelectionList.Entry<?> row) {
		return row.getNarration().getString().replace("Selected: ", "");
	}

	private List<String> labels() {
		return context.computeOnClient(mc -> rows(mc).stream().map(SavedCameraClientTests::label).toList());
	}

	private void openList() {
		press(InputConstants.KEY_J);
		checkScreen(PickerScreen.class);
		ClientTestKit.tab(context, "cameras");
	}

	/** Clicks a row this many GUI pixels from its right end. */
	private void click(String row, int fromRight) {
		double[] at = context.computeOnClient(mc -> {
			var entry = rows(mc).stream().filter(e -> label(e).equals(row)).findFirst()
					.orElseThrow(() -> new AssertionError("expected: row " + row + ", were " + rows(mc).stream().map(SavedCameraClientTests::label).toList()));
			double scale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
			return new double[] {(entry.getContentRight() - fromRight) * scale, entry.getContentYMiddle() * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private int width(String text) {
		return context.computeOnClient(mc -> mc.font.width(text));
	}

	private void numberKeyCutsToTheCamera() {
		var one = pose(start.add(3, 5, 0), 30, 20);
		var two = pose(start.add(-3, 6, 2), -90, -10);
		add("one", one);
		add("two", two);
		cameraOn();
		pressNumber(2);
		checkCamera(two);
		pressNumber(1);
		checkCamera(one);
	}

	private void numberKeyEndsFollowing() {
		var one = pose(start.add(3, 5, 0), 30, 20);
		add("one", one);
		followPig();
		pressNumber(1);
		context.waitTicks(3);
		check(context.computeOnClient(mc -> CameraRig.get().target().isEmpty()), "nobody followed");
		checkCamera(one);
	}

	private void numberKeyLeavesTheHotbarAlone() {
		add("one", pose(start.add(3, 5, 0), 0, 0));
		cameraOn();
		pressNumber(4);
		check(context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 0, "slot unchanged");
		context.runOnClient(mc -> CameraRig.get().turnOff());
		context.waitTicks(3);
		check(context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 0, "slot unchanged with the camera off again");
	}

	private void numberKeyIsTheHotbarsWithoutTheCamera() {
		add("one", pose(start.add(3, 5, 0), 0, 0));
		add("two", pose(start.add(3, 5, 0), 0, 0));
		pressNumber(2);
		check(context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 1, "second slot");
		check(!context.computeOnClient(mc -> CameraRig.get().active()), "camera still off");
	}

	/** Also one held since before the camera was turned on. */
	private void heldNumberKeyCutsOnce() {
		var moved = pose(start.add(0, 9, 0), 10, 0);
		add("one", pose(start.add(3, 5, 0), 30, 20));
		context.getInput().holdKey(InputConstants.KEY_1);
		context.waitTicks(2);
		cameraOn();
		context.runOnClient(mc -> CameraRig.get().setPose(moved));
		context.runOnClient(mc -> KeyMapping.click(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_1)));
		context.waitTicks(2);
		CameraPose is = camera();
		context.getInput().releaseKey(InputConstants.KEY_1);
		context.waitTicks(2);
		check(at(moved, is), "camera left alone, was " + is);
		pressNumber(1);
		check(!at(moved, camera()), "a new press counts");
	}

	private void unusedNumberSaysSo() {
		cameraOn();
		var before = camera();
		pressNumber(3);
		checkMessage("No camera 3");
		checkCamera(before);
	}

	private void otherDimensionIsRefused() {
		add("hell", "minecraft:the_nether", pose(start.add(3, 5, 0), 0, 0), null, CameraKind.FIXED);
		cameraOn();
		var before = camera();
		pressNumber(1);
		checkMessage("Camera 1 is in another dimension");
		checkCamera(before);
	}

	private void enteringAZoneUsesItsFirstCamera() {
		var second = pose(far.add(5, 7, -4), 45, 30);
		add("elsewhere", pose(start.add(0, 5, 0), 0, 0));
		add("in far", second);
		add("in far too", pose(far, 0, 0));
		enter("far");
		waitForView("far");
		context.waitTicks(10);
		checkCamera(second);
	}

	private void cutToAnotherZoneMovesTheView() {
		var there = pose(other.add(0, 5, 0), 45, 30);
		add("far", pose(far.add(0, 5, 0), 0, 0));
		add("other", there);
		cameraOn();
		pressNumber(1);
		waitForView("far");
		pressNumber(2);
		checkCamera(there);
		waitForView("other");
		waitUntil(mc -> mc.level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(other.x), SectionPos.blockToSectionCoord(other.z)), "chunks of the other zone");
		checkCamera(there);
	}

	private void numberKeyAsksForARefusedZoneAgain() {
		add("far", pose(far.add(0, 5, 0), 0, 0));
		var d = ServerConfig.defaults();
		config(new ServerConfig(true, d.createZones(), d.useGhost(), d.maxZoneChunks(), d.wholeZoneMaxChunks(), 0));
		cameraOn();
		pressNumber(1);
		waitUntil(mc -> GhostView.get().state().endReason().equals(Optional.of("viewer limit")), "refused");
		config(d);
		context.waitTicks(10);
		check(GhostView.get().state().viewing().isEmpty(), "not asked by itself");
		pressNumber(1);
		waitForView("far");
	}

	private void savedFovIsUsedForThatShotOnly() {
		add("tele", OVERWORLD, pose(start.add(3, 5, 0), 0, 0), 32.5, CameraKind.FIXED);
		add("own", pose(start.add(3, 6, 0), 0, 0));
		cameraOn();
		context.waitTicks(5);
		checkFov(FOV);
		pressNumber(1);
		checkFov(32.5);
		context.getInput().holdKeyFor(o -> o.keyUp, 3);
		context.waitTick();
		checkFov(32.5);
		pressNumber(2);
		checkFov(FOV);
		pressNumber(1);
		followPig();
		checkFov(FOV);
		pressNumber(1);
		checkFov(32.5);
		context.runOnClient(mc -> CameraRig.get().turnOff());
		context.waitTicks(2);
		checkFov(FOV);
		cameraOn();
		context.waitTicks(2);
		checkFov(FOV);
	}

	private void lookAtCameraKeepsTheTarget() {
		var from = start.add(4, 4, 0);
		add("look", OVERWORLD, pose(from, 0, 0), null, CameraKind.LOOK_AT_TARGET);
		followPig();
		pressNumber(1);
		context.waitTicks(3);
		check(context.computeOnClient(mc -> CameraRig.get().target().map(t -> t.getName().getString()).orElse("nobody")).equals("Pig"), "still the pig");
		check(context.computeOnClient(mc -> CameraRig.get().mode()) == FollowMode.LOOK_AT, "looks at it");
		check(distance(camera().pos(), new Pos(from.x, from.y, from.z)) < SAME, "at the camera's place, was " + camera());
		check(Math.abs(camera().yaw() - Math.toDegrees(Math.atan2(4, 8))) < 1, "turned to the pig, was " + camera());
	}

	private void saveKeyKeepsTheShotOfThatMoment() {
		var shot = pose(start.add(2, 6, 1), 15, 25);
		cameraOn();
		context.runOnClient(mc -> {
			mc.options.fov().set(50);
			CameraRig.get().setPose(shot);
		});
		press(InputConstants.KEY_K);
		checkScreen(NameScreen.class);
		check(!context.computeOnClient(Minecraft::isPaused), "the world goes on");
		check(nameInBox().equals("Camera 1"), "a name to start from, was " + nameInBox());
		context.runOnClient(mc -> CameraRig.get().setPose(pose(start.add(0, 20, 0), 0, 0)));
		typeName("Tower 7");
		press(InputConstants.KEY_RETURN);
		checkScreen(null);
		checkMessage("Saved as camera 1");
		check(saved().size() == 1, "one camera, were " + saved());
		check(onDisk().equals(saved()), "on disk too, were " + onDisk());
		var camera = saved().getFirst().camera();
		check(camera.name().equals("Tower 7"), "the typed name, was " + camera.name());
		check(at(shot, new CameraPose(camera.pos(), camera.yaw(), camera.pitch())), "the shot when K was pressed, was " + camera);
		check(camera.fov() == 50 && camera.kind() == CameraKind.FIXED, "FOV and kind, was " + camera);
		check(saved().getFirst().dimension().equals(OVERWORLD), "dimension, was " + saved());
		context.runOnClient(mc -> mc.options.fov().set(FOV));
		pressNumber(1);
		checkCamera(shot);
		checkFov(50);
		press(InputConstants.KEY_K);
		check(nameInBox().equals("Camera 2"), "the next number, was " + nameInBox());
		press(InputConstants.KEY_RETURN);
		check(saved().get(1).camera().fov() == 50, "the FOV of the shot, was " + saved().get(1));
	}

	private void savedLookAtIsALookAtCamera() {
		followPig();
		press(InputConstants.KEY_K);
		press(InputConstants.KEY_RETURN);
		context.runOnClient(mc -> {
			while (CameraRig.get().mode() != FollowMode.LOOK_AT) {
				CameraRig.get().nextMode();
			}
		});
		context.waitTick();
		press(InputConstants.KEY_K);
		press(InputConstants.KEY_RETURN);
		check(saved().stream().map(s -> s.camera().kind()).toList().equals(List.of(CameraKind.FIXED, CameraKind.LOOK_AT_TARGET)), "a chase is fixed, a look-at is not, were " + saved());
	}

	private void saveKeyNeedsTheCameraAndRoom() {
		press(InputConstants.KEY_K);
		checkScreen(null);
		checkMessage("Turn the camera on first");
		for (int i = 0; i < 9; i++) {
			add("c", pose(start, 0, 0));
		}
		cameraOn();
		press(InputConstants.KEY_K);
		checkScreen(null);
		checkMessage("All 9 cameras are used");
	}

	private void savingCanBeCancelled() {
		cameraOn();
		press(InputConstants.KEY_K);
		press(InputConstants.KEY_ESCAPE);
		checkScreen(null);
		check(saved().isEmpty(), "nothing saved, were " + saved());
		press(InputConstants.KEY_K);
		typeName("   ");
		press(InputConstants.KEY_RETURN);
		check(saved().size() == 1 && saved().getFirst().camera().name().equals("Camera 1"), "an empty name is replaced, were " + saved());
	}

	private void glideTakesItsTime() {
		var from = pose(start.add(0, 5, 0), 0, 0);
		var to = pose(start.add(10, 5, 0), 90, 0);
		add("one", OVERWORLD, to, 40.0, CameraKind.FIXED);
		cameraOn();
		context.runOnClient(mc -> {
			ClientTestKit.glide(true);
			CameraRig.get().setPose(from);
		});
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(12);
		var half = camera();
		float fov = fov();
		check(half.pos().x() > start.x + 0.5 && half.pos().x() < start.x + 9.5, "on the way, was " + half);
		check(half.yaw() > 5 && half.yaw() < 85, "turning, was " + half);
		check(fov < 69 && fov > 41, "zooming, was " + fov);
		context.waitTicks(30);
		checkCamera(to);
		checkFov(40);
	}

	private void movingEndsAGlide() {
		add("one", pose(start.add(10, 5, 0), 90, 0));
		cameraOn();
		context.runOnClient(mc -> ClientTestKit.glide(true));
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(8);
		context.getInput().holdKeyFor(o -> o.keyJump, 3);
		context.waitTicks(30);
		var stopped = camera();
		context.waitTicks(30);
		checkCamera(stopped);
		checkOnTheWay(stopped);
	}

	/** Between the start and a camera 10 blocks along x. */
	private void checkOnTheWay(CameraPose is) {
		check(is.pos().x() > start.x + 0.1 && is.pos().x() < start.x + 9.5, "stopped on the way, was " + is);
	}

	/** Owner's ruling: a hand on the mouse must not spoil a shot. */
	private void mouseLeavesAGlideAlone() {
		var to = pose(start.add(10, 5, 0), 90, 0);
		add("one", to);
		cameraOn();
		context.runOnClient(mc -> ClientTestKit.glide(true));
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(8);
		var before = camera();
		boolean same = context.computeOnClient(mc -> {
			var pose = CameraRig.get().pose();
			CameraRig.get().turn(200, 100);
			return pose.equals(CameraRig.get().pose());
		});
		check(same, "the mouse turns nothing");
		checkOnTheWay(before);
		context.waitTicks(30);
		checkCamera(to);
		context.runOnClient(mc -> CameraRig.get().turn(200, 0));
		check(Math.abs(camera().yaw() - 120) < 0.01, "the mouse turns it again, was " + camera());
	}

	private void keyHeldFromBeforeKeepsTheGlide() {
		var to = pose(start.add(10, 5, 0), 90, 0);
		add("one", to);
		cameraOn();
		context.runOnClient(mc -> ClientTestKit.glide(true));
		context.getInput().holdKey(o -> o.keyJump);
		context.waitTicks(3);
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(10);
		context.getInput().releaseKey(o -> o.keyJump);
		context.waitTicks(30);
		checkCamera(to);
	}

	private void glideToAnotherZoneIsACut() {
		var there = pose(other.add(0, 5, 0), 45, 30);
		add("far", pose(far.add(0, 5, 0), 0, 0));
		add("other", there);
		cameraOn();
		pressNumber(1);
		waitForView("far");
		context.runOnClient(mc -> ClientTestKit.glide(true));
		pressNumber(2);
		checkCamera(there);
		add("other too", pose(other.add(10, 5, 0), 45, 30));
		pressNumber(3);
		check(distance(camera().pos(), there.pos()) < 5, "glides inside a zone, was " + camera());
	}

	private void newModeEndsAGlide() {
		add("one", OVERWORLD, pose(start.add(10, 5, 8), 90, 0), 40.0, CameraKind.LOOK_AT_TARGET);
		followPig();
		context.runOnClient(mc -> ClientTestKit.glide(true));
		context.getInput().pressKey(InputConstants.KEY_1);
		context.waitTicks(8);
		context.runOnClient(mc -> CameraRig.get().nextMode());
		context.waitTicks(2);
		var held = camera();
		float fov = fov();
		check(context.computeOnClient(mc -> CameraRig.get().mode()) == FollowMode.FIRST_PERSON, "first person comes after look at");
		check(fov > 41 && fov < 69, "stopped on the way, was " + fov);
		command("kill @e[type=pig]");
		waitUntil(mc -> CameraRig.get().targetLost(), "the pig is lost");
		context.waitTicks(3);
		checkCamera(held);
		context.waitTicks(30);
		checkCamera(held);
		checkFov(fov);
	}

	private void newModeForgetsTheFlight() {
		followPig();
		context.runOnClient(mc -> {
			CameraRig.get().nextMode();
			CameraRig.get().nextMode();
		});
		context.waitTicks(2);
		var before = camera();
		context.getInput().holdKey(o -> o.keyJump);
		context.waitTicks(10);
		check(camera().pos().y() > before.pos().y() + 1, "flies in look at, from " + before + " to " + camera());
		context.runOnClient(mc -> CameraRig.get().nextMode());
		context.getInput().releaseKey(o -> o.keyJump);
		context.waitTicks(5);
		context.runOnClient(mc -> CameraRig.get().unfollow());
		var free = camera();
		context.waitTicks(10);
		checkCamera(free);
		// The mode outlives the target, also into the next tests.
		followPig();
		context.runOnClient(mc -> CameraRig.get().nextMode());
	}

	private void listGoesToTheCamera() {
		var one = pose(start.add(3, 5, 0), 30, 20);
		add("Tower", one);
		add("Hell", "minecraft:the_nether", one, null, CameraKind.FIXED);
		openList();
		check(labels().equals(List.of("1: Tower", "2: Hell")), "the cameras, were " + labels());
		click("1: Tower", 110);
		checkScreen(null);
		checkCamera(one);
	}

	private void listRenames() {
		add("Tower", pose(start, 0, 0));
		openList();
		edit("1: Tower");
		choose("Name: Tower");
		checkScreen(NameScreen.class);
		check(nameInBox().equals("Tower"), "the old name, was " + nameInBox());
		typeName("Bridge");
		press(InputConstants.KEY_RETURN);
		context.takeScreenshot("camera-menu");
		press(InputConstants.KEY_ESCAPE);
		checkScreen(PickerScreen.class);
		check(labels().getFirst().equals("1: Bridge"), "the new name, were " + labels());
		check(onDisk().equals(saved()) && saved().getFirst().camera().name().equals("Bridge"), "on disk too, were " + onDisk());
	}

	private void edit(String camera) {
		click(camera, width("Remove") + 20);
	}

	private void choose(String row) {
		click(row, 200);
	}

	private Camera camera(int number) {
		return saved().stream().filter(s -> s.number() == number).findFirst().orElseThrow(() -> new AssertionError("expected: camera " + number + ", were " + saved())).camera();
	}

	private void cameraCanBeChanged() {
		var before = pose(start.add(3, 5, 0), 30, 20);
		add("Tower", OVERWORLD, before, 50.0, CameraKind.FIXED);
		openList();
		edit("1: Tower");
		check(labels().contains("Turn the camera on to use another shot"), "no shot without the camera, were " + labels());
		choose("Field of view: 50");
		typeName("200");
		press(InputConstants.KEY_RETURN);
		check(camera(1).fov() == 50 && context.computeOnClient(mc -> FrameProbe.overlayText).startsWith("The field of view must"), "refused, was " + camera(1));
		choose("Field of view: 50");
		typeName("90");
		press(InputConstants.KEY_RETURN);
		check(camera(1).fov() == 90, "90 degrees, was " + camera(1));
		click("Field of view: 90", 5);
		check(camera(1).fov() == null && labels().contains("Field of view: your own"), "the player's own, was " + camera(1));
		choose("Turns to the followed player: no");
		check(camera(1).kind() == CameraKind.LOOK_AT_TARGET && labels().contains("Turns to the followed player: yes"), "it turns, was " + camera(1));
		check(camera(1).name().equals("Tower") && camera(1).pos().equals(before.pos()), "all else as before, was " + camera(1));
		check(onDisk().equals(saved()), "on disk too, were " + onDisk());
	}

	private void cameraGetsAnotherShot() {
		add("Tower", pose(start.add(3, 5, 0), 30, 20));
		cameraOn();
		var now = context.computeOnClient(mc -> CameraRig.get().pose());
		openList();
		edit("1: Tower");
		choose("Use the shot you see now instead");
		checkScreen(ConfirmScreen.class);
		context.clickScreenButton("gui.yes");
		context.waitTicks(2);
		check(camera(1).pos().equals(now.pos()) && camera(1).yaw() == now.yaw() && camera(1).name().equals("Tower"), "the shot of now, was " + camera(1));
	}

	private void cameraGetsAnotherKey() {
		add("Tower", pose(start, 0, 0));
		add("Bridge", pose(start, 0, 0));
		openList();
		edit("1: Tower");
		choose("Key: 1");
		check(labels().size() == 9 && labels().get(1).equals("2: Bridge") && labels().get(2).equals("3: free"), "all keys, were " + labels());
		choose("2: Bridge");
		check(labels().contains("Key: 2") && labels().contains("Name: Tower"), "the same camera, were " + labels());
		check(camera(1).name().equals("Bridge") && camera(2).name().equals("Tower"), "swapped, were " + saved());
		check(onDisk().equals(saved()), "on disk too, were " + onDisk());
	}

	private void listRemovesOnceConfirmed() {
		add("Tower", pose(start, 0, 0));
		add("Bridge", pose(start, 0, 0));
		openList();
		click("1: Tower", 5);
		checkScreen(ConfirmScreen.class);
		check(!context.computeOnClient(Minecraft::isPaused), "the world goes on");
		press(InputConstants.KEY_ESCAPE);
		checkScreen(PickerScreen.class);
		check(saved().size() == 2, "still there, were " + saved());
		click("1: Tower", 5);
		context.clickScreenButton("gui.yes");
		context.waitTicks(2);
		checkScreen(PickerScreen.class);
		check(labels().equals(List.of("2: Bridge")), "gone, and the other keeps its number, were " + labels());
		check(onDisk().equals(saved()) && saved().size() == 1, "on disk too, were " + onDisk());
	}

	/** Whether chosen by its number or with its zone. */
	private void lookAtCameraElsewhereKeepsItsDirection() {
		var there = pose(far.add(0, 5, 0), 30, 20);
		var here = pose(start.add(4, 5, 0), -50, 10);
		add("far", OVERWORLD, there, null, CameraKind.LOOK_AT_TARGET);
		add("near the body", OVERWORLD, here, null, CameraKind.LOOK_AT_TARGET);
		followPig();
		pressNumber(1);
		waitForView("far");
		context.waitTicks(10);
		checkCamera(there);
		context.runOnClient(mc -> CameraRig.get().turnOff());
		waitUntil(mc -> entity(mc, "Pig").isPresent(), "pig in sight again");
		context.runOnClient(mc -> CameraRig.get().follow(entity(mc, "Pig").orElseThrow()));
		enter("far");
		waitForView("far");
		context.waitTicks(10);
		checkCamera(there);
		command("summon pig %.3f %.3f %.3f {NoAI:1b,CustomName:\"Far pig\"}".formatted(far.x, far.y, far.z));
		waitUntil(mc -> entity(mc, "Far pig").isPresent(), "far pig in sight");
		context.runOnClient(mc -> CameraRig.get().follow(entity(mc, "Far pig").orElseThrow()));
		pressNumber(2);
		context.waitTicks(10);
		checkCamera(here);
	}

	private void glideAcrossAZoneIsACut() {
		int x = SectionPos.blockToSectionCoord(start.x) * 16;
		int z = SectionPos.blockToSectionCoord(start.z) * 16;
		world.getServer().runOnServer(s -> {
			var made = ZoneEdits.create(ZoneStore.get(s).registry(), ServerConfig.defaults(), UUID.randomUUID(), "between",
					OVERWORLD, Box3i.of(x + 16, -64, z, x + 31, 100, z + 15));
			check(made instanceof ZoneEdits.Result.Ok, "zone made, was " + made);
			ZoneBroadcast.sendToAll(s);
		});
		waitUntil(mc -> GhostView.get().state().zones().size() == 3, "the zone is known");
		checkCutTo(pose(start.add(30, 5, 0), 90, 0));
	}

	private void glideOverUnloadedLandIsACut() {
		checkCutTo(pose(start.add(-400, 5, 0), 90, 0));
	}

	/** From above the body, with gliding on. */
	private void checkCutTo(CameraPose to) {
		add("one", to);
		cameraOn();
		context.runOnClient(mc -> {
			ClientTestKit.glide(true);
			CameraRig.get().setPose(pose(start.add(0, 5, 0), 0, 0));
			PacketProbe.clear();
		});
		pressNumber(1);
		checkCamera(to);
		context.waitTicks(35);
		check(context.computeOnClient(mc -> PacketProbe.lastCameraUpdate().isEmpty()), "no zone was asked for on the way");
	}

	/** Nothing here loads the file by hand, as {@link #reset} does. */
	private void camerasAreLoadedOnJoin() {
		TestWorldSave save;
		Path file;
		List<Saved> before;
		try (var first = context.worldBuilder().create()) {
			save = first.getWorldSave();
			add("Tower", pose(new Vec3(1, 2, 3), 30, 20));
			// Renaming writes the file.
			context.runOnClient(mc -> {
				CameraFile.get().cameras().rename(1, "Bridge");
				CameraFile.get().change(CameraFile.get().cameras().get(1).orElseThrow());
			});
			file = context.computeOnClient(mc -> CameraFile.get().path());
			before = saved();
		}
		check(before.size() == 1, "a new world has no other cameras, were " + before);
		try (var second = context.worldBuilder().create()) {
			check(saved().isEmpty(), "none in another world, were " + saved());
			check(!context.computeOnClient(mc -> CameraFile.get().path()).equals(file), "another file than " + file);
		}
		try (var again = save.open()) {
			check(saved().equals(before), "back in the first world " + before + ", were " + saved());
		}
	}

	private void sameNameOfAnotherKindIsAnotherFile() {
		var names = Stream.of(ServerData.Type.LAN, ServerData.Type.REALM)
				.map(type -> CameraFile.serverName(new ServerData("World", "1.2.3.4:5", type))).toList();
		check(!names.get(0).equals(names.get(1)), "LAN and Realm apart, were " + names);
		// The name of a world folder or an address holds no slash.
		check(names.stream().allMatch(n -> n.contains("/") && n.endsWith("World")), "apart from a world folder, were " + names);
		String server = CameraFile.serverName(new ServerData("World", "play.example.com", ServerData.Type.OTHER));
		check(server.equals("play.example.com"), "a server by its address, was " + server);
	}

	private void brokenFileIsReported() {
		context.runOnClient(mc -> {
			Path file = CameraFile.get().path();
			try {
				Files.createDirectories(file.getParent());
				Files.writeString(file, "{");
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
			CameraFile.get().load(mc);
		});
		List<String> chat = context.computeOnClient(mc -> ((ChatAccess) mc.gui.hud.getChat()).getAllMessages().stream().map(m -> m.content().getString()).toList());
		check(chat.stream().anyMatch(m -> m.contains(".broken")), "told where the copy is, was " + chat);
	}
}
