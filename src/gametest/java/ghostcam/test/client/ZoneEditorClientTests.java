package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.ui.CameraHud;
import ghostcam.client.ui.PickerScreen;
import ghostcam.client.ui.ZoneScreen;
import ghostcam.client.view.GhostView;
import ghostcam.client.zone.ZoneEditor;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.director.Shot;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.Area;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.RunTimer;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneBroadcast;
import ghostcam.server.ZoneStore;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/** Making and changing a zone with the keys and screens, against the real server. */
public class ZoneEditorClientTests implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	private BlockPos start;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			start = context.computeOnClient(mc -> mc.player.blockPosition());
			command("gamerule spawn_mobs false");
			command("time set day");
			world.getServer().runOnServer(s -> GhostSessions.get(s).setConfigForTest(ServerConfig::defaults));
			reset();
			kit.test("keysAreFree", this::keysAreFree, this::reset);
			kit.test("cornersMarkABox", this::cornersMarkABox, this::reset);
			kit.test("cornerWithoutTheCamera", this::cornerWithoutTheCamera, this::reset);
			kit.test("markedBoxBecomesAZone", this::markedBoxBecomesAZone, this::reset);
			kit.test("refusedEditSaysWhy", this::refusedEditSaysWhy, this::reset);
			kit.test("zoneIsRenamedAndDeleted", this::zoneIsRenamedAndDeleted, this::reset);
			kit.test("boxesAreAddedAndRemoved", this::boxesAreAddedAndRemoved, this::reset);
			kit.test("shotIsSharedAndShown", this::shotIsSharedAndShown, this::reset);
			kit.test("areaOrdersItsCameras", this::areaOrdersItsCameras, this::reset);
			kit.test("quickChoicesAreAllKept", this::quickChoicesAreAllKept, this::reset);
			kit.test("roomsAreTimed", this::roomsAreTimed, this::reset);
			kit.test("viewersAndGroupAreSet", this::viewersAndGroupAreSet, this::reset);
			kit.test("directorUsesSharedCameras", this::directorUsesSharedCameras, this::reset);
			kit.test("outlinesComeAndGo", this::outlinesComeAndGo, this::reset);
			kit.test("zonesCanAlwaysBeSeen", this::zonesCanAlwaysBeSeen, this::reset);
			kit.test("camerasStandInTheWorld", this::camerasStandInTheWorld, this::reset);
			kit.test("listShowsAndHides", this::listShowsAndHides, this::reset);
			kit.test("everySectionHasItsRows", this::everySectionHasItsRows, this::reset);
			kit.test("sharedCameraCanBeChanged", this::sharedCameraCanBeChanged, this::reset);
			kit.test("ownCameraCanBeShared", this::ownCameraCanBeShared, this::reset);
		});
		kit.finish();
	}

	private void reset() {
		context.setScreen(() -> null);
		context.runOnClient(mc -> {
			if (AutoDirector.get().on()) {
				AutoDirector.get().toggle();
			}
			CameraRig.get().turnOff();
			SettingsFile.get().set(ClientTestKit.EVERYTHING);
			CameraFile.get().cameras().all().forEach(c -> CameraFile.get().cameras().remove(c.number()));
			ZoneEditor.get().forget();
		});
		world.getServer().runOnServer(s -> {
			var store = ZoneStore.get(s);
			store.registry().all().forEach(z -> store.registry().remove(z.id()));
			ZoneBroadcast.sendToAll(s);
		});
		command("kill @e[type=!player]");
		command("tp @a %d %d %d 0 0".formatted(start.getX(), start.getY(), start.getZ()));
		waitUntil(mc -> GhostView.get().state().zones().isEmpty(), "no zones");
		// So that the edits of one test do not count for the next.
		context.waitTicks(21);
	}

	private void command(String command) {
		world.getServer().runCommand("execute positioned %d %d %d run %s".formatted(start.getX(), start.getY(), start.getZ(), command));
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

	private void press(int key) {
		context.getInput().pressKey(key);
		context.waitTicks(2);
	}

	private void cameraAt(BlockPos pos, float yaw) {
		context.runOnClient(mc -> {
			CameraRig.get().turnOn();
			CameraRig.get().setPose(new CameraPose(new Pos(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), yaw, 0));
		});
		context.waitTicks(2);
	}

	private void mark(BlockPos from, BlockPos to) {
		cameraAt(from, 0);
		press(InputConstants.KEY_U);
		cameraAt(to, 0);
		press(InputConstants.KEY_U);
	}

	private static Box3i box(BlockPos a, BlockPos b) {
		return Box3i.of(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ());
	}

	private Optional<Box3i> marked() {
		return context.computeOnClient(mc -> ZoneEditor.get().box());
	}

	private Box3i homeBox() {
		return box(start.offset(-10, -2, -10), start.offset(10, 12, 20));
	}

	/** Made and owned by the player. */
	private void makeZone(String name) {
		ask(new ZoneEdit.Create(name, "minecraft:overworld", homeBox()));
		waitUntil(mc -> zones(mc).stream().anyMatch(z -> z.name().equals(name)), "zone " + name);
	}

	private void ask(ZoneEdit edit) {
		context.runOnClient(mc -> ZoneEditor.get().ask(edit));
		context.waitTicks(3);
	}

	private static List<ZoneInfo> zones(Minecraft mc) {
		return GhostView.get().state().zones();
	}

	private ZoneInfo zone() {
		return context.computeOnClient(mc -> {
			check(zones(mc).size() == 1, "one zone, were " + zones(mc));
			return zones(mc).getFirst();
		});
	}

	private Zone stored(String id) {
		return world.getServer().computeOnServer(s -> ZoneStore.get(s).registry().get(id).orElseThrow());
	}

	private void openTab(String tab) {
		press(InputConstants.KEY_J);
		checkScreen(PickerScreen.class);
		ClientTestKit.tab(context, tab);
	}

	private void edit(String zone) {
		openTab("zones");
		click(zone, 5);
		checkScreen(ZoneScreen.class);
	}

	private void section(String name) {
		context.runOnClient(mc -> mc.gui.screen().children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals(name)).map(Button.class::cast).findFirst()
				.orElseThrow(() -> new AssertionError("expected: a tab " + name)).onPress(Widgets.enter()));
		context.waitTicks(2);
	}

	private void checkScreen(Class<?> wanted) {
		Class<?> is = context.computeOnClient(mc -> mc.gui.screen() == null ? null : mc.gui.screen().getClass());
		check(wanted == null ? is == null : is != null && wanted.isAssignableFrom(is), "screen " + wanted + ", was " + is);
	}

	private void typeName(String name) {
		context.getInput().typeChars(name);
		press(InputConstants.KEY_RETURN);
		context.waitTicks(3);
	}

	private static List<? extends ObjectSelectionList.Entry<?>> rows(Minecraft mc) {
		Screen screen = mc.gui.screen();
		return screen == null ? List.of() : screen.children().stream().filter(ObjectSelectionList.class::isInstance)
				.map(c -> (ObjectSelectionList<?>) c).findFirst().<List<? extends ObjectSelectionList.Entry<?>>>map(ObjectSelectionList::children).orElse(List.of());
	}

	private static String label(ObjectSelectionList.Entry<?> row) {
		return row.getNarration().getString().replace("Selected: ", "");
	}

	private List<String> labels() {
		return context.computeOnClient(mc -> rows(mc).stream().map(ZoneEditorClientTests::label).toList());
	}

	/** Clicks the row that starts like this, this many GUI pixels from its right end; from the left end if that is negative. */
	private void click(String row, int fromRight) {
		check(labels().stream().anyMatch(l -> l.startsWith(row)), "row " + row + ", were " + labels());
		context.runOnClient(mc -> {
			var list = (ObjectSelectionList<?>) mc.gui.screen().children().stream().filter(ObjectSelectionList.class::isInstance).findFirst().orElseThrow();
			var all = rows(mc);
			int at = 0;
			while (!label(all.get(at)).startsWith(row)) {
				at++;
			}
			list.setScrollAmount(at * 20 - list.getHeight() / 2.0);
		});
		context.waitTick();
		double[] at = context.computeOnClient(mc -> {
			var entry = rows(mc).stream().filter(e -> label(e).startsWith(row)).findFirst().orElseThrow();
			double scale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
			double x = fromRight < 0 ? entry.getContentX() - fromRight : entry.getContentRight() - fromRight;
			return new double[] {x * scale, entry.getContentYMiddle() * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(4);
	}

	/** Until the server has answered. */
	private void waitForLabel(String label) {
		for (int i = 0; i < 100 && !labels().contains(label); i++) {
			context.waitTick();
		}
	}

	private void choose(String row) {
		click(row, -10);
	}

	private void yes() {
		checkScreen(ConfirmScreen.class);
		double[] at = context.computeOnClient(mc -> {
			var button = mc.gui.screen().children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals("Yes"))
					.map(Button.class::cast).findFirst().orElseThrow();
			double scale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
			return new double[] {(button.getX() + button.getWidth() / 2.0) * scale, (button.getY() + button.getHeight() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(4);
	}

	private void checkMessage(String start) {
		String is = context.computeOnClient(mc -> FrameProbe.overlayText);
		check(is.startsWith(start), "message " + start + ", was " + is);
	}

	/** Two mappings on one key both act, also those of Simple Voice Chat, which the test game has. */
	private void keysAreFree() {
		List<String> shared = context.computeOnClient(mc -> {
			var all = List.of(mc.options.keyMappings);
			return all.stream().filter(k -> k.getName().startsWith("key.ghostcam.") && !k.isUnbound())
					.flatMap(k -> all.stream().filter(o -> o != k && o.same(k) && o.getCategory() != KeyMapping.Category.DEBUG).map(o -> k.getName() + " and " + o.getName()))
					.toList();
		});
		// Quick actions only do something on a server that has some.
		check(shared.equals(List.of("key.ghostcam.director and key.quickActions")), "no shared keys but one, were " + shared);
	}

	private void cornersMarkABox() {
		BlockPos a = start.offset(3, 5, 4);
		BlockPos b = start.offset(-20, 8, 30);
		cameraAt(a, 0);
		press(InputConstants.KEY_U);
		check(marked().isEmpty(), "no box from one corner");
		checkMessage("First corner at " + a.getX() + " " + a.getY() + " " + a.getZ());
		cameraAt(b, 0);
		press(InputConstants.KEY_U);
		check(marked().equals(Optional.of(box(a, b))), box(a, b) + ", was " + marked());
		checkMessage("Marked 24 x 4 x 27 blocks");
		press(InputConstants.KEY_U);
		check(marked().isEmpty(), "a third corner starts over");
	}

	/** Looking down, at the block under the feet. */
	private void cornerWithoutTheCamera() {
		command("tp @a %d %d %d 0 90".formatted(start.getX(), start.getY(), start.getZ()));
		context.waitTicks(5);
		press(InputConstants.KEY_U);
		BlockPos under = start.below();
		checkMessage("First corner at " + under.getX() + " " + under.getY() + " " + under.getZ());
	}

	private void markedBoxBecomesAZone() {
		openTab("zones");
		check(labels().isEmpty(), "nothing to make a zone from, were " + labels());
		press(InputConstants.KEY_ESCAPE);
		BlockPos a = start.offset(-5, 0, -5);
		BlockPos b = start.offset(5, 5, 5);
		mark(a, b);
		openTab("zones");
		choose("New zone");
		typeName("Decked Out");
		ZoneInfo made = zone();
		check(made.name().equals("Decked Out") && made.id().equals("decked_out") && made.boxes().equals(List.of(box(a, b))), "the zone, was " + made);
		check(made.rights().orElseThrow().owners().size() == 1, "owned by the player, was " + made.rights());
		check(marked().isEmpty(), "the box is used up");
		checkMessage("Zone saved");
		check(labels().equals(List.of("Decked Out")), "listed at once, were " + labels());
	}

	private void refusedEditSaysWhy() {
		makeZone("Home");
		mark(start, start.offset(3, 3, 3));
		openTab("zones");
		choose("New zone");
		typeName("Other");
		checkMessage("It overlaps the zone Home");
		check(marked().isPresent(), "the box is kept for another try");
		zone();
	}

	private void zoneIsRenamedAndDeleted() {
		makeZone("Home");
		edit("Home");
		choose("Name: Home");
		typeName("Castle");
		check(zone().name().equals("Castle") && zone().id().equals("home"), "renamed, was " + zone());
		check(labels().getFirst().equals("Name: Castle"), "in the open list too, was " + labels().getFirst());
		choose("Delete this zone");
		yes();
		waitUntil(mc -> zones(mc).isEmpty(), "deleted");
		context.waitTicks(3);
		checkScreen(PickerScreen.class);
	}

	private void boxesAreAddedAndRemoved() {
		makeZone("Home");
		BlockPos a = start.offset(40, 0, 0);
		BlockPos b = start.offset(45, 5, 5);
		mark(a, b);
		edit("Home");
		section("Boxes");
		choose("Add the marked box");
		check(zone().boxes().equals(List.of(homeBox(), box(a, b))), "two boxes, were " + zone().boxes());
		check(labels().contains("To add a box, mark two corners with U"), "used up, were " + labels());
		click("Box 1", 5);
		yes();
		check(zone().boxes().equals(List.of(box(a, b))), "one left, were " + zone().boxes());
	}

	private void shotIsSharedAndShown() {
		makeZone("Home");
		BlockPos at = start.offset(2, 6, 3);
		cameraAt(at, 90);
		edit("Home");
		section("Cameras");
		choose("Share this shot");
		typeName("Door");
		Camera shared = zone().cameras().getFirst();
		check(shared.name().equals("Door") && shared.yaw() == 90 && shared.pos().equals(new Pos(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5))
				&& shared.kind() == CameraKind.FIXED, "the shot, was " + shared);
		press(InputConstants.KEY_ESCAPE);
		press(InputConstants.KEY_ESCAPE);
		cameraAt(start.offset(0, 3, 0), 0);
		openTab("cameras");
		check(labels().equals(List.of("Home: Door")), "in the list of cameras, were " + labels());
		choose("Home: Door");
		checkScreen(null);
		CameraPose is = context.computeOnClient(mc -> CameraRig.get().pose());
		check(is.pos().equals(shared.pos()) && is.yaw() == 90, "shown, was " + is);
	}

	private static Camera camera(String name, BlockPos at) {
		return new Camera("", name, new Pos(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5), 0, 0, 70.0, CameraKind.FIXED);
	}

	private void areaOrdersItsCameras() {
		makeZone("Home");
		ask(new ZoneEdit.AddCamera("home", camera("A", start.offset(0, 5, 0))));
		ask(new ZoneEdit.AddCamera("home", camera("B", start.offset(3, 5, 0))));
		mark(start, start.offset(4, 4, 4));
		edit("Home");
		section("Areas");
		choose("New area");
		typeName("Yard");
		choose("Area: Yard");
		choose("Use camera A");
		choose("Use camera B");
		waitForLabel("2. B");
		check(labels().stream().filter(l -> l.matches("\\d\\. .*")).toList().equals(List.of("1. A", "2. B")), "in order, were " + labels());
		int remove = context.computeOnClient(mc -> mc.font.width("Remove"));
		click("2. B", remove + 20);
		check(zone().areas().equals(List.of(new Area("yard", "Yard", List.of(box(start, start.offset(4, 4, 4))), List.of("b", "a")))), "B first, was " + zone().areas());
		click("2. A", 5);
		check(zone().areas().getFirst().cameraIds().equals(List.of("b")), "A removed, was " + zone().areas());
	}

	/** On a slow server the second choice comes before the answer to the first. */
	private void quickChoicesAreAllKept() {
		makeZone("Home");
		for (String name : List.of("A", "B", "C")) {
			ask(new ZoneEdit.AddCamera("home", camera(name, start.offset(0, 5, 0))));
		}
		mark(start, start.offset(4, 4, 4));
		edit("Home");
		section("Areas");
		choose("New area");
		typeName("Yard");
		choose("Area: Yard");
		context.runOnClient(mc -> {
			for (String name : List.of("A", "B", "C")) {
				rows(mc).stream().filter(e -> label(e).startsWith("Use camera " + name)).findFirst().orElseThrow().keyPressed(Widgets.enter());
				mc.gui.screen().tick();
			}
		});
		waitForLabel("3. C");
		context.waitTicks(20);
		check(zone().areas().getFirst().cameraIds().equals(List.of("a", "b", "c")), "all three, were " + zone().areas());
		check(labels().containsAll(List.of("1. A", "2. B", "3. C")), "all three shown, were " + labels());
	}

	private void roomsAreTimed() {
		makeZone("Home");
		mark(start, start.offset(4, 4, 4));
		edit("Home");
		section("Areas");
		choose("New area");
		typeName("Yard");
		choose("Area: Yard");
		choose("Part of the timed run: no");
		check(labels().contains("Part of the timed run: yes") && stored("home").settings().timer().equals(new RunTimer(false, Set.of("yard"))), "the yard, was " + stored("home").settings());
		press(InputConstants.KEY_ESCAPE);
		check(labels().contains("Area: Yard (0 cameras, timed)"), "said in the list, were " + labels());
		section("General");
		check(labels().contains("Run timer: 1 areas"), "said for the zone, were " + labels());
		context.takeScreenshot("zone-editor-timer");
		choose("Run timer: 1 areas");
		check(labels().contains("Run timer: whole zone") && stored("home").settings().timer().everywhere(), "everywhere, were " + labels());
	}

	private void viewersAndGroupAreSet() {
		makeZone("Home");
		edit("Home");
		section("Access");
		choose("Voice group viewers hear: none");
		typeName("Commentary");
		check(stored("home").settings().broadcastGroup().equals(Optional.of("Commentary")), "group, was " + stored("home").settings());
		click("Voice group viewers hear: Commentary", 5);
		check(stored("home").settings().broadcastGroup().isEmpty(), "group cleared, was " + stored("home").settings());
		choose("Who may view: everyone");
		check(labels().contains("Who may view: only these players") && labels().stream().filter(l -> l.startsWith("Viewer: ")).count() == 1, "a list with the owner, was " + labels());
		choose("Add a viewer");
		check(labels().equals(List.of("Nobody else is online")), "nobody to add, were " + labels());
	}

	private void directorUsesSharedCameras() {
		makeZone("Home");
		BlockPos at = start.offset(-3, 4, -3);
		ask(new ZoneEdit.AddCamera("home", camera("A", at)));
		command("summon pig ~ ~ ~5 {NoAI:1b,CustomName:\"Hamlet\"}");
		waitUntil(mc -> pig(mc).isPresent(), "a pig");
		context.runOnClient(mc -> {
			CameraRig.get().follow(pig(mc).orElseThrow());
			AutoDirector.get().setRandomForTest(new Random(1));
			AutoDirector.get().toggle();
		});
		waitLong(mc -> AutoDirector.get().shot().filter(s -> s.kind() == Shot.Kind.CAMERA).isPresent(), "a shot of the shared camera");
		context.waitTicks(3);
		Pos is = context.computeOnClient(mc -> CameraRig.get().pose().pos());
		check(is.equals(new Pos(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5)), "at the camera, was " + is);
	}

	/** Shots take up to 9 seconds each. */
	private void waitLong(Predicate<Minecraft> what, String expected) {
		for (int i = 0; i < 1200; i++) {
			if (context.computeOnClient(what::test)) {
				return;
			}
			context.waitTick();
		}
		check(false, expected);
	}

	private static Optional<Entity> pig(Minecraft mc) {
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (entity.getName().getString().equals("Hamlet")) {
				return Optional.of(entity);
			}
		}
		return Optional.empty();
	}

	private int outlines() {
		return context.computeOnClient(mc -> mc.getPerTickGizmos().size());
	}

	private void outlinesComeAndGo() {
		makeZone("Home");
		context.waitTicks(2);
		check(outlines() == 0, "none at first, were " + outlines());
		edit("Home");
		choose("Outlines: off");
		check(outlines() == 2, "the zone's box and name, were " + outlines());
		choose("Outlines: on");
		check(outlines() == 0, "none again, were " + outlines());
		press(InputConstants.KEY_ESCAPE);
		press(InputConstants.KEY_ESCAPE);
		cameraAt(start.offset(0, 3, 0), 0);
		press(InputConstants.KEY_U);
		check(outlines() == 3, "the zone with its name and the box being marked, were " + outlines());
		context.takeScreenshot("zone-editor-marking");
	}

	private void settings(UnaryOperator<ClientSettings> change) {
		context.runOnClient(mc -> SettingsFile.get().set(change.apply(SettingsFile.get().settings())));
		context.waitTicks(3);
	}

	private void markers(UnaryOperator<ClientSettings.Markers> change) {
		settings(s -> s.withMarkers(change.apply(s.markers())));
	}

	private void zonesCanAlwaysBeSeen() {
		makeZone("Home");
		ask(new ZoneEdit.PutArea("home", new Area("", "Yard", List.of(box(start, start.offset(4, 4, 4))), List.of())));
		cameraAt(start.offset(-8, 8, -8), -45);
		check(outlines() == 0, "none at first, were " + outlines());
		markers(m -> m.withZones(ClientSettings.ZonesShown.ALWAYS));
		check(outlines() == 4, "two boxes with names, were " + outlines());
		context.takeScreenshot("markers-zones");
		settings(s -> s.with(Toggle.AREAS, false));
		check(outlines() == 2, "without the area, were " + outlines());
		settings(s -> s.with(Toggle.MARKER_NAMES, false));
		check(outlines() == 1, "without its name, were " + outlines());
		cameraAt(start.offset(60, 8, 0), 90);
		check(outlines() == 1, "from outside, were " + outlines());
		markers(m -> m.withDistance(30));
		check(outlines() == 0, "too far away, were " + outlines());
		markers(m -> m.withDistance(100));
		settings(s -> s.with(Toggle.CAMERA_TEXTS, false));
		check(outlines() == 1, "without the texts, were " + outlines());
		context.runOnClient(mc -> CameraHud.get().toggleCleanView());
		context.waitTicks(3);
		try {
			check(outlines() == 0, "not in a clean view, were " + outlines());
		} finally {
			context.runOnClient(mc -> CameraHud.get().toggleCleanView());
		}
	}

	private void camerasStandInTheWorld() {
		makeZone("Home");
		// Left one looks at the viewer, the middle one to the right and up, the right one down and away.
		ask(new ZoneEdit.AddCamera("home", new Camera("", "Door", new Pos(start.getX() + 2.5, start.getY() + 4.5, start.getZ() + 4.5), 180, 0, 50.0, CameraKind.FIXED)));
		context.runOnClient(mc -> {
			CameraFile.get().cameras().add("Tower", "minecraft:overworld", new CameraPose(new Pos(start.getX() + 0.5, start.getY() + 4.5, start.getZ() + 4.5), -90, -30), 50.0, CameraKind.FIXED);
			CameraFile.get().cameras().add("Hall", "minecraft:overworld", new CameraPose(new Pos(start.getX() - 1.5, start.getY() + 4.5, start.getZ() + 4.5), 0, 45), 50.0, CameraKind.FIXED);
			CameraFile.get().cameras().add("Hell", "minecraft:the_nether", new CameraPose(new Pos(start.getX(), start.getY(), start.getZ()), 0, 0), null, CameraKind.FIXED);
		});
		cameraAt(start.offset(0, 4, 0), 0);
		context.waitTicks(3);
		check(outlines() == 0, "none at first, were " + outlines());
		var without = context.takeScreenshot("markers-cameras-off");
		settings(s -> s.with(Toggle.SHOW_CAMERAS, true));
		check(outlines() == 3 * 9, "three cameras of this world with 8 lines and a name, were " + outlines());
		context.takeScreenshot("markers-cameras");
		settings(s -> s.with(Toggle.CAMERA_VIEWS, false).with(Toggle.MARKER_NAMES, false));
		check(outlines() == 0, "only the heads, were " + outlines());
		check(changed(without, context.takeScreenshot("markers-only-heads")) > 500, "the heads are seen");
		settings(s -> s.with(Toggle.CAMERA_VIEWS, true));
		cameraAt(start.offset(0, 4, 4), 0);
		check(outlines() == 2 * 8, "not the one looked through, were " + outlines());
		command("summon pig ~ ~ ~5 {NoAI:1b,CustomName:\"Hamlet\"}");
		waitUntil(mc -> pig(mc).isPresent(), "a pig");
		context.runOnClient(mc -> {
			CameraRig.get().follow(pig(mc).orElseThrow());
			AutoDirector.get().toggle();
		});
		context.waitTicks(3);
		check(outlines() == 0, "not in the director's picture, were " + outlines());
	}

	/** How many pixels near the middle are not the same. */
	private static int changed(Path before, Path after) {
		try {
			var a = ImageIO.read(before.toFile());
			var b = ImageIO.read(after.toFile());
			int count = 0;
			for (int x = a.getWidth() / 4; x < a.getWidth() * 3 / 4; x++) {
				for (int y = a.getHeight() / 4; y < a.getHeight() * 3 / 4; y++) {
					count += a.getRGB(x, y) == b.getRGB(x, y) ? 0 : 1;
				}
			}
			return count;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void listShowsAndHides() {
		makeZone("Home");
		openTab("zones");
		context.clickScreenButton("ghostcam.picker.shown.zones.editing");
		context.waitTicks(3);
		check(outlines() == 2, "shown at once, were " + outlines());
		context.takeScreenshot("list-zones");
		ClientTestKit.tab(context, "cameras");
		context.clickScreenButton("ghostcam.picker.shown.cameras.off");
		context.waitTicks(2);
		check(context.computeOnClient(mc -> SettingsFile.get().settings().on(Toggle.SHOW_CAMERAS)), "cameras too");
		context.takeScreenshot("list-cameras");
	}

	private void everySectionHasItsRows() {
		makeZone("Home");
		ask(new ZoneEdit.AddBox("home", box(start.offset(11, -2, 0), start.offset(30, 5, 10))));
		ask(new ZoneEdit.AddCamera("home", camera("Door", start.offset(0, 5, 0))));
		ask(new ZoneEdit.PutArea("home", new Area("", "Yard", List.of(box(start, start.offset(4, 4, 4))), List.of())));
		mark(start.offset(31, 0, 0), start.offset(35, 5, 5));
		cameraAt(start.offset(2, 6, 3), 90);
		edit("Home");
		for (String name : List.of("General", "Boxes", "Cameras", "Areas", "Access")) {
			section(name);
			check(!labels().isEmpty() && labels().stream().noneMatch(l -> l.contains("ghostcam.")), name + " has texts, were " + labels());
			context.takeScreenshot("zone-" + name.toLowerCase(Locale.ROOT));
		}
	}

	private void sharedCameraCanBeChanged() {
		makeZone("Home");
		ask(new ZoneEdit.AddCamera("home", camera("Door", start.offset(0, 5, 0))));
		cameraAt(start.offset(2, 6, 3), 90);
		openTab("cameras");
		click("Home: Door", 5);
		choose("Turns to the followed player: no");
		check(zone().cameras().getFirst().kind() == CameraKind.LOOK_AT_TARGET, "it turns, was " + zone().cameras());
		choose("Name: Door");
		typeName("Gate");
		check(zone().cameras().getFirst().name().equals("Gate") && zone().cameras().getFirst().id().equals("door"), "renamed, was " + zone().cameras());
		choose("Use the shot you see now instead");
		yes();
		check(zone().cameras().getFirst().yaw() == 90 && zone().cameras().size() == 1, "the shot of now, was " + zone().cameras());
		choose("Remove this camera");
		yes();
		check(zone().cameras().isEmpty(), "gone, was " + zone().cameras());
		context.waitTicks(3);
		checkScreen(PickerScreen.class);
	}

	private void ownCameraCanBeShared() {
		makeZone("Home");
		context.runOnClient(mc -> CameraFile.get().cameras().add("Tower", "minecraft:overworld", new CameraPose(new Pos(start.getX(), start.getY() + 5, start.getZ()), 10, 20), 50.0, CameraKind.FIXED));
		openTab("cameras");
		int remove = context.computeOnClient(mc -> mc.font.width("Remove"));
		click("1: Tower", remove + 20);
		choose("Share it in the zone Home");
		check(zone().cameras().size() == 1 && zone().cameras().getFirst().name().equals("Tower") && zone().cameras().getFirst().yaw() == 10, "shared, were " + zone().cameras());
	}
}
