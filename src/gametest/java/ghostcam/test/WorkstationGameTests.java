package ghostcam.test;

import static ghostcam.test.EntityGameTests.follow;
import static ghostcam.test.EntityGameTests.infos;

import ghostcam.core.zone.Access;
import ghostcam.core.zone.AudioMode;
import ghostcam.core.zone.Zone;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.net.OwnScreenPayload;
import ghostcam.net.TargetDeathPayload;
import ghostcam.net.TargetInfoPayload.OpenContainer;
import ghostcam.server.GhostSessions;
import ghostcam.server.MenuMemory;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CrafterMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.LecternMenu;
import net.minecraft.world.inventory.MenuConstructor;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** What followers are told about the workstation in front of the player. */
public class WorkstationGameTests {
	/** A follower and somebody to follow. */
	private record Two(GameTestHelper helper, ServerPlayer viewer, ServerPlayer runner) {
		Optional<OpenContainer> seen() {
			var all = infos(viewer);
			return all.isEmpty() ? Optional.empty() : all.getLast().container();
		}

		OpenContainer open() {
			// Not orElseThrow: anything but a failed assertion takes the server down.
			helper.assertTrue(seen().isPresent(), "something is open");
			return seen().get();
		}

		/** A block at the feet: a menu closes by itself once its block is gone. */
		ContainerLevelAccess at(Block block) {
			// An anvil falls.
			helper.getLevel().setBlockAndUpdate(runner.blockPosition().below(), Blocks.STONE.defaultBlockState());
			helper.getLevel().setBlockAndUpdate(runner.blockPosition(), block.defaultBlockState());
			return ContainerLevelAccess.create(helper.getLevel(), runner.blockPosition());
		}

		void opens(MenuConstructor menu) {
			runner.openMenu(new SimpleMenuProvider(menu, Component.literal("Title")));
		}
	}

	private static Two two(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		Zone zone = GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		Vec3 camera = new Vec3(GhostTestKit.centerX(zone), GhostTestKit.centerY(zone), GhostTestKit.centerZ(zone));
		ServerPlayer viewer = TestPlayers.survivalAt(helper, camera.add(300, 0, 0));
		ServerPlayer runner = TestPlayers.survivalAt(helper, camera);
		follow(sessions, viewer, zone, OptionalInt.of(runner.getId()));
		return new Two(helper, viewer, runner);
	}

