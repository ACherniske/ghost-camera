package ghostcam.server;

import ghostcam.GhostCam;
import ghostcam.net.TargetInfoPayload.OpenContainer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.LecternMenu;
import net.minecraft.world.item.ItemStack;

/**
 * What a player has open in front of them. The numbers:
 * <ul>
 * <li>furnaces: how far the arrow is, 0 to 24, and how much fire is left, 0 to 14
 * <li>brewing stand: how far it is, 0 to 28, and how much fuel is left, 0 to 18
 * <li>anvil: the cost in levels, and whether the player can pay it: 0 yes, 1 no, 2 nobody can
 * <li>enchanting table: three costs, three enchantments, three levels of them, each -1 for none
 * <li>lectern: the open page, from 0, and how many there are
 * <li>their own inventory: the slot of the hotbar in hand, from 0
 * </ul>
 * As coarse as they are drawn, so that a fire is no message every tick.
 */
final class OpenScreen {
	/** Minecraft has no name for it. */
	private static final Identifier INVENTORY = Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "inventory");
	private static final int ARROW = 24;
	private static final int FLAME = 14;
	private static final int BREWED = 28;
	private static final int FUEL = 18;
	/** Minecraft's anvil takes no more. */
	private static final int TOO_EXPENSIVE = 40;

	private OpenScreen() {
	}

	static Optional<OpenContainer> of(ServerPlayer target) {
		if (!target.hasContainerOpen()) {
			return ((MenuMemory) target).ghostcam$inventoryOpen() ? Optional.of(inventory(target)) : Optional.empty();
		}
		AbstractContainerMenu menu = target.containerMenu;
		// A whole book is much to send, and nobody sees more than a page of it.
		boolean book = menu instanceof LecternMenu;
		// With copies: the stacks go on changing.
		List<ItemStack> items = book ? List.of() : menu.slots.stream().filter(s -> s.container != target.getInventory()).map(s -> s.getItem().copy()).toList();
		if (items.isEmpty() && !book) {
			return Optional.empty();
		}
		List<Component> pages = menu instanceof LecternMenu lectern ? pages(lectern.getBook()) : List.of();
		int page = menu instanceof LecternMenu lectern ? lectern.getPage() : 0;
		return Optional.of(new OpenContainer(((MenuMemory) target).ghostcam$menuTitle(), items, menu.getCarried().copy(), kind(menu),
				book ? List.of(page, pages.size()) : numbers(menu, target), page >= 0 && page < pages.size() ? Optional.of(pages.get(page)) : Optional.empty()));
	}

	/** Helmet to boots, the offhand, the three rows, the hotbar, and what is crafted if anything is. */
	private static OpenContainer inventory(ServerPlayer target) {
		var inventory = target.getInventory();
		var menu = target.inventoryMenu;
		var items = new ArrayList<ItemStack>();
		for (var slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND)) {
			items.add(target.getItemBySlot(slot).copy());
		}
		int hotbar = Inventory.getSelectionSize();
		IntStream.concat(IntStream.range(hotbar, Inventory.INVENTORY_SIZE), IntStream.range(0, hotbar)).forEach(i -> items.add(inventory.getItem(i).copy()));
		var crafting = IntStream.range(InventoryMenu.RESULT_SLOT, InventoryMenu.CRAFT_SLOT_END).mapToObj(i -> menu.getSlot(i).getItem().copy()).toList();
		if (!crafting.stream().allMatch(ItemStack::isEmpty)) {
			items.addAll(crafting);
		}
		return new OpenContainer(Component.translatable("container.inventory"), List.copyOf(items), menu.getCarried().copy(), Optional.of(INVENTORY), List.of(inventory.getSelectedSlot()), Optional.empty());
	}

	private static Optional<Identifier> kind(AbstractContainerMenu menu) {
		try {
			return Optional.ofNullable(BuiltInRegistries.MENU.getKey(menu.getType()));
		} catch (UnsupportedOperationException e) {
			// Minecraft's way to say that this menu has none.
			return Optional.empty();
		}
	}

	private static List<Integer> numbers(AbstractContainerMenu menu, ServerPlayer target) {
		return switch (menu) {
			case AbstractFurnaceMenu furnace -> List.of((int) (furnace.getBurnProgress() * ARROW), furnace.isLit() ? (int) Math.ceil(furnace.getLitProgress() * FLAME) : 0);
			case BrewingStandMenu stand -> {
				int left = stand.getBrewingTicks();
				int all = Math.max(1, stand.getTotalBrewingTicks());
				yield List.of(left > 0 ? Math.clamp(BREWED * (all - left) / all, 0, BREWED) : 0, Math.clamp((FUEL * stand.getFuel() + 19) / 20, 0, FUEL));
			}
			case AnvilMenu anvil -> {
				int cost = anvil.getCost();
				boolean pays = target.hasInfiniteMaterials() || target.experienceLevel >= cost;
				yield List.of(cost, cost >= TOO_EXPENSIVE && !target.hasInfiniteMaterials() ? 2 : pays ? 0 : 1);
			}
			case EnchantmentMenu table -> {
				var all = new ArrayList<Integer>();
				for (int[] three : new int[][] {table.costs, table.enchantClue, table.levelClue}) {
					IntStream.of(three).forEach(all::add);
				}
				yield List.copyOf(all);
			}
			default -> List.of();
		};
	}

	private static List<Component> pages(ItemStack book) {
		var written = book.get(DataComponents.WRITTEN_BOOK_CONTENT);
		if (written != null) {
			return written.getPages(true);
		}
		var writable = book.get(DataComponents.WRITABLE_BOOK_CONTENT);
		return writable == null ? List.of() : writable.getPages(true).<Component>map(Component::literal).toList();
	}
}
