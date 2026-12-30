package ghostcam.test.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.Keys;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.ui.CameraHud;
import ghostcam.client.ui.PlayerInfo;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.director.Shot;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.run.RunClock;
import ghostcam.core.zone.Area;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.net.OwnScreenPayload;
import ghostcam.net.TargetInfoPayload;
import ghostcam.net.TargetRunPayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.MenuMemory;
import ghostcam.server.ZoneBroadcast;
import ghostcam.server.ZoneStore;
import io.netty.channel.embedded.EmbeddedChannel;
import java.awt.Color;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CrafterMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.LecternMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
//? if >=26
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static ghostcam.test.client.ClientTestKit.check;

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
			kit.test("effectsAreNotUnderThePanel", this::effectsAreNotUnderThePanel, this::reset);
			kit.test("effectsAreCalm", this::effectsAreCalm, this::reset);
			kit.test("airAndHungerOnlyInNeed", this::airAndHungerOnlyInNeed, this::reset);
			kit.test("barsKeepTheirSide", this::barsKeepTheirSide, this::reset);
			kit.test("totemHasItsShow", this::totemHasItsShow, this::reset);
			kit.test("advancementIsAToast", this::advancementIsAToast, this::reset);
			kit.test("toastIsNotOverThePanel", this::toastIsNotOverThePanel, this::reset);
			kit.test("toolsAreTold", this::toolsAreTold, this::reset);
			kit.test("noToastWithoutPlayerInfo", this::noToastWithoutPlayerInfo, this::reset);
			kit.test("findIsToldOnce", this::findIsToldOnce, this::reset);
			kit.test("runIsTimedFromRoomToRoom", this::runIsTimedFromRoomToRoom, this::resetRooms);
			kit.test("timerHasManyLooks", this::timerHasManyLooks, this::resetRooms);
			kit.test("timerGrowsLittleByLittle", this::timerGrowsLittleByLittle, this::reset);
			kit.test("signIsOfAnyWood", this::signIsOfAnyWood, this::resetRooms);
			kit.test("deathEndsTheRun", this::deathEndsTheRun, this::resetRooms);
			kit.test("runTimerIsUnderBossBarsAndCanBeOff", this::runTimerIsUnderBossBarsAndCanBeOff, this::resetRooms);
			kit.test("pickupsAreCounted", this::pickupsAreCounted, this::reset);
			kit.test("deathHasACard", this::deathHasACard, this::reset);
			kit.test("noToastOverTheDeathCard", this::noToastOverTheDeathCard, this::reset);
			kit.test("huntersShotStillTellsOfThePrey", this::huntersShotStillTellsOfThePrey, this::resetDirector);
			kit.test("opponentIsShownIfWanted", this::opponentIsShownIfWanted, this::reset);
			kit.test("clicksOfTheScreenAreHeard", this::clicksOfTheScreenAreHeard, this::reset);
			kit.test("openChestIsShown", this::openChestIsShown, this::reset);
			kit.test("everyWorkstationIsShown", this::everyWorkstationIsShown, this::reset);
			kit.test("offersSayTheirLevel", this::offersSayTheirLevel, this::reset);
			kit.test("lecternPageIsShown", this::lecternPageIsShown, this::reset);
			kit.test("ownInventoryIsShown", this::ownInventoryIsShown, this::reset);
			kit.test("beaconTradesAndMountsAreShown", this::beaconTradesAndMountsAreShown, this::reset);
			kit.test("lockedSlotsAreShown", this::lockedSlotsAreShown, this::reset);
			kit.test("itemsHaveANote", this::itemsHaveANote, this::reset);
			kit.test("bundlesShowWhatIsInThem", this::bundlesShowWhatIsInThem, this::reset);
			kit.test("slotAndPageAreToldToTheServer", this::slotAndPageAreToldToTheServer, this::reset);
			kit.test("heldMapIsShownFromOutside", this::heldMapIsShownFromOutside, this::reset);
			kit.test("openInventoryIsToldToTheServer", this::openInventoryIsToldToTheServer, this::reset);
			kit.test("containerWithoutSlotsIsNoProblem", this::containerWithoutSlotsIsNoProblem, this::reset);
			kit.test("manyHeartsAreCounted", this::manyHeartsAreCounted, this::reset);
			kit.test("madeThingsAreNoFinds", this::madeThingsAreNoFinds, this::reset);
			kit.test("captionIsNotOverThePanel", this::captionIsNotOverThePanel, this::reset);
			kit.test("eachPopupHasItsOwnSwitch", this::eachPopupHasItsOwnSwitch, this::reset);
			kit.test("bodyHurtCanBeOff", this::bodyHurtCanBeOff, this::reset);
			kit.test("heartsCanAlwaysBeThere", this::heartsCanAlwaysBeThere, this::reset);
			kit.test("effectsCanBeBrief", this::effectsCanBeBrief, this::reset);
			kit.test("edgesCanBeOff", this::edgesCanBeOff, this::reset);
			kit.test("newsIsAToast", this::newsIsAToast, this::reset);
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
			kit.test("bodyHurtIsToldWithoutTheTexts", this::bodyHurtIsToldWithoutTheTexts, this::reset);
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
			SettingsFile.get().set(ClientTestKit.EVERYTHING);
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
		followAlice(false);
	}

	/** With the director from the start, which then says whom it films. */
	private void followAlice(boolean directed) {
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
		context.runOnClient(mc -> {
			CameraRig.get().follow(alice(mc));
			if (directed) {
				AutoDirector.get().toggle();
			}
		});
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

	private double effectAt() {
		context.runOnClient(mc -> FrameProbe.textAt.clear());
		context.waitTicks(2);
		return context.computeOnClient(mc -> FrameProbe.textAt.entrySet().stream().filter(e -> e.getKey().matches("\\d:\\d\\d")).findFirst().orElseThrow().getValue());
	}

	private void effectsAreNotUnderThePanel() {
		followAlice();
		command("effect give alice speed 90 0");
		context.waitTicks(20);
		double before = effectAt();
		wears(p -> p.openMenu(new SimpleMenuProvider((id, inventory, q) -> ChestMenu.threeRows(id, inventory), Component.literal("Loot"))));
		waitUntil(mc -> FrameProbe.allTexts.contains("Loot"), "the chest");
		context.waitTicks(12);
		context.takeScreenshot("info-effects-chest");
		check(effectAt() < 0.5 && Math.abs(effectAt() - before) < 0.02, "at her left, as the chest is at the right, was " + effectAt() + ", before " + before);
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

	private void info(UnaryOperator<ClientSettings> change) {
		context.runOnClient(mc -> SettingsFile.get().set(change.apply(SettingsFile.get().settings())));
	}

	private boolean drawn(String sprite) {
		return context.computeOnClient(mc -> FrameProbe.sprites.contains(sprite));
	}

	private boolean clock() {
		return allTexts().stream().anyMatch(t -> t.matches("\\d:\\d\\d"));
	}

	private void effectsAreCalm() {
		followAlice();
		command("effect give alice speed 90 0");
		context.waitTicks(20);
		check(clock() && drawn("mob_effect/speed"), "its time at first, was " + allTexts());
		context.waitTicks(90);
		check(!clock() && drawn("mob_effect/speed"), "then only a sign that it lasts, was " + allTexts());
		context.takeScreenshot("info-effects-calm");
		command("effect give alice speed 90 1");
		context.waitTicks(12);
		check(clock(), "its time again when it changes");
		command("effect clear alice");
		command("effect give alice speed 9 0");
		context.waitTicks(90);
		check(clock(), "its time at the end, was " + allTexts());
		info(i -> i.withEffects(ClientSettings.Effects.OFF));
		context.waitTicks(12);
		check(!drawn("mob_effect/speed"), "turned off");
	}

	private void airAndHungerOnlyInNeed() {
		followAlice();
		check(!drawn("hud/food_full") && !drawn("hud/air"), "nothing without need");
		wears(p -> p.getFoodData().setFoodLevel(5));
		context.waitTicks(15);
		check(drawn("hud/food_half") && drawn("hud/food_empty"), "hungry");
		wears(p -> p.setAirSupply(130));
		context.waitTicks(15);
		check(drawn("hud/air") && drawn("hud/air_empty"), "short of air");
		wears(p -> p.hurtServer(p.level(), p.damageSources().generic(), 3));
		context.waitTicks(12);
		context.takeScreenshot("info-air-and-hunger");
		wears(p -> {
			p.setAirSupply(p.getMaxAirSupply());
			p.getFoodData().setFoodLevel(16);
		});
		context.waitTicks(30);
		check(!drawn("hud/air") && drawn("hud/food_full"), "eaten: still there for a moment");
		context.waitTicks(60);
		check(!drawn("hud/food_full"), "and gone");
		wears(p -> p.getFoodData().setFoodLevel(3));
		info(i -> i.with(Toggle.AIR_AND_HUNGER, false));
		context.waitTicks(15);
		check(!drawn("hud/food_empty"), "turned off");
	}

	/** An open chest must not send them from one side of her to the other and back. */
	private void barsKeepTheirSide() {
		followAlice();
		wears(p -> p.getFoodData().setFoodLevel(5));
		context.waitTicks(15);
		check(drawn("hud/food_empty"), "hungry");
		double at = foodAt();
		for (int i = 0; i < 2; i++) {
			wears(p -> p.openMenu(new SimpleMenuProvider((id, inventory, q) -> ChestMenu.threeRows(id, inventory), Component.literal("Loot"))));
			waitUntil(mc -> FrameProbe.allTexts.contains("Loot"), "the chest");
			foodStays(at, "with the chest open");
			context.takeScreenshot("info-hunger-chest");
			wears(ServerPlayer::closeContainer);
			foodStays(at, "with the chest closed");
		}
		context.runOnClient(mc -> PlayerInfo.get().cut());
		foodStays(at, "after a cut");
	}

	private double foodAt() {
		return context.computeOnClient(mc -> FrameProbe.spriteAt.get("hud/food_empty"));
	}

	private void foodStays(double at, String when) {
		for (int i = 0; i < 16; i++) {
			context.waitTick();
			check(drawn("hud/food_empty") && Math.abs(foodAt() - at) < 0.02, "still at " + at + " " + when + ", was " + foodAt());
		}
	}

	private boolean totemDrawn() {
		return context.computeOnClient(mc -> FrameProbe.textures.contains("textures/item/totem_of_undying.png"));
	}

	/** Seen from outside and through her eyes. */
	private void totemHasItsShow() {
		followAlice();
		for (String view : List.of("outside", "eyes")) {
			wears(p -> p.level().broadcastEntityEvent(p, EntityEvent.PROTECTED_FROM_DEATH));
			waitUntil(mc -> FrameProbe.textures.contains("textures/item/totem_of_undying.png"), "the totem from " + view);
			check(allTexts().stream().noneMatch(t -> t.contains("totem")), "no words, were " + allTexts());
			for (int i = 0; i < 8; i++) {
				context.takeScreenshot("info-totem-" + view + "-" + i);
				context.waitTicks(6);
			}
			context.waitTicks(20);
			check(!totemDrawn(), "over");
			context.runOnClient(mc -> {
				while (CameraRig.get().mode() != FollowMode.FIRST_PERSON) {
					CameraRig.get().nextMode();
				}
			});
			context.waitTicks(5);
		}
		info(i -> i.with(Toggle.TOTEM, false));
		wears(p -> p.level().broadcastEntityEvent(p, EntityEvent.PROTECTED_FROM_DEATH));
		context.waitTicks(8);
		check(!totemDrawn(), "turned off");
	}

	private void advancementIsAToast() {
		followAlice();
		for (var panel : ClientSettings.Panel.values()) {
			context.runOnClient(mc -> {
				SettingsFile.get().set(SettingsFile.get().settings().withStyle(panel));
				FrameProbe.sounds.clear();
			});
			advance("story/mine_stone");
			advance("nether/all_effects");
			waitUntil(mc -> FrameProbe.allTexts.contains("Stone Age") && FrameProbe.allTexts.contains("How Did We Get Here?"), "both, were " + allTexts());
			check(allTexts().contains("Advancement Made!") && allTexts().contains("Challenge Complete!"), "what they are, were " + allTexts());
			check(allTexts().stream().noneMatch(t -> t.startsWith("alice: ")), "no caption, were " + allTexts());
			context.waitTicks(10);
			context.takeScreenshot("info-toast-" + panel.name().toLowerCase(java.util.Locale.ROOT));
			check(context.computeOnClient(mc -> FrameProbe.sounds.contains("ui.toast.challenge_complete")), "it is heard");
			context.waitTicks(110);
			check(!allTexts().contains("Stone Age"), "gone after a while, were " + allTexts());
		}
	}

	private void toastIsNotOverThePanel() {
		followAlice(true);
		wears(p -> p.openMenu(new SimpleMenuProvider((id, inventory, q) -> ChestMenu.threeRows(id, inventory), Component.literal("A chest with quite a long name on it"))));
		waitUntil(mc -> FrameProbe.allTexts.contains("A chest with quite a long name on it"), "the chest");
		context.waitTicks(10);
		advance("nether/all_effects");
		context.waitTicks(14);
		context.takeScreenshot("info-toast-chest");
		double end = context.computeOnClient(mc -> FrameProbe.textAt.get("How Did We Get Here?") + (double) mc.font.width("How Did We Get Here?") / mc.getWindow().getGuiScaledWidth());
		double panel = context.computeOnClient(mc -> FrameProbe.textAt.get("A chest with quite a long name on it"));
		check(end < panel - 0.02, "beside it, was to " + end + ", the panel from " + panel);
		check(context.computeOnClient(mc -> FrameProbe.textY.get("alice") > FrameProbe.textY.get("How Did We Get Here?") + 12), "the caption is below it");
	}

	private void advance(String name) {
		wears(p -> {
			var advancement = p.level().getServer().getAdvancements().get(Identifier.withDefaultNamespace(name));
			for (String criterion : advancement.value().criteria().keySet()) {
				p.getAdvancements().revoke(advancement, criterion);
			}
			for (String criterion : advancement.value().criteria().keySet()) {
				p.getAdvancements().award(advancement, criterion);
			}
		});
	}

	private void toolsAreTold() {
		followAlice();
		tool(1000);
		context.waitTicks(10);
		tool(1500);
		waitUntil(mc -> FrameProbe.allTexts.contains("About to Break") && FrameProbe.allTexts.contains("Diamond Pickaxe"), "the warning, was " + allTexts());
		context.waitTicks(8);
		context.takeScreenshot("info-tool");
		wears(p -> p.level().broadcastEntityEvent(p, EntityEvent.MAINHAND_BREAK));
		waitUntil(mc -> FrameProbe.allTexts.contains("Broken!"), "the end of it, was " + allTexts());
	}

	private void noToastWithoutPlayerInfo() {
		followAlice();
		context.runOnClient(mc -> {
			SettingsFile.get().set(SettingsFile.get().settings().with(Toggle.PLAYER_INFO, false));
			FrameProbe.sounds.clear();
		});
		give(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
		context.waitTicks(20);
		check(context.computeOnClient(mc -> FrameProbe.sounds.stream().noneMatch(s -> s.startsWith("ui.toast"))), "nothing is heard of what is not shown");
	}

	/** It is seen on the ground and in the hotbar. */
	private void findIsToldOnce() {
		followAlice();
		finds(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
		context.waitTicks(20);
		check(allTexts().stream().filter(t -> t.equals("Rare Find!")).count() == 1, "one toast, were " + allTexts());
	}

	private static final String CLOCK = "\\d+:\\d\\d";

	private ZoneEdits.Result arena(MinecraftServer s, ZoneEdit edit) {
		return ZoneEdits.apply(ZoneStore.get(s).registry(), ServerConfig.defaults(), new UUID(0, 0), true, edit);
	}

	/** Two rooms with a corridor between them that belongs to neither. */
	private void rooms() {
		world.getServer().runOnServer(s -> {
			for (int room = 0; room < 2; room++) {
				int x = (int) Math.floor(far.x) + 4 + 5 * room;
				var box = Box3i.of(x, (int) Math.floor(far.y) - 1, (int) Math.floor(far.z) - 2, x + 2, (int) Math.floor(far.y) + 3, (int) Math.floor(far.z) + 2);
				var made = arena(s, new ZoneEdit.PutArea("arena", new Area("", "Room " + room, List.of(box), List.of())));
				check(made instanceof ZoneEdits.Result.Ok, "a room, was " + made);
				made = arena(s, new ZoneEdit.TimeRuns("arena", Optional.of("room_" + room), true));
				check(made instanceof ZoneEdits.Result.Ok, "timed, was " + made);
			}
		});
	}

	private void resetRooms() {
		world.getServer().runOnServer(s -> {
			arena(s, new ZoneEdit.RemoveArea("arena", "room_0"));
			arena(s, new ZoneEdit.RemoveArea("arena", "room_1"));
		});
		command("bossbar remove test:bar");
		reset();
	}

	private void goes(double x) {
		wears(p -> p.teleportTo(p.level(), far.x + x, far.y, far.z, Set.of(), 0, 0, true));
	}

	private boolean says(String pattern) {
		return allTexts().stream().anyMatch(t -> t.matches(pattern));
	}

	private void runIsTimedFromRoomToRoom() {
		rooms();
		followAlice();
		context.waitTicks(10);
		check(!says(CLOCK), "none in the lobby, were " + allTexts());
		goes(5);
		context.waitTicks(50);
		check(says("0:02") && allTexts().stream().filter(t -> t.matches(CLOCK)).count() == 1, "it runs, were " + allTexts());
		context.takeScreenshot("info-run");
		goes(7.5);
		for (int i = 0; i < 40; i++) {
			context.waitTick();
			check(says(CLOCK) && !says(CLOCK + "\\.\\d\\d"), "it goes on in the corridor, were " + allTexts());
		}
		goes(10);
		context.waitTicks(30);
		check(says("0:0[56]"), "and in the next room, were " + allTexts());
		goes(0);
		waitUntil(mc -> FrameProbe.allTexts.stream().anyMatch(t -> t.matches("0:0[67]\\.\\d\\d")), "the result");
		context.waitTicks(12);
		context.takeScreenshot("info-run-finished");
		context.waitTicks(220);
		check(!says(CLOCK + ".*"), "gone after a while, were " + allTexts());
	}

	private void timerHasManyLooks() {
		rooms();
		followAlice();
		var marks = Map.of(ClientSettings.TimerLook.SIGN, "textures/block/warped_planks.png", ClientSettings.TimerLook.CLOCK, "textures/item/clock_", ClientSettings.TimerLook.SCULK, "textures/block/sculk.png");
		for (var look : ClientSettings.TimerLook.values()) {
			String name = look.name().toLowerCase(Locale.ROOT);
			context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().withTimerLook(look)));
			goes(5);
			context.waitTicks(8);
			context.takeScreenshot("timer-" + name + "-begins");
			context.waitTicks(37);
			// Every digit of the counter is by itself.
			boolean counter = look == ClientSettings.TimerLook.COUNTER;
			check(says(counter ? "2" : "0:02") && says(CLOCK) != counter, name + " runs, were " + allTexts());
			check(marks.entrySet().stream().allMatch(m -> marked(m.getValue()) == (m.getKey() == look)), name + " looks like itself");
			context.takeScreenshot("timer-" + name);
			goes(0);
			waitUntil(mc -> FrameProbe.allTexts.stream().anyMatch(t -> t.matches(counter ? "\\." : CLOCK + "\\.\\d\\d")), "the result of " + name);
			context.waitTicks(14);
			context.takeScreenshot("timer-" + name + "-finished");
			// Whoever is back sooner goes on with the same run.
			context.waitTicks(RunClock.SHOWN);
		}
	}

	/** Tells the viewer of a run that alice does not do. */
	private void tellRun(RunClock.State state, int ticks) {
		world.getServer().runOnServer(s -> {
			var viewer = s.getPlayerList().getPlayers().stream().filter(p -> !p.getGameProfile().name().equals("alice")).findFirst().orElseThrow();
			ServerPlayNetworking.send(viewer, new TargetRunPayload(s.getPlayerList().getPlayerByName("alice").getId(), state, ticks));
		});
	}

	/** Where the right chain of the sign is, in less than half a pixel. */
	private double chain() {
		return context.computeOnClient(mc -> Math.round(FrameProbe.spriteAt.get("panel/chain") * 1000) / 1000.0);
	}

	private void timerGrowsLittleByLittle() {
		followAlice();
		for (int longer : new int[] {10 * 60 * 20, 60 * 60 * 20}) {
			tellRun(RunClock.State.RUNNING, longer - 80);
			context.waitTicks(60);
			double before = chain();
			var places = new ArrayList<Double>();
			for (int i = 0; i < 50; i++) {
				context.waitTick();
				places.add(chain());
			}
			double after = places.getLast();
			check(after > before, "longer, was " + before + " and then " + places);
			check(places.stream().filter(x -> x > before && x < after).distinct().count() >= 2, "little by little from " + before + ", was " + places);
			check(places.stream().sorted().toList().equals(places), "and never back, was " + places);
			check(says(longer == 12000 ? "10:0\\d" : "1:00:0\\d"), "it goes on, were " + allTexts());
		}
	}

	private void signIsOfAnyWood() {
		rooms();
		followAlice();
		goes(5);
		// Until it hangs still.
		context.waitTicks(80);
		for (var wood : ClientSettings.SignWood.values()) {
			String name = wood.name().toLowerCase(Locale.ROOT);
			context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().withTimerWood(wood)));
			context.waitTicks(3);
			// A name that Minecraft does not know would be a black and pink board.
			check(context.computeOnClient(mc -> mc.getResourceManager().getResource(Identifier.withDefaultNamespace("textures/block/" + name + "_planks.png")).isPresent()), "there is " + name);
			check(marked("textures/block/" + name + "_planks.png"), "a sign of " + name);
			context.takeScreenshot("wood-" + name);
		}
	}

	private boolean marked(String picture) {
		return context.computeOnClient(mc -> Stream.concat(FrameProbe.sprites.stream(), FrameProbe.textures.stream()).anyMatch(p -> p.startsWith(picture)));
	}

	private void deathEndsTheRun() {
		rooms();
		followAlice();
		goes(5);
		context.waitTicks(30);
		check(says("0:01"), "it runs, were " + allTexts());
		wears(p -> p.kill(p.level()));
		waitUntil(mc -> FrameProbe.allTexts.stream().anyMatch(t -> t.matches("0:01\\.\\d\\d")), "how long it was");
		context.waitTicks(12);
		context.takeScreenshot("info-run-died");
	}

	private void runTimerIsUnderBossBarsAndCanBeOff() {
		rooms();
		followAlice();
		goes(5);
		context.waitTicks(25);
		double alone = context.computeOnClient(mc -> clockY());
		command("bossbar add test:bar \"The Boss\"");
		command("bossbar set test:bar players @a");
		context.waitTicks(10);
		double under = context.computeOnClient(mc -> clockY());
		context.takeScreenshot("info-run-boss");
		check(under > alone + 10, "below the bar, was " + alone + " and " + under);
		context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().with(Toggle.RUN_TIMER, false)));
		context.waitTicks(3);
		check(!says(CLOCK), "off, were " + allTexts());
	}

	private static double clockY() {
		// Of the text that is there now, as earlier ones are kept.
		return FrameProbe.textY.get(FrameProbe.allTexts.stream().filter(t -> t.matches(CLOCK)).findFirst().orElseThrow());
	}

	private void tool(int damage) {
		wears(p -> {
			var tool = new ItemStack(Items.DIAMOND_PICKAXE);
			tool.setDamageValue(damage);
			p.setItemInHand(InteractionHand.MAIN_HAND, tool);
			p.doTick();
		});
	}

	private void finds(ItemStack stack) {
		wears(p -> {
			var item = new ItemEntity(p.level(), p.getX() + 1, p.getY(), p.getZ(), stack);
			item.setDeltaMovement(Vec3.ZERO);
			item.setPickUpDelay(10);
			p.level().addFreshEntity(item);
		});
		context.waitTicks(14);
		wears(p -> p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(3)).forEach(i -> i.playerTouch(p)));
		context.waitTicks(6);
	}

	private void pickupsAreCounted() {
		followAlice();
		finds(new ItemStack(Items.EMERALD, 3));
		check(allTexts().contains("+3 Emerald"), "three, was " + allTexts());
		finds(new ItemStack(Items.EMERALD, 2));
		finds(new ItemStack(Items.BREAD));
		check(allTexts().contains("+5 Emerald") && allTexts().contains("+1 Bread"), "all in one line, was " + allTexts());
		context.waitTicks(4);
		context.takeScreenshot("info-pickups");
		finds(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
		check(!allTexts().contains("+1 Enchanted Golden Apple") && allTexts().contains("Rare Find!") && allTexts().contains("Enchanted Golden Apple"), "that is a toast, was " + allTexts());
		context.waitTicks(80);
		check(allTexts().stream().noneMatch(t -> t.startsWith("+")), "gone after a while, was " + allTexts());
		info(i -> i.with(Toggle.PICKUPS, false));
		finds(new ItemStack(Items.EMERALD));
		check(allTexts().stream().noneMatch(t -> t.startsWith("+")), "turned off, was " + allTexts());
	}

	private void noToastOverTheDeathCard() {
		followAlice();
		wears(p -> {
			p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
			p.doTick();
		});
		context.waitTicks(10);
		wears(p -> {
			for (byte event : new byte[] {EntityEvent.HEAD_BREAK, EntityEvent.LEGS_BREAK}) {
				p.level().broadcastEntityEvent(p, event);
			}
		});
		context.waitTicks(3);
		wears(p -> p.kill(p.level()));
		waitUntil(mc -> FrameProbe.allTexts.contains("alice was killed"), "the card");
		context.waitTicks(12);
		context.takeScreenshot("info-death-toasts");
		double[] y = context.computeOnClient(mc -> new double[] {FrameProbe.textY.get("alice was killed"), FrameProbe.textY.get("Iron Leggings")});
		check(allTexts().contains("Iron Leggings") && y[0] > y[1] + 14, "the card is below the last toast, was at " + y[0] + " and the toast at " + y[1]);
	}

	private void deathHasACard() {
		followAlice();
		wears(p -> {
			for (int i = 9; i < 30; i++) {
				p.getInventory().setItem(i, new ItemStack(Items.EMERALD, i));
			}
			p.hurtServer(p.level(), p.damageSources().fall(), 1000);
		});
		waitUntil(mc -> FrameProbe.allTexts.stream().anyMatch(t -> t.startsWith("alice hit the ground") || t.startsWith("alice fell")), "how, was " + allTexts());
		context.waitTicks(12);
		check(allTexts().stream().anyMatch(t -> t.matches("Survived \\d+:\\d\\d")) && allTexts().contains("17") && allTexts().contains("and 5 more"), "how long and with what, was " + allTexts());
		for (var panel : ClientSettings.Panel.values()) {
			context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().withStyle(panel)));
			context.waitTicks(3);
			context.takeScreenshot("info-death-" + panel.name().toLowerCase(Locale.ROOT));
		}
		context.waitTicks(150);
		check(allTexts().stream().noneMatch(t -> t.startsWith("Survived")), "gone after a while, was " + allTexts());
	}

	/** The film is about alice, also while it is seen through the eyes of what hunts her. */
	private void huntersShotStillTellsOfThePrey() {
		followAlice();
		// Always the last choice: a hunter's view when there is one.
		RandomGenerator last = new RandomGenerator() {
			@Override
			public long nextLong() {
				return -1;
			}

			@Override
			public double nextDouble() {
				return 0.999;
			}
		};
		context.runOnClient(mc -> {
			AutoDirector.get().setLooseForTest(last);
			AutoDirector.get().toggle();
		});
		context.waitTicks(20);
		command("summon ravager %.3f %.3f %.3f {NoAI:1b,PersistenceRequired:1b,Rotation:[0f,0f]}".formatted(far.x, far.y, far.z - 6));
		wears(p -> p.level().getEntitiesOfClass(Ravager.class, p.getBoundingBox().inflate(10)).forEach(r -> r.setAggressive(true)));
		context.runOnClient(mc -> AutoDirector.get().setStillComesForTest(true));
		for (int i = 0; i < 400 && !hunters(); i++) {
			context.waitTick();
		}
		context.waitTicks(3);
		check(hunters(), "the ravager's view, was " + context.computeOnClient(mc -> AutoDirector.get().shot()));
		wears(p -> p.hurtServer(p.level(), p.damageSources().lava(), 1000));
		waitUntil(mc -> FrameProbe.allTexts.stream().anyMatch(t -> t.startsWith("Survived")), "her end, were " + allTexts());
		context.waitTicks(10);
		context.takeScreenshot("info-death-hunter");
	}

	private void resetDirector() {
		context.runOnClient(mc -> {
			if (AutoDirector.get().on()) {
				AutoDirector.get().toggle();
			}
			AutoDirector.get().setRandomForTest(new Random(1));
			AutoDirector.get().setStillComesForTest(false);
		});
		reset();
	}

	private boolean hunters() {
		return context.computeOnClient(mc -> AutoDirector.get().shot().filter(s -> s.kind() == Shot.Kind.HUNTER).isPresent());
	}

	private void opponentIsShownIfWanted() {
		followAlice();
		zombieHits();
		check(!allTexts().contains("Zombie"), "not unless it is wanted, was " + allTexts());
		info(i -> i.with(Toggle.OPPONENT, true));
		zombieHits();
		check(allTexts().contains("Zombie"), "its name, was " + allTexts());
		context.takeScreenshot("info-opponent");
		context.waitTicks(110);
		check(!allTexts().contains("Zombie"), "gone after the fight, was " + allTexts());
	}

	private void zombieHits() {
		wears(p -> {
			var zombie = EntityTypes.ZOMBIE.create(p.level(), EntitySpawnReason.COMMAND);
			zombie.setNoAi(true);
			zombie.snapTo(p.position().add(1.5, 0, 0));
			zombie.setHealth(12);
			p.level().addFreshEntity(zombie);
		});
		context.waitTicks(25);
		wears(p -> p.hurtServer(p.level(), p.damageSources().mobAttack(p.level().getEntitiesOfClass(Zombie.class, p.getBoundingBox().inflate(3)).getFirst()), 1));
		context.waitTicks(12);
	}

	private void hears(String sound, boolean yes, Consumer<ServerPlayer> what) {
		context.runOnClient(mc -> FrameProbe.sounds.clear());
		wears(what);
		context.waitTicks(6);
		var heard = context.computeOnClient(mc -> List.copyOf(FrameProbe.sounds));
		check(heard.contains(sound) == yes, sound + (yes ? "" : " not") + " expected, heard " + heard);
	}

	private void clicksOfTheScreenAreHeard() {
		followAlice();
		open(Blocks.STONECUTTER, "Stonecutter", StonecutterMenu::new, m -> put(m, Items.STONE));
		hears("ui.stonecutter.select_recipe", true, p -> p.containerMenu.clickMenuButton(p, 1));
		hears("ui.stonecutter.select_recipe", true, p -> p.containerMenu.clickMenuButton(p, 2));
		hears("ui.stonecutter.select_recipe", false, p -> { });
		open(Blocks.LOOM, "Loom", LoomMenu::new, m -> put(m, Items.BANNER.black(), Items.DYE.white()));
		hears("ui.loom.select_pattern", true, p -> p.containerMenu.clickMenuButton(p, 3));
		wears(ServerPlayer::closeContainer);
		info(i -> i.with(Toggle.CLICKS, false));
		open(Blocks.STONECUTTER, "Quiet", StonecutterMenu::new, m -> put(m, Items.STONE));
		hears("ui.stonecutter.select_recipe", false, p -> p.containerMenu.clickMenuButton(p, 1));
	}

	/** In every style: these texts are in the picture, and here is the picture. */
	private void checkPanel(String name, String... expected) {
		for (var panel : ClientSettings.Panel.values()) {
			context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().withStyle(panel)));
			context.waitTicks(2);
			waitUntil(mc -> FrameProbe.allTexts.containsAll(List.of(expected)), name + " as " + panel + " with " + List.of(expected) + ", all were " + allTexts());
			context.takeScreenshot("panel-" + name + "-" + panel.name().toLowerCase(Locale.ROOT));
		}
	}

	/** Alice opens it, with a real block at her feet, as its menu closes without one. */
	private void open(Block block, String title, Station station, Consumer<AbstractContainerMenu> fill) {
		world.getServer().runOnServer(s -> {
			var alice = s.getPlayerList().getPlayerByName("alice");
			var at = alice.blockPosition().east();
			alice.level().setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
			alice.level().setBlockAndUpdate(at, block.defaultBlockState());
			alice.openMenu(new SimpleMenuProvider((id, inventory, p) -> station.menu(id, inventory, ContainerLevelAccess.create(alice.level(), at)), Component.literal(title)));
			fill.accept(alice.containerMenu);
		});
		waitUntil(mc -> FrameProbe.allTexts.contains(title), title);
		context.waitTicks(12);
	}

	private interface Station {
		AbstractContainerMenu menu(int id, Inventory inventory, ContainerLevelAccess at);
	}

	private static void put(AbstractContainerMenu menu, ItemLike... items) {
		for (int i = 0; i < items.length; i++) {
			if (items[i] != Items.AIR) {
				menu.getSlot(i).set(new ItemStack(items[i]));
			}
		}
	}

	private static SimpleContainerData numbers(int... numbers) {
		var data = new SimpleContainerData(numbers.length);
		for (int i = 0; i < numbers.length; i++) {
			data.set(i, numbers[i]);
		}
		return data;
	}

	private void everyWorkstationIsShown() {
		followAlice();
		command("experience set alice 30 levels");
		open(Blocks.CRAFTING_TABLE, "Crafting", CraftingMenu::new, m -> {
			put(m, Items.AIR, Items.IRON_INGOT, Items.IRON_INGOT, Items.IRON_INGOT, Items.AIR, Items.STICK, Items.AIR, Items.AIR, Items.STICK);
		});
		checkPanel("crafting", "Crafting");
		open(Blocks.FURNACE, "Furnace", (id, inventory, at) -> new FurnaceMenu(id, inventory, new SimpleContainer(new ItemStack(Items.RAW_IRON, 12), new ItemStack(Items.COAL, 5), new ItemStack(Items.IRON_INGOT, 4)),
				numbers(1000, 1600, 120, 200)), m -> { });
		checkPanel("furnace", "Furnace", "12", "5", "4");
		open(Blocks.BREWING_STAND, "Brewing Stand", (id, inventory, at) -> new BrewingStandMenu(id, inventory,
				new SimpleContainer(PotionContents.createItemStack(Items.POTION, Potions.WATER), PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS), ItemStack.EMPTY, new ItemStack(Items.NETHER_WART, 3), new ItemStack(Items.BLAZE_POWDER, 7)),
				numbers(150, 12, 400, 20)), m -> { });
		checkPanel("brewing", "Brewing Stand", "3", "7");
		open(Blocks.ANVIL, "Anvil", AnvilMenu::new, m -> {
			var worn = new ItemStack(Items.DIAMOND_SWORD);
			worn.setDamageValue(1000);
			m.getSlot(0).set(worn);
			m.getSlot(1).set(new ItemStack(Items.DIAMOND, 2));
		});
		checkPanel("anvil", "Anvil", "Enchantment Cost: 2");
		open(Blocks.SMITHING_TABLE, "Smithing", SmithingMenu::new, m -> put(m, Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, Items.DIAMOND_CHESTPLATE, Items.NETHERITE_INGOT));
		checkPanel("smithing", "Smithing");
		open(Blocks.GRINDSTONE, "Grindstone", GrindstoneMenu::new, m -> put(m, Items.IRON_SWORD, Items.IRON_SWORD));
		checkPanel("grindstone", "Grindstone");
		open(Blocks.STONECUTTER, "Stonecutter", StonecutterMenu::new, m -> {
			put(m, Items.STONE);
			m.clickMenuButton(null, 1);
		});
		checkPanel("stonecutter", "Stonecutter");
		open(Blocks.LOOM, "Loom", LoomMenu::new, m -> put(m, Items.BANNER.black(), Items.DYE.white(), Items.SKULL_BANNER_PATTERN));
		checkPanel("loom", "Loom");
		open(Blocks.CARTOGRAPHY_TABLE, "Cartography Table", CartographyTableMenu::new, m -> put(m, Items.FILLED_MAP, Items.PAPER));
		checkPanel("cartography", "Cartography Table");
		open(Blocks.BARREL, "Barrel", (id, inventory, at) -> ChestMenu.sixRows(id, inventory), m -> {
			m.getSlot(2).set(new ItemStack(Items.BREAD, 9));
			m.getSlot(30).set(new ItemStack(Items.LANTERN, 3));
			m.getSlot(53).set(new ItemStack(Items.ARROW, 41));
			m.setCarried(new ItemStack(Items.EMERALD, 6));
		});
		checkPanel("barrel", "Barrel", "9", "3", "41", "6");
	}

	/** A name may be too long, the level is always there. */
	private void offersSayTheirLevel() {
		followAlice();
		var ids = world.getServer().computeOnServer(s -> s.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap());
		open(Blocks.ENCHANTING_TABLE, "Enchanting", EnchantmentMenu::new, m -> {
			put(m, Items.DIAMOND_SWORD);
			m.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI, 9));
			var menu = (EnchantmentMenu) m;
			var all = List.of(Enchantments.UNBREAKING, Enchantments.PROJECTILE_PROTECTION, Enchantments.INFINITY);
			for (int i = 0; i < 3; i++) {
				var wanted = all.get(i);
				menu.costs[i] = List.of(6, 15, 30).get(i);
				for (int id = 0; id < ids.size(); id++) {
					if (ids.byId(id).is(wanted)) {
						menu.enchantClue[i] = id;
					}
				}
				menu.levelClue[i] = List.of(3, 4, 1).get(i);
			}
		});
		checkPanel("enchanting", "Enchanting", "Unbreaking III", "Projectile Protection IV", "Infinity", "6", "15", "30", "9");
		world.getServer().runOnServer(s -> ((EnchantmentMenu) s.getPlayerList().getPlayerByName("alice").containerMenu).levelClue[1] = 8);
		waitUntil(mc -> FrameProbe.allTexts.stream().anyMatch(t -> t.startsWith("Projectile Prot") && t.endsWith("... VIII")), "a name that is too long, with its level, all were " + allTexts());
	}

	private void aliceLooksAtHerInventory(boolean open) {
		world.getServer().runOnServer(s -> ((MenuMemory) s.getPlayerList().getPlayerByName("alice")).ghostcam$setInventoryOpen(open));
	}

	private void wears(Consumer<ServerPlayer> what) {
		world.getServer().runOnServer(s -> what.accept(s.getPlayerList().getPlayerByName("alice")));
	}

	private void ownInventoryIsShown() {
		followAlice();
		wears(p -> {
			var boots = new ItemStack(Items.LEATHER_BOOTS);
			boots.set(DataComponents.DYED_COLOR, new DyedItemColor(0x3C44AA));
			p.setItemSlot(EquipmentSlot.FEET, boots);
			p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
			p.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.FILLED_MAP));
			p.getInventory().setItem(9, new ItemStack(Items.EMERALD, 24));
			p.getInventory().setItem(35, new ItemStack(Items.ARROW, 41));
			p.getInventory().setSelectedSlot(3);
		});
		context.waitTicks(4);
		check(!allTexts().contains("Inventory"), "nothing while it is closed, was " + allTexts());
		aliceLooksAtHerInventory(true);
		waitUntil(mc -> FrameProbe.allTexts.contains("Inventory"), "her inventory");
		context.waitTicks(12);
		checkPanel("own-map", "Inventory", "24", "41", "17");
		wears(p -> {
			p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
			p.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
			p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
			p.inventoryMenu.getSlot(1).set(new ItemStack(Items.OAK_LOG, 2));
		});
		context.waitTicks(4);
		checkPanel("own-shield", "Inventory", "24", "4", "2");
		wears(p -> {
			p.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
			p.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			p.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			p.inventoryMenu.getSlot(1).set(ItemStack.EMPTY);
		});
		context.waitTicks(4);
		checkPanel("own-empty", "Inventory", "24");
		context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().with(Toggle.PLAYER_INFO, false)));
		context.waitTicks(2);
		check(!allTexts().contains("Inventory"), "not with Player Info off, was " + allTexts());
		context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().with(Toggle.PLAYER_INFO, true)));
		aliceLooksAtHerInventory(false);
		context.waitTicks(16);
		check(!allTexts().contains("Inventory"), "closed, was " + allTexts());
	}

	/** This game plays the part of a filmed player with the mod. */
	private void openInventoryIsToldToTheServer() {
		context.runOnClient(mc -> mc.gui.setScreen(new InventoryScreen(mc.player)));
		context.waitTicks(5);
		check(ownInventoryOpen(), "the server knows");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
		check(!ownInventoryOpen(), "and that it is closed");
	}

	private boolean ownInventoryOpen() {
		return world.getServer().computeOnServer(s -> ((MenuMemory) s.getPlayerList().getPlayers().getFirst()).ghostcam$inventoryOpen());
	}

	private void lecternPageIsShown() {
		followAlice();
		var book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Rules"), "Tango", 0,
				List.of(Filterable.<Component>passThrough(Component.literal("The Dungeon Rules\n\n1. Move quietly.\n2. Watch your clank.\n3. Grab the artifact and get out alive.\n\nThe ravagers do not forgive a mistake.")),
						Filterable.<Component>passThrough(Component.literal("Good luck."))), true));
		var lectern = new SimpleContainer(book);
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayerByName("alice").openMenu(new SimpleMenuProvider((id, inventory, p) -> new LecternMenu(id, lectern, new SimpleContainerData(1)), Component.literal("Lectern"))));
		waitUntil(mc -> FrameProbe.allTexts.contains("1. Move quietly."), "the page");
		context.waitTicks(12);
		checkPanel("lectern", "The Dungeon Rules", "2. Watch your clank.", "Page 1 of 2");
		check(!allTexts().contains("Lectern"), "a book needs no name over it, was " + allTexts());
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayerByName("alice").containerMenu.clickMenuButton(s.getPlayerList().getPlayerByName("alice"), LecternMenu.BUTTON_NEXT_PAGE));
		waitUntil(mc -> FrameProbe.allTexts.containsAll(List.of("Good luck.", "Page 2 of 2")) && !FrameProbe.allTexts.contains("1. Move quietly."), "the next page");
		world.getServer().runOnServer(s -> lectern.setItem(0, ItemStack.EMPTY));
		context.waitTicks(4);
		check(!allTexts().contains("Good luck."), "no page without a book, was " + allTexts());
	}

	private void beaconTradesAndMountsAreShown() {
		followAlice();
		int speed = BeaconMenu.encodeEffect(MobEffects.SPEED);
		int healing = BeaconMenu.encodeEffect(MobEffects.REGENERATION);
		open(Blocks.BEACON, "Beacon", (id, inventory, at) -> new BeaconMenu(id, inventory, numbers(4, speed, healing), at), m -> put(m, Items.EMERALD));
		checkPanel("beacon", "Beacon", "Speed", "Regeneration");
		open(Blocks.BEACON, "Strong", (id, inventory, at) -> new BeaconMenu(id, inventory, numbers(4, speed, speed), at), m -> { });
		checkPanel("beacon-strong", "Strong", "Speed II");
		check(!allTexts().contains("Regeneration"), "one strong power, was " + allTexts());
		open(Blocks.BEACON, "Small", (id, inventory, at) -> new BeaconMenu(id, inventory, numbers(1, 0, 0), at), m -> { });
		checkPanel("beacon-small", "Small");
		world.getServer().runOnServer(s -> {
			var alice = s.getPlayerList().getPlayerByName("alice");
			var villager = EntityTypes.VILLAGER.create(alice.level(), EntitySpawnReason.COMMAND);
			villager.snapTo(alice.position());
			villager.setVillagerData(villager.getVillagerData().withLevel(3));
			var offers = villager.getOffers();
			offers.clear();
			offers.add(new MerchantOffer(new ItemCost(Items.PAPER, 24), new ItemStack(Items.EMERALD), 16, 2, 0.05f));
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 9), new ItemStack(Items.BOOKSHELF), 12, 1, 0.05f));
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 31), Optional.of(new ItemCost(Items.BOOK)), enchanted(s, Items.ENCHANTED_BOOK, Enchantments.MENDING, 1), 0, 12, 5, 0.2f));
			offers.add(new MerchantOffer(new ItemCost(Items.BOOK, 4), new ItemStack(Items.EMERALD), 12, 10, 0.05f));
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(Items.LANTERN), 12, 5, 0.05f));
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 5), new ItemStack(Items.CLOCK), 12, 15, 0.05f));
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 20), new ItemStack(Items.NAME_TAG), 12, 30, 0.05f));
			offers.get(3).setToOutOfStock();
			villager.setTradingPlayer(alice);
			villager.openTradingScreen(alice, Component.literal("Librarian"), 3);
			alice.containerMenu.getSlot(0).set(new ItemStack(Items.EMERALD, 40));
			alice.containerMenu.getSlot(1).set(new ItemStack(Items.BOOK, 2));
		});
		waitUntil(mc -> FrameProbe.allTexts.contains("Librarian - Journeyman"), "the trades");
		context.waitTicks(12);
		checkPanel("trades", "24", "9", "31", "40", "Mending");
		world.getServer().runOnServer(s -> {
			var alice = s.getPlayerList().getPlayerByName("alice");
			var donkey = EntityTypes.DONKEY.create(alice.level(), EntitySpawnReason.COMMAND);
			donkey.snapTo(alice.position());
			donkey.setTamed(true);
			donkey.setCustomName(Component.literal("Muffin"));
			donkey.getSlot(499).set(new ItemStack(Items.CHEST));
			donkey.openCustomInventoryScreen(alice);
			alice.containerMenu.getSlot(2).set(new ItemStack(Items.BREAD, 7));
			alice.containerMenu.getSlot(16).set(new ItemStack(Items.ARROW, 53));
		});
		waitUntil(mc -> FrameProbe.allTexts.contains("Muffin"), "the donkey");
		context.waitTicks(12);
		checkPanel("donkey", "Muffin", "7", "53");
		world.getServer().runOnServer(s -> {
			var alice = s.getPlayerList().getPlayerByName("alice");
			var horse = EntityTypes.HORSE.create(alice.level(), EntitySpawnReason.COMMAND);
			horse.snapTo(alice.position());
			horse.setTamed(true);
			horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
			horse.openCustomInventoryScreen(alice);
		});
		waitUntil(mc -> FrameProbe.allTexts.contains("Horse"), "the horse");
		context.waitTicks(12);
		checkPanel("horse", "Horse");
	}

	private void lockedSlotsAreShown() {
		followAlice();
		open(Blocks.CRAFTER, "Crafter", (id, inventory, at) -> new CrafterMenu(id, inventory), m -> {
			put(m, Items.IRON_INGOT, Items.IRON_INGOT);
			((CrafterMenu) m).setSlotState(2, false);
			((CrafterMenu) m).setSlotState(6, false);
		});
		checkPanel("crafter", "Crafter");
	}

	private static ItemStack enchanted(MinecraftServer server, ItemLike item, ResourceKey<Enchantment> enchantment, int level) {
		var stack = new ItemStack(item);
		stack.enchant(server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), level);
		return stack;
	}

	/** As if alice had the mod and her mouse there. */
	private void alicePoints(int slot) {
		wears(p -> ((MenuMemory) p).ghostcam$setOwnScreen(new OwnScreenPayload(false, p.containerMenu.containerId, slot, -1)));
		context.waitTicks(4);
	}

	private void itemsHaveANote() {
		followAlice();
		open(Blocks.BARREL, "Loot", (id, inventory, at) -> ChestMenu.threeRows(id, inventory), m -> {
			m.getSlot(3).set(new ItemStack(Items.BREAD, 9));
			m.getSlot(6).set(PotionContents.createItemStack(Items.POTION, Potions.LONG_SWIFTNESS));
		});
		wears(p -> {
			var sword = enchanted(p.level().getServer(), Items.DIAMOND_SWORD, Enchantments.SHARPNESS, 5);
			sword.enchant(p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.VANISHING_CURSE), 1);
			sword.setDamageValue(1000);
			sword.set(DataComponents.CUSTOM_NAME, Component.literal("Clanker"));
			sword.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("It has seen things"))));
			p.containerMenu.getSlot(4).set(sword);
			var pick = new ItemStack(Items.IRON_PICKAXE);
			pick.setDamageValue(240);
			p.containerMenu.getSlot(5).set(pick);
		});
		context.waitTicks(4);
		check(!allTexts().contains("Clanker"), "nothing without the mouse, was " + allTexts());
		alicePoints(3);
		check(!allTexts().contains("Bread"), "nothing to say about bread, was " + allTexts());
		alicePoints(4);
		checkPanel("note-sword", "Loot", "Clanker", "Sharpness V", "Curse of Vanishing", "It has seen things", "Durability: 561 / 1561");
		check(allTexts().stream().noneMatch(t -> t.contains("Attack")), "not what every sword does, was " + allTexts());
		alicePoints(5);
		checkPanel("note-worn", "Iron Pickaxe", "Durability: 10 / 250");
		alicePoints(6);
		checkPanel("note-potion", "Potion of Swiftness", "Speed (08:00)");
		alicePoints(-1);
		wears(p -> p.containerMenu.setCarried(new ItemStack(Items.EMERALD, 6)));
		context.waitTicks(4);
		checkPanel("note-carried", "Emerald", "6");
	}

	private void bundlesShowWhatIsInThem() {
		followAlice();
		open(Blocks.BARREL, "Loot", (id, inventory, at) -> ChestMenu.sixRows(id, inventory), m -> {
			var bundle = new ItemStack(Items.BUNDLE);
			bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.ARROW, 23)), ItemStackTemplate.fromNonEmptyStack(new ItemStack(Items.EMERALD, 11)))));
			m.setCarried(bundle);
			var box = new ItemStack(Items.SHULKER_BOX);
			var all = new ArrayList<ItemStack>();
			for (int i = 0; i < 27; i++) {
				all.add(new ItemStack(Items.IRON_INGOT, 30 + i));
			}
			box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(all));
			m.getSlot(0).set(box);
		});
		checkPanel("note-bundle", "Bundle", "23", "11");
		wears(p -> p.containerMenu.setCarried(ItemStack.EMPTY));
		alicePoints(0);
		// Under six rows there is not always room for all of it.
		checkPanel("note-shulker-small", "Shulker Box", "30", "38");
		open(Blocks.BARREL, "Dropper", (id, inventory, at) -> new DispenserMenu(id, inventory), m -> { });
		wears(p -> {
			var box = new ItemStack(Items.SHULKER_BOX);
			var all = new ArrayList<ItemStack>();
			for (int i = 0; i < 27; i++) {
				all.add(new ItemStack(Items.IRON_INGOT, 30 + i));
			}
			box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(all));
			p.containerMenu.getSlot(4).set(box);
		});
		alicePoints(4);
		checkPanel("note-shulker", "Shulker Box", "30", "38", "56");
	}

	private OwnScreenPayload toldToTheServer() {
		return world.getServer().computeOnServer(s -> ((MenuMemory) s.getPlayerList().getPlayers().getFirst()).ghostcam$ownScreen());
	}

	/** This game plays the part of a filmed player with the mod. */
	private void slotAndPageAreToldToTheServer() {
		context.runOnClient(mc -> mc.gui.setScreen(new InventoryScreen(mc.player)));
		context.waitTicks(3);
		int slot = 20;
		double[] at = context.computeOnClient(mc -> {
			var screen = (InventoryScreen) mc.gui.screen();
			var place = screen.getMenu().getSlot(slot);
			double scale = mc.getWindow().getGuiScale();
			return new double[] {((screen.width - 176) / 2 + place.x + 8) * scale, ((screen.height - 166) / 2 + place.y + 8) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(8);
		check(toldToTheServer().equals(new OwnScreenPayload(true, 0, slot, -1)), "the slot under the mouse, was " + toldToTheServer());
		context.getInput().setCursorPos(1, 1);
		context.waitTicks(8);
		check(toldToTheServer().slot() == -1, "none, was " + toldToTheServer());
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
		context.runOnClient(mc -> {
			var screen = new BookViewScreen(new BookViewScreen.BookAccess(List.of(Component.literal("One"), Component.literal("Two"))));
			mc.gui.setScreen(screen);
			screen.setPage(1);
		});
		context.waitTicks(5);
		check(toldToTheServer().equals(new OwnScreenPayload(false, 0, -1, 1)), "the second page, was " + toldToTheServer());
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
		check(toldToTheServer().equals(OwnScreenPayload.NOTHING), "closed, was " + toldToTheServer());
	}

	private boolean mapDrawn() {
		context.runOnClient(mc -> FrameProbe.maps = 0);
		context.waitTicks(3);
		return context.computeOnClient(mc -> FrameProbe.maps) > 0;
	}

	private void heldMapIsShownFromOutside() {
		followAlice();
		wears(p -> {
			p.setItemSlot(EquipmentSlot.OFFHAND, MapItem.create(p.level(), p.getBlockX(), p.getBlockZ(), (byte) 0, true, false));
			p.doTick();
		});
		context.waitTicks(20);
		check(!mapDrawn(), "not unless it is wanted");
		info(i -> i.withHeldMap(ClientSettings.HeldMap.UPPER_LEFT));
		context.waitTicks(12);
		check(mapDrawn(), "the map");
		context.takeScreenshot("panel-held-map-parchment");
		context.runOnClient(mc -> check(FrameProbe.mapX < 30 && FrameProbe.mapY > 32 && FrameProbe.mapY < 60, "at the upper left, below two lines, was " + FrameProbe.mapX + " " + FrameProbe.mapY));
		context.runOnClient(mc -> CameraHud.get().toggleCleanView());
		context.waitTicks(30);
		context.runOnClient(mc -> check(FrameProbe.mapY < 20, "at the top without them, was " + FrameProbe.mapY));
		context.runOnClient(mc -> CameraHud.get().toggleCleanView());
		info(i -> i.withHeldMap(ClientSettings.HeldMap.LOWER_RIGHT));
		context.waitTicks(3);
		context.runOnClient(mc -> check(FrameProbe.mapX > mc.getWindow().getGuiScaledWidth() / 2 && FrameProbe.mapY > mc.getWindow().getGuiScaledHeight() / 2, "at the lower right, was " + FrameProbe.mapX + " " + FrameProbe.mapY));
		wears(p -> p.openMenu(new SimpleMenuProvider((id, inventory, q) -> ChestMenu.threeRows(id, inventory), Component.literal("Chest"))));
		context.waitTicks(16);
		check(!mapDrawn(), "not beside an open chest");
		wears(ServerPlayer::closeContainer);
		context.waitTicks(16);
		check(mapDrawn(), "there again");
		context.runOnClient(mc -> {
			while (CameraRig.get().mode() != FollowMode.FIRST_PERSON) {
				CameraRig.get().nextMode();
			}
		});
		context.waitTicks(12);
		check(!mapDrawn(), "in first person it is in the hand");
	}

	private void containerWithoutSlotsIsNoProblem() {
		followAlice();
		world.getServer().runOnServer(s -> {
			var player = s.getPlayerList().getPlayerByName("alice");
			var info = new TargetInfoPayload(player.getId(), 20, List.of(), 0, List.of(), Optional.of(new TargetInfoPayload.OpenContainer(Component.literal("Nothing"), List.of(), ItemStack.EMPTY, ItemStack.EMPTY, Optional.empty(), List.of(), Optional.empty())));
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

	private void madeThingsAreNoFinds() {
		followAlice();
		open(Blocks.ANVIL, "Repair", AnvilMenu::new, m -> { });
		give(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
		context.waitTicks(10);
		check(allTexts().stream().noneMatch(t -> t.contains("Rare Find!")), "made, not found, was " + allTexts());
		give(ItemStack.EMPTY);
		wears(ServerPlayer::closeContainer);
		context.waitTicks(10);
		wears(p -> p.openMenu(new SimpleMenuProvider((id, inventory, q) -> ChestMenu.threeRows(id, inventory), Component.literal("Loot"))));
		waitUntil(mc -> FrameProbe.allTexts.contains("Loot"), "the chest");
		give(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
		waitUntil(mc -> FrameProbe.allTexts.contains("Rare Find!"), "found in a chest");
	}

	private void captionIsNotOverThePanel() {
		followAlice(true);
		open(Blocks.ANVIL, "Repair", AnvilMenu::new, m -> { });
		context.waitTicks(10);
		double at = context.computeOnClient(mc -> FrameProbe.textAt.get("alice"));
		double panel = context.computeOnClient(mc -> FrameProbe.textAt.get("Repair"));
		check(panel > 0.5 && at < 0.4, "on the free side, was " + at + ", the panel " + panel);
		wears(ServerPlayer::closeContainer);
		context.waitTicks(14);
		double after = context.computeOnClient(mc -> FrameProbe.textAt.get("alice"));
		check(after > 0.4 && after < 0.5, "in the middle again, was " + after);
	}

	private void newsIsAToast() {
		followAlice();
		give(new ItemStack(Items.DIRT));
		context.waitTicks(10);
		check(allTexts().equals(List.of("Chase: alice", "Zone: arena")), "nothing about dirt, was " + allTexts());
		give(new ItemStack(Items.COBBLESTONE));
		waitUntil(mc -> FrameProbe.allTexts.contains("Stone Age"), "the advancement");
		give(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
		waitUntil(mc -> FrameProbe.allTexts.contains("Rare Find!") && FrameProbe.allTexts.contains("Enchanted Golden Apple"), "the find");
		context.waitTicks(120);
		check(allTexts().equals(List.of("Chase: alice", "Zone: arena")), "gone after a while, was " + allTexts());
		world.getServer().runOnServer(s -> GhostSessions.running(s).orElseThrow().won(s.getPlayerList().getPlayerByName("alice"), Component.literal("Ravager")));
		waitUntil(mc -> FrameProbe.allTexts.contains("Defeated!") && FrameProbe.allTexts.contains("Ravager"), "the kill");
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
		context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().with(Toggle.PLAYER_INFO, false)));
		context.waitTicks(30);
		context.waitTicks(2);
		check(allTexts().equals(List.of("Chase: alice", "Zone: arena")), "only the camera's own, was " + allTexts());
	}

	private void won(String mob) {
		world.getServer().runOnServer(s -> GhostSessions.running(s).orElseThrow().won(s.getPlayerList().getPlayerByName("alice"), Component.literal(mob)));
	}

	private void open(String title) {
		wears(p -> p.openMenu(new SimpleMenuProvider((id, inventory, q) -> ChestMenu.threeRows(id, inventory), Component.literal(title))));
	}

	/** Each time something else is still there. */
	private void eachPopupHasItsOwnSwitch() {
		followAlice();
		info(i -> i.with(Toggle.RARE_FINDS, false).with(Toggle.CHESTS, false).with(Toggle.PLAYER_NAME, false));
		give(new ItemStack(Items.NETHER_STAR));
		won("Ravager");
		waitUntil(mc -> FrameProbe.allTexts.contains("Defeated!"), "the kill");
		context.waitTicks(10);
		check(!allTexts().contains("Nether Star"), "no find, were " + allTexts());
		open("Loot");
		context.waitTicks(20);
		check(!allTexts().contains("Loot"), "no chest, were " + allTexts());
		wears(ServerPlayer::closeContainer);
		context.waitTicks(120);
		info(i -> ClientTestKit.EVERYTHING.with(Toggle.BIG_KILLS, false));
		won("Warden");
		give(new ItemStack(Items.DRAGON_EGG));
		waitUntil(mc -> FrameProbe.allTexts.contains("Dragon Egg"), "the find");
		context.waitTicks(10);
		check(!allTexts().contains("Warden"), "no kill, were " + allTexts());
		info(i -> i.with(Toggle.HOTBAR, false));
		context.runOnClient(mc -> {
			while (CameraRig.get().mode() != FollowMode.FIRST_PERSON) {
				CameraRig.get().nextMode();
			}
		});
		context.waitTicks(5);
		check(!allTexts().contains("17"), "no hotbar, were " + allTexts());
		info(i -> i.with(Toggle.HOTBAR, true));
		context.waitTicks(3);
		check(allTexts().contains("17"), "and there again, were " + allTexts());
	}

	private void bodyHurtCanBeOff() {
		viewArena();
		info(i -> i.with(Toggle.BODY_HURT, false));
		hurt(3.5);
		context.waitTicks(10);
		checkTexts("Freecam", "Zone: arena");
	}

	private void bodyHurtIsToldWithoutTheTexts() {
		viewArena();
		info(i -> i.with(Toggle.CAMERA_TEXTS, false));
		hurt(3.5);
		waitForText(ALERT);
		checkTexts(ALERT);
	}

	/** Nothing has happened, and there is no need. */
	private void heartsCanAlwaysBeThere() {
		followAlice();
		context.waitTicks(120);
		check(!drawn("hud/heart/full") && !drawn("hud/food_full"), "gone at first");
		info(i -> i.withHeartsSeconds(ClientSettings.ALWAYS));
		context.waitTicks(15);
		check(drawn("hud/heart/full") && drawn("hud/food_full"), "both");
		context.takeScreenshot("info-hearts-always");
		context.waitTicks(200);
		check(drawn("hud/heart/full") && drawn("hud/food_full"), "and they stay");
	}

	private void effectsCanBeBrief() {
		followAlice();
		info(i -> i.withEffects(ClientSettings.Effects.BRIEF));
		command("effect give alice speed 16 0");
		context.waitTicks(15);
		check(drawn("mob_effect/speed"), "at the start");
		context.waitTicks(90);
		check(!drawn("mob_effect/speed"), "not in between");
		// Time does not pass for this stand-in, so it is as if it had.
		wears(p -> {
			p.removeEffect(MobEffects.SPEED);
			p.addEffect(new MobEffectInstance(MobEffects.SPEED, 160));
		});
		context.waitTicks(30);
		check(clock() && drawn("mob_effect/speed"), "at the end, was " + allTexts());
	}

	/** The colour at the left edge of the picture, halfway down. */
	private Color atTheEdge(String name) {
		try {
			var image = ImageIO.read(context.takeScreenshot(name).toFile());
			return new Color(image.getRGB(2, image.getHeight() / 2));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private void edgesCanBeOff() {
		followAlice();
		context.waitTicks(100);
		wears(p -> p.setHealth(3));
		context.waitTicks(40);
		Color low = atTheEdge("edge-low-health");
		info(i -> i.with(Toggle.LOW_HEALTH_EDGE, false));
		context.waitTicks(5);
		Color without = atTheEdge("edge-off");
		check(low.getRed() - low.getBlue() > without.getRed() - without.getBlue() + 8, "red only if wanted, was " + low + " and " + without);
		command("effect give alice poison 30 0");
		context.waitTicks(40);
		Color poison = atTheEdge("edge-poison");
		check(poison.getGreen() - poison.getBlue() > without.getGreen() - without.getBlue() + 15, "green, was " + poison + " and " + without);
		info(i -> i.with(Toggle.EFFECT_EDGE, false));
		context.waitTicks(60);
		Color gone = atTheEdge("edge-poison-off");
		check(Math.abs(gone.getGreen() - gone.getBlue() - without.getGreen() + without.getBlue()) < 10, "nothing, was " + gone + " and " + without);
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
