package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.target.Targets;
import ghostcam.client.ui.PickerScreen;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneBroadcast;
import ghostcam.server.ZoneStore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.core.SectionPos;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The list of zones, and where the camera arrives when one is chosen. */
public class PickerClientTests implements FabricClientGameTest {
	private static final UUID OWNER = UUID.randomUUID();
	private static final double SAME = 1e-3;
	private static final double ABOVE_GROUND = 3;

	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	/** Where every test starts: on the ground, in the middle of a chunk. */
	private Vec3 start;
	/** The middle of a loaded zone, far from the body. */
	private Vec3 far;
	/** The middle of a zone below the ground, near the body. */
	private Vec3 cave;
	/** The middle of a zone near the body with a hole through the world there. */
	private Vec3 pit;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			Vec3 spawn = context.computeOnClient(mc -> mc.player.position());
			start = new Vec3(SectionPos.blockToSectionCoord(spawn.x) * 16 + 8.5, spawn.y, SectionPos.blockToSectionCoord(spawn.z) * 16 + 8.5);
			far = start.add(608, 0, 0);
			cave = start.add(32, 0, 0);
			pit = start.add(-32, 0, 0);
			int x = block(far.x);
			int z = block(far.z);
			command("forceload add %d %d %d %d".formatted(x - 40, z - 40, x + 40, z + 40));
			command("fill %1$d -64 %2$d %1$d %3$d %2$d air".formatted(block(pit.x), block(pit.z), block(start.y) - 1));
			// Mobs are rows too.
			command("gamerule spawn_mobs false");
			command("kill @e[type=!player]");
			config(ServerConfig.defaults());
			makeZone("far", Level.OVERWORLD, far, 24, -64, 100);
			makeZone("near", Level.OVERWORLD, start, 8, -64, 100);
			makeZone("cave", Level.OVERWORLD, cave, 8, -64, block(start.y) - 2);
			makeZone("pit", Level.OVERWORLD, pit, 8, -64, 100);
			makeZone("hell", Level.NETHER, start, 8, 0, 200);
			context.waitTicks(20);
			reset();
			kit.test("keyOpensTheList", this::keyOpensTheList, this::reset);
			kit.test("listShowsOnlyThisDimension", this::listShowsOnlyThisDimension, this::reset);
			kit.test("everyTabHasItsOwnRows", this::everyTabHasItsOwnRows, this::reset);
			kit.test("mobsAreFiltered", this::mobsAreFiltered, this::reset);
			kit.test("listReopensOnTheLastTab", this::listReopensOnTheLastTab, this::reset);
			kit.test("choosingAZoneEntersIt", this::choosingAZoneEntersIt, this::reset);
			kit.test("enterKeyChooses", this::enterKeyChooses, this::reset);
			kit.test("searchFiltersRows", this::searchFiltersRows, this::reset);
			kit.test("searchSurvivesAResize", this::searchSurvivesAResize, this::reset);
			kit.test("noZonesShowsAMessage", this::noZonesShowsAMessage, this::reset);
			kit.test("listFollowsTheServer", this::listFollowsTheServer, this::reset);
			kit.test("refusedZoneIsAskedAgain", this::refusedZoneIsAskedAgain, this::reset);
			kit.test("nearZoneIsEnteredAboveTheGround", this::nearZoneIsEnteredAboveTheGround, this::reset);
			kit.test("movedCameraIsLeftAlone", this::movedCameraIsLeftAlone, this::reset);
			kit.test("caveZoneIsEnteredInTheMiddle", this::caveZoneIsEnteredInTheMiddle, this::reset);
			kit.test("withoutGroundItStaysInTheMiddle", this::withoutGroundItStaysInTheMiddle, this::reset);
			kit.test("underACeilingItStaysInTheMiddle", this::underACeilingItStaysInTheMiddle, this::reset);
		});
		kit.finish();
	}

	private static int block(double coordinate) {
		return (int) Math.floor(coordinate);
	}

	private void config(ServerConfig config) {
		world.getServer().runOnServer(s -> GhostSessions.get(s).setConfigForTest(() -> config));
	}

	/** Reaches {@code half} blocks from the middle, so 8 is one chunk. */
	private void makeZone(String id, ResourceKey<Level> dimension, Vec3 middle, int half, int minY, int maxY) {
		int x = block(middle.x);
		int z = block(middle.z);
		world.getServer().runOnServer(s -> {
			var made = ZoneEdits.create(ZoneStore.get(s).registry(), ServerConfig.defaults(), OWNER, id,
					dimension.identifier().toString(), Box3i.of(x - half, minY, z - half, x + half - 1, maxY, z + half - 1));
			check(made instanceof ZoneEdits.Result.Ok, "zone made, was " + made);
			ZoneBroadcast.sendToAll(s);
		});
	}

	private void reset() {
		context.setScreen(() -> null);
		context.runOnClient(mc -> CameraRig.get().turnOff());
		world.getServer().runOnServer(s -> {
			GhostSessions.get(s).exit(s.getPlayerList().getPlayers().getFirst(), "test over");
			ZoneBroadcast.sendToAll(s);
		});
		config(ServerConfig.defaults());
		command("gamemode survival @a");
		command("tp @a %.3f %.3f %.3f 0 0".formatted(start.x, start.y, start.z));
		context.waitFor(mc -> mc.level.dimension() == Level.OVERWORLD && mc.player.position().distanceTo(start) < 0.1 && hasChunkAt(mc, start) && mc.player.onGround());
		context.waitTicks(5);
	}

	private void command(String command) {
		world.getServer().runCommand(command);
	}

	private static boolean hasChunkAt(Minecraft mc, Vec3 pos) {
		return mc.level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.x), SectionPos.blockToSectionCoord(pos.z));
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

	private void waitForView(String zone) {
		waitUntil(mc -> GhostView.get().state().viewing().filter(z -> z.id().equals(zone)).isPresent(), "viewing " + zone);
	}

	private CameraPose camera() {
		return context.computeOnClient(mc -> CameraRig.get().pose());
	}

	private void checkCameraAt(double x, double y, double z) {
		check(context.computeOnClient(mc -> CameraRig.get().active()), "camera on");
		Pos p = camera().pos();
		check(Math.abs(p.x() - x) < SAME && Math.abs(p.y() - y) < SAME && Math.abs(p.z() - z) < SAME, "camera at " + x + " " + y + " " + z + ", was " + p);
	}

	private void enter(String zone) {
		context.runOnClient(mc -> CameraRig.get().enterZone(GhostView.get().state().zones().stream().filter(z -> z.id().equals(zone)).findFirst().orElseThrow()));
	}

	private void openList() {
		context.getInput().pressKey(InputConstants.KEY_J);
		context.waitTicks(2);
		check(context.computeOnClient(mc -> mc.gui.screen() instanceof PickerScreen), "the list is open");
		ClientTestKit.tab(context, "zones");
	}

	private static Optional<ObjectSelectionList<?>> list(Minecraft mc) {
		for (var child : mc.gui.screen().children()) {
			if (child instanceof ObjectSelectionList<?> list) {
				return Optional.of(list);
			}
		}
		return Optional.empty();
	}

	private static String label(ObjectSelectionList.Entry<?> row) {
		return row.getNarration().getString().replace("Selected: ", "");
	}

	private List<String> rows() {
		return context.computeOnClient(mc -> list(mc).map(l -> l.children().stream().map(PickerClientTests::label).toList()).orElse(List.of("no list")));
	}

	private List<String> messages() {
		return context.computeOnClient(mc -> mc.gui.screen().children().stream()
				.filter(c -> c instanceof StringWidget w && Widgets.visible(w)).map(c -> ((StringWidget) c).getMessage().getString()).toList());
	}

	private void click(String row) {
		double[] at = context.computeOnClient(mc -> {
			var entry = list(mc).orElseThrow().children().stream().filter(e -> label(e).equals(row)).findFirst().orElseThrow();
			double scale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
			return new double[] {entry.getContentXMiddle() * scale, entry.getContentYMiddle() * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
	}

	private void keyOpensTheList() {
		openList();
		check(!context.computeOnClient(Minecraft::isPaused), "the world goes on");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
		check(context.computeOnClient(mc -> mc.gui.screen() == null), "closed");
		check(!context.computeOnClient(mc -> CameraRig.get().active()), "looking at the list changes nothing");
	}

	private void listShowsOnlyThisDimension() {
		openList();
		check(rows().stream().sorted().toList().equals(List.of("cave", "far", "near", "pit")), "the four zones of the overworld, were " + rows());
		check(messages().stream().noneMatch(m -> m.equals("No zones here")), "no message, were " + messages());
	}

	private void everyTabHasItsOwnRows() {
		openList();
		context.getInput().typeChars("ne");
		context.waitTick();
		check(rows().equals(List.of("near")), "the zone found, was " + rows());
		ClientTestKit.tab(context, "players");
		check(rows().isEmpty() && messages().contains("Nothing found"), "the search goes on in the next tab, were " + rows() + messages());
		context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
		context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
		context.waitTick();
		check(rows().isEmpty() && messages().contains("No other players in sight"), "typing still searches, were " + rows() + messages());
		ClientTestKit.tab(context, "cameras");
		check(rows().isEmpty() && messages().contains("No saved cameras"), "no cameras, were " + rows() + messages());
		ClientTestKit.tab(context, "mobs");
		check(rows().isEmpty() && messages().contains("No mobs in sight"), "no mobs, were " + rows() + messages());
		ClientTestKit.tab(context, "zones");
		check(rows().size() == 4, "the zones again, were " + rows());
		check(context.computeOnClient(mc -> mc.gui.screen().children().stream()
				.filter(c -> c instanceof Button b && !b.active).map(c -> ((Button) c).getMessage().getString()).toList()).equals(List.of("Zones")), "only the open tab cannot be pressed");
	}

	/** Clicks a filter, and checks which mobs are left, by name. */
	private void filter(String name, String... left) {
		double[] at = context.computeOnClient(mc -> {
			String label = Language.getInstance().getOrDefault("ghostcam.picker.filter." + name);
			var box = mc.gui.screen().children().stream().filter(c -> c instanceof Checkbox b && b.getMessage().getString().equals(label)).map(Checkbox.class::cast).findFirst().orElseThrow();
			check(box.getX() >= 0 && box.getRight() <= mc.gui.screen().width, label + " is on the screen");
			double scale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
			return new double[] {(box.getX() + 8) * scale, (box.getY() + box.getHeight() / 2.0) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		check(rows().stream().sorted().toList().equals(List.of(left)), name + ": " + List.of(left) + ", were " + rows());
	}

	private void mobsAreFiltered() {
		command("summon husk %.1f %.1f %.1f {NoAI:1b}".formatted(start.x, start.y, start.z + 4));
		command("summon creeper %.1f %.1f %.1f {NoAI:1b,PersistenceRequired:1b}".formatted(start.x + 2, start.y, start.z + 4));
		command("summon husk %.1f %.1f %.1f {NoAI:1b,CustomName:\"Bob\"}".formatted(start.x - 2, start.y, start.z + 4));
		command("summon cow %.1f %.1f %.1f {NoAI:1b}".formatted(start.x + 4, start.y, start.z + 4));
		openList();
		ClientTestKit.tab(context, "mobs");
		waitUntil(mc -> Targets.mobs("").size() == 4, "four mobs");
		// Filled again, as it was opened before they were there.
		ClientTestKit.tab(context, "players");
		ClientTestKit.tab(context, "mobs");
		check(rows().size() == 4, "all of them, were " + rows());
		filter("hostile", "Bob (Husk)", "Creeper", "Husk");
		context.takeScreenshot("mobs-hostile");
		filter("stays", "Creeper");
		filter("passive", "Cow", "Creeper");
		filter("hostile", "Cow");
		filter("passive", "Cow", "Creeper");
		filter("stays", "Bob (Husk)", "Cow", "Creeper", "Husk");
		filter("named", "Bob (Husk)");
		filter("passive");
		check(messages().contains("Nothing found"), "nothing found, were " + messages());
		ClientTestKit.tab(context, "zones");
		check(rows().size() == 4, "zones are not filtered, were " + rows());
		ClientTestKit.tab(context, "mobs");
		filter("passive", "Bob (Husk)");
		filter("named", "Bob (Husk)", "Cow", "Creeper", "Husk");
		command("kill @e[type=!player]");
		context.waitTicks(25);
	}

	private void listReopensOnTheLastTab() {
		openList();
		ClientTestKit.tab(context, "mobs");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
		context.getInput().pressKey(InputConstants.KEY_J);
		context.waitTicks(2);
		check(messages().contains("No mobs in sight"), "mobs again, were " + messages());
	}

	private void choosingAZoneEntersIt() {
		command("tp @a %.3f %.3f %.3f 30 40".formatted(start.x, start.y, start.z));
		waitUntil(mc -> mc.player.getXRot() > 39, "body looks down");
		openList();
		click("far");
		check(context.computeOnClient(mc -> mc.gui.screen() == null), "list closed");
		waitForView("far");
		waitUntil(mc -> Math.abs(CameraRig.get().pose().pos().y() - start.y - ABOVE_GROUND) < SAME, "camera above the ground");
		checkCameraAt(block(far.x), start.y + ABOVE_GROUND, block(far.z));
		check(camera().pitch() == 0, "looks level, was " + camera());
		check(Math.abs(camera().yaw() - 30) < 0.1, "looks the way the body does, was " + camera());
	}

	private void enterKeyChooses() {
		openList();
		context.getInput().typeChars("near");
		context.waitTick();
		context.getInput().pressKey(InputConstants.KEY_TAB);
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTick();
		check(context.computeOnClient(mc -> mc.gui.screen() == null), "list closed");
		waitForView("near");
	}

	private void searchFiltersRows() {
		openList();
		context.getInput().typeChars("EA");
		context.waitTick();
		check(rows().equals(List.of("near")), "near only, was " + rows());
		context.getInput().typeChars("x");
		context.waitTick();
		check(rows().isEmpty(), "none, was " + rows());
		check(messages().contains("Nothing found") && !messages().contains("No zones here"), "nothing found, were " + messages());
		context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
		context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
		context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
		context.waitTick();
		check(rows().size() == 4, "all again, was " + rows());
		check(!messages().contains("Nothing found"), "message gone, were " + messages());
	}

	private void searchSurvivesAResize() {
		openList();
		context.getInput().typeChars("nea");
		context.waitTick();
		context.runOnClient(mc -> mc.gui.screen().resize(300, 200));
		context.waitTick();
		check(rows().equals(List.of("near")), "still near only, was " + rows());
	}

	private void noZonesShowsAMessage() {
		context.runOnClient(mc -> GhostView.get().state().zones(List.of()));
		openList();
		check(rows().isEmpty(), "no rows, were " + rows());
		check(messages().contains("No zones here"), "told so, were " + messages());
	}

	private void listFollowsTheServer() {
		openList();
		makeZone("late", Level.OVERWORLD, start.add(0, 0, 100), 8, -64, 100);
		waitUntil(mc -> GhostView.get().state().zones().size() == 6, "the client knows");
		context.waitTicks(2);
		boolean added = rows().contains("late");
		world.getServer().runOnServer(s -> {
			var removed = ZoneEdits.remove(ZoneStore.get(s).registry(), OWNER, "late");
			check(removed instanceof ZoneEdits.Result.Ok, "zone removed, was " + removed);
			ZoneBroadcast.sendToAll(s);
		});
		waitUntil(mc -> GhostView.get().state().zones().size() == 5, "the client knows");
		context.waitTicks(2);
		check(added, "new zone shown");
		check(rows().size() == 4 && !rows().contains("late"), "removed zone gone, were " + rows());
	}

	private void refusedZoneIsAskedAgain() {
		var d = ServerConfig.defaults();
		config(new ServerConfig(true, d.createZones(), d.useGhost(), d.maxZoneChunks(), d.wholeZoneMaxChunks(), 0));
		enter("far");
		waitUntil(mc -> GhostView.get().state().endReason().equals(Optional.of("viewer limit")), "refused");
		config(d);
		context.waitTicks(20);
		check(GhostView.get().state().viewing().isEmpty(), "not asked by itself");
		enter("far");
		waitForView("far");
	}

	private void nearZoneIsEnteredAboveTheGround() {
		enter("near");
		context.waitTicks(3);
		checkCameraAt(block(start.x), start.y + ABOVE_GROUND, block(start.z));
	}

	private void movedCameraIsLeftAlone() {
		Pos moved = new Pos(far.x + 5, start.y + 30, far.z);
		enter("far");
		context.runOnClient(mc -> CameraRig.get().setPose(new CameraPose(moved, 0, 0)));
		waitForView("far");
		waitUntil(mc -> hasChunkAt(mc, far), "chunks of far");
		context.waitTicks(5);
		checkCameraAt(moved.x(), moved.y(), moved.z());
	}

	private void caveZoneIsEnteredInTheMiddle() {
		enter("cave");
		context.waitTicks(5);
		checkCameraAt(block(cave.x), (-64 + block(start.y) - 1) / 2.0, block(cave.z));
	}

	private void withoutGroundItStaysInTheMiddle() {
		enter("pit");
		context.waitTicks(5);
		checkCameraAt(block(pit.x), 18.5, block(pit.z));
	}

	/** The highest block of the Nether is its roof, with nothing to see above it. */
	private void underACeilingItStaysInTheMiddle() {
		command("gamemode spectator @a");
		command("execute in minecraft:the_nether run tp @a %.3f 100 %.3f 0 0".formatted(start.x, start.z));
		waitUntil(mc -> mc.level.dimension() == Level.NETHER && hasChunkAt(mc, start), "in the Nether");
		context.waitTicks(5);
		enter("hell");
		context.waitTicks(5);
		checkCameraAt(block(start.x), 100.5, block(start.z));
	}
}