	private static void kind(GameTestHelper helper, OpenContainer open, String kind) {
		helper.assertValueEqual(open.kind().map(Object::toString).orElse(""), kind, "kind");
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void craftingSaysItsKindAndGrid(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					var at = two.at(Blocks.CRAFTING_TABLE);
					two.opens((id, inventory, p) -> new CraftingMenu(id, inventory, at));
					two.runner().containerMenu.getSlot(5).set(new ItemStack(Items.OAK_LOG));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					var open = two.open();
					kind(helper, open, "minecraft:crafting");
					helper.assertValueEqual(open.title().getString(), "Title", "title");
					helper.assertValueEqual(open.items().size(), 10, "the result and the grid");
					helper.assertTrue(open.items().getFirst().is(Items.OAK_PLANKS), "planks come out, was " + open.items());
					helper.assertTrue(open.items().get(5).is(Items.OAK_LOG), "a log in the middle, was " + open.items());
				})
				.thenSucceed();
	}

	/** Fire and arrow move, but not with a message every tick. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS + 120)
	public void furnaceSaysHowFarItIs(GameTestHelper helper) {
		Two two = two(helper);
		var data = new SimpleContainerData(4);
		data.set(1, 1600);
		data.set(3, 200);
		int[] sent = new int[1];
		var sequence = helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					two.opens((id, inventory, p) -> new FurnaceMenu(id, inventory, new SimpleContainer(3), data));
					data.set(0, 800);
					data.set(2, 100);
				})
				.thenIdle(2)
				.thenExecute(() -> {
					kind(helper, two.open(), "minecraft:furnace");
					helper.assertValueEqual(two.open().numbers(), List.of(12, 7), "half way, half burnt");
					sent[0] = infos(two.viewer()).size();
				});
		for (int i = 0; i < 100; i++) {
			int tick = i;
			sequence = sequence.thenExecute(() -> {
				data.set(0, 800 - tick);
				data.set(2, 100 + tick);
			}).thenIdle(1);
		}
		sequence.thenExecute(() -> {
			helper.assertValueEqual(two.open().numbers().getFirst(), 23, "nearly done");
			int more = infos(two.viewer()).size() - sent[0];
			helper.assertTrue(more > 5 && more < 30, "a message for each step, was " + more);
		}).thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void anvilSaysItsCost(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					var at = two.at(Blocks.ANVIL);
					two.opens((id, inventory, p) -> new AnvilMenu(id, inventory, at));
					var sword = new ItemStack(Items.DIAMOND_SWORD);
					sword.setDamageValue(1000);
					two.runner().containerMenu.getSlot(0).set(sword);
					two.runner().containerMenu.getSlot(1).set(new ItemStack(Items.DIAMOND));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					kind(helper, two.open(), "minecraft:anvil");
					helper.assertValueEqual(two.open().numbers(), List.of(1, 1), "one level, which this player has not");
					two.runner().setExperienceLevels(5);
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertValueEqual(two.open().numbers(), List.of(1, 0), "one level, which this player has");
					var worn = two.runner().containerMenu.getSlot(0).getItem().copy();
					worn.set(DataComponents.REPAIR_COST, 60);
					two.runner().containerMenu.getSlot(0).set(worn);
				})
				.thenIdle(2)
				.thenExecute(() -> helper.assertValueEqual(two.open().numbers().getLast(), 2, "too expensive for anybody"))
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void enchantingSaysItsOffers(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					var at = two.at(Blocks.ENCHANTING_TABLE);
					two.opens((id, inventory, p) -> new EnchantmentMenu(id, inventory, at));
					var menu = (EnchantmentMenu) two.runner().containerMenu;
					for (int i = 0; i < 3; i++) {
						menu.costs[i] = 6 + i;
						menu.enchantClue[i] = i;
						menu.levelClue[i] = i + 1;
					}
				})
				.thenIdle(2)
				.thenExecute(() -> {
					kind(helper, two.open(), "minecraft:enchantment");
					helper.assertValueEqual(two.open().numbers(), List.of(6, 7, 8, 0, 1, 2, 1, 2, 3), "costs, enchantments, levels");
				})
				.thenSucceed();
	}

	private static ItemStack written(String... pages) {
		var book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Rules"), "Tango", 0,
				List.of(pages).stream().map(p -> Filterable.<Component>passThrough(Component.literal(p))).toList(), true));
		return book;
	}

	/** Only the open page, not the book. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void lecternSaysTheOpenPage(GameTestHelper helper) {
		Two two = two(helper);
		var lectern = new SimpleContainer(written("Move quietly", "Watch your clank"));
		Function<OpenContainer, String> page = open -> open.page().map(Component::getString).orElse("none");
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> two.opens((id, inventory, p) -> new LecternMenu(id, lectern, new SimpleContainerData(1))))
				.thenIdle(2)
				.thenExecute(() -> {
					kind(helper, two.open(), "minecraft:lectern");
					helper.assertValueEqual(page.apply(two.open()), "Move quietly", "the first page");
					helper.assertValueEqual(two.open().numbers(), List.of(0, 2), "of two");
					helper.assertTrue(two.open().items().isEmpty(), "not the whole book");
					two.runner().containerMenu.clickMenuButton(two.runner(), LecternMenu.BUTTON_NEXT_PAGE);
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertValueEqual(page.apply(two.open()), "Watch your clank", "the second page");
					helper.assertValueEqual(two.open().numbers(), List.of(1, 2), "turned");
					var plain = new ItemStack(Items.WRITABLE_BOOK);
					plain.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(List.of(Filterable.passThrough("One"), Filterable.passThrough("Two"))));
					lectern.setItem(0, plain);
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertValueEqual(page.apply(two.open()), "Two", "a book somebody is still writing");
					lectern.setItem(0, ItemStack.EMPTY);
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertValueEqual(two.seen().map(page).orElse("none"), "none", "somebody took the book");
					lectern.setItem(0, written("Short"));
				})
				.thenIdle(2)
				.thenExecute(() -> helper.assertValueEqual(page.apply(two.open()), "none", "a page the new book has not"))
				.thenSucceed();
	}

	private static final String INVENTORY = "ghostcam:inventory";

	private static void says(ServerPlayer player) {
		player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new OwnScreenPayload(true, 0, -1, -1)));
	}

	private static void closes(ServerPlayer player) {
		player.connection.handleContainerClose(new ServerboundContainerClosePacket(0));
	}

	/** Somebody whose game has this mod. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void inventoryIsSentOnceItsOwnerSaysSo(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(two.seen().isEmpty(), "nothing before");
					var runner = two.runner();
					runner.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
					runner.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
					runner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
					runner.getInventory().setItem(9, new ItemStack(Items.EMERALD, 24));
					runner.getInventory().setItem(8, new ItemStack(Items.COMPASS));
					runner.getInventory().setSelectedSlot(4);
					says(runner);
				})
				.thenIdle(3)
				.thenExecute(() -> {
					var open = two.open();
					kind(helper, open, INVENTORY);
					helper.assertValueEqual(open.items().size(), 41, "armor, offhand and 36 slots");
					helper.assertTrue(open.items().get(0).is(Items.IRON_HELMET) && open.items().get(3).is(Items.LEATHER_BOOTS) && open.items().get(4).is(Items.SHIELD), "what is worn, was " + open.items());
					helper.assertTrue(open.items().get(5).is(Items.EMERALD) && open.items().get(5).getCount() == 24 && open.items().get(40).is(Items.COMPASS), "what is carried, was " + open.items());
					helper.assertValueEqual(open.numbers(), List.of(4), "the slot in hand");
					two.runner().inventoryMenu.getSlot(1).set(new ItemStack(Items.OAK_LOG));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					var open = two.open();
					helper.assertValueEqual(open.items().size(), 46, "with the small crafting grid");
					helper.assertTrue(open.items().get(41).is(Items.OAK_PLANKS) && open.items().get(42).is(Items.OAK_LOG), "what is crafted, was " + open.items());
					closes(two.runner());
				})
				.thenIdle(2)
				.thenExecute(() -> helper.assertTrue(two.seen().isEmpty(), "closed"))
				.thenSucceed();
	}

	/** Somebody without this mod: their game says nothing until they click. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void inventoryIsSentFromTheFirstClickWithoutTheMod(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> click(two.runner()))
				.thenIdle(2)
				.thenExecute(() -> {
					kind(helper, two.open(), INVENTORY);
					closes(two.runner());
				})
				.thenIdle(2)
				.thenExecute(() -> helper.assertTrue(two.seen().isEmpty(), "closed"))
				.thenSucceed();
	}

	private static void click(ServerPlayer player) {
		player.connection.handleContainerClick(new ServerboundContainerClickPacket(0, player.inventoryMenu.getStateId(), (short) 9, (byte) 0, ContainerInput.PICKUP, new Int2ObjectOpenHashMap<>(), HashedStack.EMPTY));
	}

	/** A cut to the ravager's eyes must not stop what is told of its prey. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void infoGoesOnWhileTheHunterIsShown(GameTestHelper helper) {
		Two two = two(helper);
		GhostSessions sessions = GhostTestKit.sessions(helper);
		var beast = helper.spawn(EntityTypes.RAVAGER, 1, 1, 1);
		beast.setNoAi(true);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					Vec3 at = sessions.cameraOf(two.viewer()).orElseThrow();
					sessions.submit(two.viewer(), new CameraUpdatePayload(true, at.x, at.y, at.z, 0, 0, helper.getLevel().dimension().identifier(),
							OptionalInt.of(beast.getId()), OptionalInt.of(two.runner().getId()), AudioMode.CAMERA));
				})
				.thenIdle(2)
				.thenExecute(() -> two.runner().getFoodData().setFoodLevel(7))
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertValueEqual(infos(two.viewer()).getLast().food(), 7, "the hunger of whom it is about");
					sessions.died(two.runner());
					helper.assertValueEqual(GhostTestKit.RecordingSink.INSTANCE.sentTo(two.viewer(), TargetDeathPayload.class).size(), 1, "and their end");
				})
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void theEndIsToldWithWhatTheyHad(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					two.runner().getInventory().clearContent();
					for (int i = 0; i < 20; i++) {
						two.runner().getInventory().setItem(i, new ItemStack(Items.EMERALD, i + 1));
					}
					// Nobody is hurt before their client has loaded.
					two.runner().connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
					two.runner().hurtServer(two.runner().level(), two.runner().damageSources().lava(), 1000);
					var told = GhostTestKit.RecordingSink.INSTANCE.sentTo(two.viewer(), TargetDeathPayload.class);
					helper.assertValueEqual(told.size(), 1, "once");
					helper.assertTrue(told.getFirst().message().getString().contains("lava"), "how, was " + told.getFirst().message().getString());
					helper.assertValueEqual(told.getFirst().carried().size(), 18, "as many as fit");
					helper.assertValueEqual(told.getFirst().carried().get(4).getCount(), 5, "before they are dropped");
					helper.assertValueEqual(told.getFirst().more(), 2, "the rest");
				})
				.thenSucceed();
	}

	/** It must not stay in the picture if its end was missed. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void whoWalksHasNoInventoryOpen(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> click(two.runner()))
				.thenIdle(1)
				.thenExecute(() -> two.runner().connection.handlePlayerInput(new ServerboundPlayerInputPacket(new Input(false, false, false, false, false, true, false))))
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(two.seen().isPresent(), "sneaking can be a switch");
					two.runner().connection.handlePlayerInput(new ServerboundPlayerInputPacket(new Input(true, false, false, false, false, false, false)));
				})
				.thenIdle(2)
				.thenExecute(() -> helper.assertTrue(two.seen().isEmpty(), "walks"))
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void openingAChestReplacesTheInventory(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					click(two.runner());
					two.opens((id, inventory, p) -> ChestMenu.threeRows(id, inventory));
					helper.assertTrue(!((MenuMemory) two.runner()).ghostcam$inventoryOpen(), "the inventory is gone at once");
				})
				.thenIdle(2)
				.thenExecute(() -> {
					kind(helper, two.open(), "minecraft:generic_9x3");
					two.runner().closeContainer();
				})
				.thenIdle(2)
				.thenExecute(() -> helper.assertTrue(two.seen().isEmpty(), "both closed"))
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void deathClosesTheInventory(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					click(two.runner());
					two.runner().die(helper.getLevel().damageSources().generic());
					helper.assertTrue(!((MenuMemory) two.runner()).ghostcam$inventoryOpen(), "closed at once");
				})
				.thenSucceed();
	}

	/** Another mod's, or a horse. */
	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void menuWithoutTypeIsRows(GameTestHelper helper) {
		Two two = two(helper);
		var things = new SimpleContainer(new ItemStack(Items.DIAMOND, 3), ItemStack.EMPTY);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> two.runner().containerMenu = new AbstractContainerMenu(null, 7) {
					{
						//? if >=26.4 {
						/*addSlot(new Slot(things, 0, 0, 0, Slot.Section.CONTAINER));
						addSlot(new Slot(things, 1, 0, 0, Slot.Section.CONTAINER));
						*///?} else {
						addSlot(new Slot(things, 0, 0, 0));
						addSlot(new Slot(things, 1, 0, 0));
						//?}
					}

					@Override
					public ItemStack quickMoveStack(Player player, int slot) {
						return ItemStack.EMPTY;
					}

					@Override
					public boolean stillValid(Player player) {
						return true;
					}
				})
				.thenIdle(2)
				.thenExecute(() -> {
					kind(helper, two.open(), "");
					helper.assertValueEqual(two.open().items().size(), 2, "its slots");
					helper.assertTrue(two.open().numbers().isEmpty() && two.open().page().isEmpty(), "nothing else, was " + two.open());
					two.runner().containerMenu = two.runner().inventoryMenu;
				})
				.thenSucceed();
	}

	/** What the runner's own client tells. */
	private static void tells(ServerPlayer player, OwnScreenPayload screen) {
		player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(screen));
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void crafterSaysWhatIsLocked(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					two.opens((id, inventory, p) -> new CrafterMenu(id, inventory));
					var menu = (CrafterMenu) two.runner().containerMenu;
					menu.setSlotState(1, false);
					menu.setSlotState(8, false);
				})
				.thenIdle(2)
				.thenExecute(() -> {
					kind(helper, two.open(), "minecraft:crafter_3x3");
					helper.assertValueEqual(two.open().numbers(), List.of(1 << 1 | 1 << 8), "the second and the last");
				})
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void beaconSaysItsLevelAndPowers(GameTestHelper helper) {
		Two two = two(helper);
		var data = new SimpleContainerData(3);
		data.set(0, 4);
		data.set(1, BeaconMenu.encodeEffect(MobEffects.SPEED));
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					two.opens((id, inventory, p) -> new BeaconMenu(id, inventory, data, ContainerLevelAccess.NULL));
					two.runner().containerMenu.getSlot(0).set(new ItemStack(Items.EMERALD));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					kind(helper, two.open(), "minecraft:beacon");
					helper.assertValueEqual(two.open().numbers(), List.of(4, BeaconMenu.encodeEffect(MobEffects.SPEED), 0), "level, first and second power");
					helper.assertTrue(two.open().items().getFirst().is(Items.EMERALD), "what is paid, was " + two.open().items());
				})
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void villagerSaysItsTrades(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					var villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(1, 2, 1));
					villager.snapTo(two.runner().position());
					// Without a profession it ends the trade.
					villager.setVillagerData(villager.getVillagerData().withProfession(helper.getLevel().registryAccess(), VillagerProfession.LIBRARIAN).withLevel(3));
					var offers = villager.getOffers();
					offers.clear();
					offers.add(new MerchantOffer(new ItemCost(Items.WHEAT, 20), new ItemStack(Items.EMERALD), 16, 2, 0.05f));
					offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 5), Optional.of(new ItemCost(Items.BOOK)), new ItemStack(Items.BOOKSHELF), 0, 12, 5, 0.2f));
					offers.get(0).setToOutOfStock();
					villager.setTradingPlayer(two.runner());
					villager.openTradingScreen(two.runner(), Component.literal("Librarian"), 3);
				})
				.thenIdle(2)
				.thenExecute(() -> {
					var open = two.open();
					kind(helper, open, "minecraft:merchant");
					helper.assertValueEqual(open.items().size(), 3 + 2 * 3, "three slots and two trades");
					helper.assertTrue(open.items().get(3).is(Items.WHEAT) && open.items().get(3).getCount() == 20 && open.items().get(4).isEmpty() && open.items().get(5).is(Items.EMERALD), "the first, was " + open.items());
					helper.assertTrue(open.items().get(6).is(Items.EMERALD) && open.items().get(7).is(Items.BOOK) && open.items().get(8).is(Items.BOOKSHELF), "the second, was " + open.items());
					helper.assertValueEqual(open.numbers(), List.of(-1, 1), "none chosen, the first sold out");
					helper.assertValueEqual(open.title(), Component.translatable("merchant.title", Component.literal("Librarian"), Component.translatable("merchant.level.3")), "title");
					two.runner().containerMenu.getSlot(0).set(new ItemStack(Items.EMERALD, 9));
					two.runner().containerMenu.getSlot(1).set(new ItemStack(Items.BOOK, 2));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(two.open().items().get(2).is(Items.BOOKSHELF), "what is bought, was " + two.open().items());
					helper.assertValueEqual(two.open().numbers().getFirst(), 1, "the second is chosen");
				})
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void mountSaysWhatItCanWear(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					two.opens((id, inventory, p) -> ChestMenu.threeRows(id, inventory));
					var donkey = helper.spawnWithNoFreeWill(EntityTypes.DONKEY, new BlockPos(1, 2, 1));
					donkey.snapTo(two.runner().position());
					donkey.setTamed(true);
					donkey.setCustomName(Component.literal("Muffin"));
					donkey.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
					donkey.getSlot(499).set(new ItemStack(Items.CHEST));
					donkey.openCustomInventoryScreen(two.runner());
					two.runner().containerMenu.getSlot(2).set(new ItemStack(Items.BREAD, 7));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					var open = two.open();
					kind(helper, open, "ghostcam:mount");
					helper.assertValueEqual(open.title().getString(), "Muffin", "not the title of the chest before");
					helper.assertValueEqual(open.items().size(), 2 + 15, "saddle, armor and its chest");
					helper.assertTrue(open.items().getFirst().is(Items.SADDLE) && open.items().get(2).is(Items.BREAD), "what is in them, was " + open.items());
					helper.assertValueEqual(open.numbers(), List.of(1, 0), "a donkey has a saddle and no armor");
				})
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void whereTheMouseRestsIsSent(GameTestHelper helper) {
		Two two = two(helper);
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					two.opens((id, inventory, p) -> ChestMenu.threeRows(id, inventory));
					two.runner().containerMenu.getSlot(4).set(new ItemStack(Items.TRIDENT));
					// In the own slots below the chest.
					two.runner().containerMenu.getSlot(27).set(new ItemStack(Items.BUNDLE));
					tells(two.runner(), new OwnScreenPayload(false, two.runner().containerMenu.containerId, 4, -1));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(two.open().pointed().is(Items.TRIDENT), "in the chest, was " + two.open().pointed());
					tells(two.runner(), new OwnScreenPayload(false, two.runner().containerMenu.containerId, 27, -1));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(two.open().pointed().is(Items.BUNDLE), "in the own slots, was " + two.open().pointed());
					tells(two.runner(), new OwnScreenPayload(false, two.runner().containerMenu.containerId + 1, 4, -1));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(two.open().pointed().isEmpty(), "a slot of another menu, was " + two.open().pointed());
					tells(two.runner(), new OwnScreenPayload(false, two.runner().containerMenu.containerId, 4000, -1));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(two.open().pointed().isEmpty(), "no such slot, was " + two.open().pointed());
					closes(two.runner());
					two.runner().getInventory().setItem(12, new ItemStack(Items.ELYTRA));
					tells(two.runner(), new OwnScreenPayload(true, 0, 12, -1));
				})
				.thenIdle(2)
				.thenExecute(() -> helper.assertTrue(two.open().pointed().is(Items.ELYTRA), "in the own inventory, was " + two.open().pointed()))
				.thenSucceed();
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void bookInTheHandIsSent(GameTestHelper helper) {
		Two two = two(helper);
		Function<OpenContainer, String> page = open -> open.page().map(Component::getString).orElse("none");
		helper.startSequence()
				.thenIdle(2)
				.thenExecute(() -> {
					two.runner().setItemSlot(EquipmentSlot.OFFHAND, written("Move quietly", "Watch your clank"));
					two.runner().getInventory().setItem(3, new ItemStack(Items.BREAD));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(two.seen().isEmpty(), "only held");
					tells(two.runner(), new OwnScreenPayload(false, 0, -1, 1));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					kind(helper, two.open(), "ghostcam:book");
					helper.assertValueEqual(page.apply(two.open()), "Watch your clank", "the open page");
					helper.assertValueEqual(two.open().numbers(), List.of(1, 2), "of two");
					tells(two.runner(), new OwnScreenPayload(false, 0, -1, 7));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(two.seen().isEmpty(), "a page it has not, was " + two.seen());
					tells(two.runner(), new OwnScreenPayload(false, 0, -1, 0));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertValueEqual(page.apply(two.open()), "Move quietly", "the first page");
					two.runner().connection.handlePlayerInput(new ServerboundPlayerInputPacket(new Input(true, false, false, false, false, false, false)));
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(two.seen().isEmpty(), "nobody reads and walks");
					tells(two.runner(), new OwnScreenPayload(false, 0, -1, 0));
					two.runner().setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
				})
				.thenIdle(2)
				.thenExecute(() -> helper.assertTrue(two.seen().isEmpty(), "no book in the hand"))
				.thenSucceed();
	}
}
