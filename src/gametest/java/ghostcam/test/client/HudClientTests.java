package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.Keys;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.net.TargetInfoPayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.MenuMemory;
import ghostcam.server.ZoneBroadcast;
import ghostcam.server.ZoneStore;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.LecternMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
			kit.test("everyWorkstationIsShown", this::everyWorkstationIsShown, this::reset);
			kit.test("offersSayTheirLevel", this::offersSayTheirLevel, this::reset);
			kit.test("lecternPageIsShown", this::lecternPageIsShown, this::reset);
			kit.test("ownInventoryIsShown", this::ownInventoryIsShown, this::reset);
			kit.test("openInventoryIsToldToTheServer", this::openInventoryIsToldToTheServer, this::reset);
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
			SettingsFile.get().set(SettingsFile.get().settings().withPlayerInfo(true).withPanel(ClientSettings.Panel.PARCHMENT));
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

	/** In every style: these texts are in the picture, and here is the picture. */
	private void checkPanel(String name, String... expected) {
		for (var panel : ClientSettings.Panel.values()) {
			context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().withPanel(panel)));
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
		open(Blocks.ENCHANTING_TABLE, "Enchanting", EnchantmentMenu::new, m -> {
			put(m, Items.DIAMOND_SWORD);
			m.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI, 9));
			var menu = (EnchantmentMenu) m;
			var ids = world.getServer().computeOnServer(s -> s.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap());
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
		context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().withPlayerInfo(false)));
		context.waitTicks(2);
		check(!allTexts().contains("Inventory"), "not with Player Info off, was " + allTexts());
		context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().withPlayerInfo(true)));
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
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayerByName("alice").containerMenu.clickMenuButton(s.getPlayerList().getPlayerByName("alice"), LecternMenu.BUTTON_NEXT_PAGE));
		waitUntil(mc -> FrameProbe.allTexts.containsAll(List.of("Good luck.", "Page 2 of 2")) && !FrameProbe.allTexts.contains("1. Move quietly."), "the next page");
		world.getServer().runOnServer(s -> lectern.setItem(0, ItemStack.EMPTY));
		context.waitTicks(4);
		check(!allTexts().contains("Good luck."), "no page without a book, was " + allTexts());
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
