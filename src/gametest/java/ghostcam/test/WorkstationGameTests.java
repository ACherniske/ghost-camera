package ghostcam.test;

import static ghostcam.test.EntityGameTests.follow;
import static ghostcam.test.EntityGameTests.infos;

import ghostcam.core.zone.Access;
import ghostcam.core.zone.Zone;
import ghostcam.net.InventoryOpenPayload;
import ghostcam.net.TargetInfoPayload.OpenContainer;
import ghostcam.server.GhostSessions;
import ghostcam.server.MenuMemory;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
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
		player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new InventoryOpenPayload()));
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
						addSlot(new Slot(things, 0, 0, 0));
						addSlot(new Slot(things, 1, 0, 0));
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
}
