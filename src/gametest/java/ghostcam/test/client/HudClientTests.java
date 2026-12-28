package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.Keys;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.net.TargetInfoPayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneBroadcast;
import ghostcam.server.ZoneStore;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.SectionPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** What the camera's own HUD says, read from the drawn frame. */
public class HudClientTests implements FabricClientGameTest {
	private static final int RED = 0xFF5555;
	private static final String ALERT = "Body hurt: -3.5, 16.5 health left";

	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	/** Where the body stands, outside every zone. */
	private Vec3 start;
	/** The middle of a loaded zone, far from the body. */
	private Vec3 far;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			Vec3 spawn = context.computeOnClient(mc -> mc.player.position());
			start = new Vec3(SectionPos.blockToSectionCoord(spawn.x) * 16 + 8.5, spawn.y, SectionPos.blockToSectionCoord(spawn.z) * 16 + 8.5);
			far = start.add(608, 0, 0);
			int x = (int) Math.floor(far.x);
			int z = (int) Math.floor(far.z);
			command("forceload add %d %d %d %d".formatted(x - 40, z - 40, x + 40, z + 40));
			command("gamerule natural_health_regeneration false");
			world.getServer().runOnServer(s -> {
				GhostSessions.get(s).setConfigForTest(ServerConfig::defaults);
				var made = ZoneEdits.create(ZoneStore.get(s).registry(), ServerConfig.defaults(), UUID.randomUUID(), "arena",
						Level.OVERWORLD.identifier().toString(), Box3i.of(x - 24, -64, z - 24, x + 23, 100, z + 23));
				check(made instanceof ZoneEdits.Result.Ok, "zone made, was " + made);
				ZoneBroadcast.sendToAll(s);
			});
			// It has no key by default. Simple Voice Chat has H.
			context.runOnClient(mc -> {
				Keys.CLEAN_VIEW.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_F9));
				KeyMapping.resetMapping();
				mc.options.showAutosaveIndicator().set(false);
			});
			context.waitTicks(20);
			reset();
			kit.test("freecamShowsOnlyTheMode", this::freecamShowsOnlyTheMode, this::reset);
			kit.test("whatAPlayerSuffersFromIsShown", this::whatAPlayerSuffersFromIsShown, this::reset);
			kit.test("openChestIsShown", this::openChestIsShown, this::reset);
			kit.test("containerWithoutSlotsIsNoProblem", this::containerWithoutSlotsIsNoProblem, this::reset);
			kit.test("manyHeartsAreCounted", this::manyHeartsAreCounted, this::reset);
			kit.test("newsIsACaption", this::newsIsACaption, this::reset);
			kit.test("firstPersonHasTheHotbar", this::firstPersonHasTheHotbar, this::reset);
			kit.test("playerInfoCanBeTurnedOff", this::playerInfoCanBeTurnedOff, this::reset);
			kit.test("targetIsShown", this::targetIsShown, this::reset);
			kit.test("zoneIsShown", this::zoneIsShown, this::reset);
			kit.test("speedIsShownAfterAChange", this::speedIsShownAfterAChange, this::reset);
			kit.test("endReasonIsShown", this::endReasonIsShown, this::reset);
			kit.test("unknownReasonIsShownAsSent", this::unknownReasonIsShownAsSent, this::reset);
			kit.test("newViewClearsTheEndReason", this::newViewClearsTheEndReason, this::reset);
			kit.test("bodyDamageShowsHealthLeft", this::bodyDamageShowsHealthLeft, this::reset);
			kit.test("secondHitUpdatesTheAlert", this::secondHitUpdatesTheAlert, this::reset);
			kit.test("goldenHeartsCountInAView", this::goldenHeartsCountInAView, this::reset);
			kit.test("hitOutsideAViewIsShown", this::hitOutsideAViewIsShown, this::reset);
			kit.test("healingIsNoAlert", this::healingIsNoAlert, this::reset);
			kit.test("cleanViewHidesEverything", this::cleanViewHidesEverything, this::reset);
			kit.test("nothingIsShownWithTheCameraOff", this::nothingIsShownWithTheCameraOff, this::reset);
			kit.test("crosshairAndEffectsAreHidden", this::crosshairAndEffectsAreHidden, this::reset);
		});
		kit.finish();
	}

	private void reset() {
		context.runOnClient(mc -> {
			CameraRig rig = CameraRig.get();
			for (int i = 0; i < 4 && rig.target().isPresent() && rig.mode() != FollowMode.CHASE; i++) {
				rig.nextMode();
			}
			rig.turnOff();
			SettingsFile.get().set(SettingsFile.get().settings().withPlayerInfo(true));
		});
		world.getServer().runOnServer(s -> {
			for (ServerPlayer player : List.copyOf(s.getPlayerList().getPlayers())) {
				if (player.getGameProfile().name().equals("alice")) {
					s.getPlayerList().remove(player);
				}
			}
		});
		command("kill @e[type=!player]");
		command("effect clear @a");
		command("tp @a %.3f %.3f %.3f 0 0".formatted(start.x, start.y, start.z));
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().setHealth(20));
		waitUntil(mc -> GhostView.get().state().viewing().isEmpty() && mc.level.getChunkSource().hasChunk(
				SectionPos.blockToSectionCoord(start.x), SectionPos.blockToSectionCoord(start.z)) && mc.player.getHealth() == 20, "the body's own view");
		// Longer than a body cannot be hurt again.
		context.waitTicks(25);
		context.runOnClient(mc -> FrameProbe.resetCounts());
	}

	private void command(String command) {
		world.getServer().runCommand(command);
	}

	private void waitUntil(Predicate<Minecraft> what, String expected) {
		for (int i = 0; i < 100; i++) {
			if (context.computeOnClient(what::test)) {
				return;
			}
			context.waitTick();
		}
		check(false, expected + ", texts were " + texts());
	}

	private List<String> texts() {
		return context.computeOnClient(mc -> List.copyOf(FrameProbe.texts.keySet()));
	}

	private List<String> allTexts() {
		return context.computeOnClient(mc -> List.copyOf(FrameProbe.allTexts));
	}

	private void checkTexts(String... expected) {
		check(texts().equals(List.of(expected)), List.of(expected) + ", was " + texts());
	}

	private void waitForText(String text) {
		waitUntil(mc -> FrameProbe.texts.containsKey(text), "'" + text + "'");
	}

	private void cameraOn() {
		context.runOnClient(mc -> CameraRig.get().turnOn());
		context.waitTicks(2);
	}

	private void viewArena() {
		context.runOnClient(mc -> {
			CameraRig.get().turnOn();
			CameraRig.get().setPose(new CameraPose(new Pos(far.x, far.y + 5, far.z), 0, 0));
		});
		waitUntil(mc -> GhostView.get().state().viewing().isPresent(), "viewing the zone");
		context.waitTicks(2);
	}

	private void endView(String reason) {
		world.getServer().runOnServer(s -> GhostSessions.get(s).exit(s.getPlayerList().getPlayers().getFirst(), reason));
	}

	private void hurt(double amount) {
		command("damage @p " + amount);
	}

	private void freecamShowsOnlyTheMode() {
		cameraOn();
		checkTexts("Freecam");
	}

	private void targetIsShown() {
		command("summon pig %.3f %.3f %.3f {NoAI:1b,CustomName:\"Rosa\"}".formatted(start.x + 4, start.y, start.z));
		waitUntil(mc -> pig(mc) != null, "the pig");
		context.runOnClient(mc -> CameraRig.get().follow(pig(mc)));
		context.waitTicks(2);
		checkTexts("Chase: Rosa (Pig)");
		context.getInput().pressKey(Keys.FOLLOW_MODE);
		context.waitTicks(2);
		checkTexts("Orbit: Rosa (Pig)");
		command("kill @e[type=pig]");
		waitForText("Target lost: Rosa (Pig)");
		checkTexts("Target lost: Rosa (Pig)");
		context.runOnClient(mc -> {
			while (CameraRig.get().mode() != FollowMode.CHASE) {
				CameraRig.get().nextMode();
			}
		});
	}

	/** Alice stands in the zone, and the camera follows her. */
	private void followAlice() {
		viewArena();
		world.getServer().runOnServer(s -> {
			var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "alice"), false);
			ServerPlayer player = new ServerPlayer(s, s.overworld(), cookie.gameProfile(), cookie.clientInformation());
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			s.getPlayerList().placeNewPlayer(connection, player, cookie);
			player.setGameMode(GameType.SURVIVAL);
			player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
			player.teleportTo(s.overworld(), far.x, far.y, far.z, Set.of(), 0, 0, true);
			player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
			player.getInventory().setItem(3, new ItemStack(Items.TORCH, 17));
		});
		waitUntil(mc -> alice(mc) != null && alice(mc).position().distanceTo(far) < 0.1, "alice in sight");
		context.runOnClient(mc -> CameraRig.get().follow(alice(mc)));
		context.waitTicks(10);
	}

	private static Entity alice(Minecraft mc) {
		return mc.level.players().stream().filter(p -> p.getName().getString().equals("alice")).findFirst().orElse(null);
	}

	private void whatAPlayerSuffersFromIsShown() {
		followAlice();
		checkTexts("Chase: alice", "Zone: arena");
		command("effect give alice poison 30 0");
		command("effect give alice speed 90 0");
		context.waitTicks(30);
		check(allTexts().stream().anyMatch(t -> t.matches("0:2\\d")) && allTexts().stream().anyMatch(t -> t.matches("1:2\\d")), "time of both effects, was " + allTexts());
		context.takeScreenshot("info-effects");
		command("effect clear alice");
		context.waitTicks(4);
		check(allTexts().stream().noneMatch(t -> t.matches("\\d:\\d\\d")), "all gone, was " + allTexts());
	}

	private void openChestIsShown() {
		followAlice();
		world.getServer().runOnServer(s -> {
			var chest = new SimpleContainer(27);
			chest.setItem(4, new ItemStack(Items.DIAMOND, 12));
			chest.setItem(12, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
			s.getPlayerList().getPlayerByName("alice").openMenu(new SimpleMenuProvider((id, inventory, p) -> ChestMenu.threeRows(id, inventory, chest), Component.literal("Loot")));
		});
		waitUntil(mc -> FrameProbe.allTexts.contains("Loot"), "the chest");
		waitUntil(mc -> FrameProbe.allTexts.contains("12"), "12 diamonds");
		context.waitTicks(12);
		context.takeScreenshot("info-chest");
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayerByName("alice").closeContainer());
		context.waitTicks(14);
		context.waitTicks(2);
		check(!allTexts().contains("Loot"), "closed, was " + allTexts());
	}

	private void containerWithoutSlotsIsNoProblem() {
		followAlice();
		world.getServer().runOnServer(s -> {
			var player = s.getPlayerList().getPlayerByName("alice");
			var info = new TargetInfoPayload(player.getId(), 20, List.of(), 0, List.of(), Optional.of(new TargetInfoPayload.OpenContainer(Component.literal("Nothing"), List.of(), ItemStack.EMPTY, Optional.empty(), List.of(), Optional.empty())));
			s.getPlayerList().getPlayers().stream().filter(p -> p != player).forEach(p -> ServerPlayNetworking.send(p, info));
		});
		waitUntil(mc -> FrameProbe.allTexts.contains("Nothing"), "its title");
	}

	private void manyHeartsAreCounted() {
		followAlice();
		command("attribute alice max_health base set 200");
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayerByName("alice").setHealth(150));
		waitUntil(mc -> FrameProbe.allTexts.contains("75"), "75 hearts");
		context.takeScreenshot("info-many-hearts");
	}

	private void newsIsACaption() {
		followAlice();
		give(new ItemStack(Items.DIRT));
		context.waitTicks(10);
		check(allTexts().equals(List.of("Chase: alice", "Zone: arena")), "nothing about dirt, was " + allTexts());
		give(new ItemStack(Items.COBBLESTONE));
		waitUntil(mc -> FrameProbe.allTexts.contains("alice: Stone Age"), "the advancement");
		give(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
		waitUntil(mc -> FrameProbe.allTexts.contains("alice found Enchanted Golden Apple"), "the find");
		context.waitTicks(70);
		check(allTexts().equals(List.of("Chase: alice", "Zone: arena")), "gone after a while, was " + allTexts());
		world.getServer().runOnServer(s -> GhostSessions.running(s).orElseThrow().news(s.getPlayerList().getPlayerByName("alice"), Component.translatable("ghostcam.info.defeated", "alice", "Ravager")));
		waitUntil(mc -> FrameProbe.allTexts.contains("alice defeated Ravager"), "the kill");
		context.waitTicks(8);
		context.takeScreenshot("info-news");
	}

	private void give(ItemStack stack) {
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayerByName("alice").getInventory().setItem(5, stack));
	}

	private void firstPersonHasTheHotbar() {
		followAlice();
		context.runOnClient(mc -> {
			while (CameraRig.get().mode() != FollowMode.FIRST_PERSON) {
				CameraRig.get().nextMode();
			}
		});
		context.waitTicks(5);
		check(allTexts().contains("17"), "17 torches, was " + allTexts());
		context.takeScreenshot("info-first-person");
	}

	private void playerInfoCanBeTurnedOff() {
		followAlice();
		command("effect give alice poison 30 0");
		context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().withPlayerInfo(false)));
		context.waitTicks(30);
		context.waitTicks(2);
		check(allTexts().equals(List.of("Chase: alice", "Zone: arena")), "only the camera's own, was " + allTexts());
	}

	private static Pig pig(Minecraft mc) {
		for (var entity : mc.level.entitiesForRendering()) {
			if (entity instanceof Pig pig && pig.isAlive()) {
				return pig;
			}
		}
		return null;
	}

	private void zoneIsShown() {
		viewArena();
		checkTexts("Freecam", "Zone: arena");
	}

	private void speedIsShownAfterAChange() {
		cameraOn();
		context.getInput().scroll(1);
		context.waitTicks(3);
		check(texts().size() == 2 && texts().get(1).matches("Speed: [0-9.]+ blocks/s"), "mode and speed, was " + texts());
		context.waitTicks(30);
		check(texts().size() == 2, "still there after 1.6 seconds, was " + texts());
		context.waitTicks(12);
		checkTexts("Freecam");
		context.getInput().scroll(-1);
	}

	private void endReasonIsShown() {
		viewArena();
		endView("turned off by command");
		waitForText("The view was turned off by a command");
		checkTexts("Freecam", "The view was turned off by a command");
		context.waitTicks(90);
		checkTexts("Freecam", "The view was turned off by a command");
		context.waitTicks(15);
		checkTexts("Freecam");
	}

	private void unknownReasonIsShownAsSent() {
		viewArena();
		endView("moon too bright");
		waitForText("moon too bright");
	}

	private void newViewClearsTheEndReason() {
		viewArena();
		endView("moon too bright");
		waitForText("moon too bright");
		context.runOnClient(mc -> GhostView.get().state().askAgain());
		waitForText("Zone: arena");
		checkTexts("Freecam", "Zone: arena");
	}

	private void bodyDamageShowsHealthLeft() {
		viewArena();
		hurt(3.5);
		waitForText(ALERT);
		checkTexts("Freecam", "Zone: arena", ALERT);
		int color = context.computeOnClient(mc -> FrameProbe.texts.get(ALERT));
		check((color & 0xFFFFFF) == RED, "red, was " + Integer.toHexString(color));
		context.waitTicks(90);
		checkTexts("Freecam", "Zone: arena", ALERT);
		context.waitTicks(15);
		checkTexts("Freecam", "Zone: arena");
	}

	private void secondHitUpdatesTheAlert() {
		viewArena();
		hurt(3.5);
		waitForText(ALERT);
		context.waitTicks(60);
		hurt(2);
		waitForText("Body hurt: -2, 14.5 health left");
		checkTexts("Freecam", "Zone: arena", "Body hurt: -2, 14.5 health left");
		context.waitTicks(80);
		checkTexts("Freecam", "Zone: arena", "Body hurt: -2, 14.5 health left");
	}

	/** The server knows what the hit really took; the client's own look at the health does not. */
	private void goldenHeartsCountInAView() {
		viewArena();
		command("effect give @a absorption 60 0");
		context.waitTicks(5);
		hurt(5);
		waitForText("Body hurt: -5, 19 health left");
		context.waitTicks(5);
		checkTexts("Freecam", "Zone: arena", "Body hurt: -5, 19 health left");
	}

	private void hitOutsideAViewIsShown() {
		cameraOn();
		hurt(3.5);
		waitForText(ALERT);
		checkTexts("Freecam", ALERT);
	}

	private void healingIsNoAlert() {
		hurt(3.5);
		context.waitTicks(5);
		cameraOn();
		command("effect give @a instant_health 1 1");
		waitUntil(mc -> mc.player.getHealth() == 20, "healed");
		context.waitTicks(3);
		checkTexts("Freecam");
	}

	private void cleanViewHidesEverything() {
		viewArena();
		hurt(3.5);
		context.getInput().scroll(1);
		waitForText(ALERT);
		context.getInput().pressKey(Keys.CLEAN_VIEW);
		context.waitTicks(2);
		try {
			checkTexts();
		} finally {
			context.getInput().pressKey(Keys.CLEAN_VIEW);
			context.waitTicks(2);
		}
		check(texts().containsAll(List.of("Freecam", "Zone: arena", ALERT)), "all back, was " + texts());
		context.getInput().scroll(-1);
	}

	private void nothingIsShownWithTheCameraOff() {
		cameraOn();
		hurt(3.5);
		waitForText(ALERT);
		context.runOnClient(mc -> CameraRig.get().turnOff());
		context.waitTicks(2);
		checkTexts();
		context.waitTicks(20);
		hurt(1);
		context.waitTicks(5);
		checkTexts();
		cameraOn();
		checkTexts("Freecam");
	}

	private void crosshairAndEffectsAreHidden() {
		command("effect give @a speed 60 0");
		waitUntil(mc -> FrameProbe.effectIcons > 0 && FrameProbe.crosshairs > 0, "Minecraft draws both without the camera");
		cameraOn();
		context.runOnClient(mc -> FrameProbe.resetCounts());
		context.waitTicks(5);
		int crosshairs = context.computeOnClient(mc -> FrameProbe.crosshairs);
		int icons = context.computeOnClient(mc -> FrameProbe.effectIcons);
		check(crosshairs == 0 && icons == 0, "neither, was " + crosshairs + " crosshairs and " + icons + " icons");
	}
}
