package ghostcam.server;

import ghostcam.GhostCam;
import ghostcam.mixin.MerchantMenuAccess;
import ghostcam.mixin.MountMenuAccess;
import ghostcam.net.TargetInfoPayload.OpenContainer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.AbstractMountInventoryMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.CrafterMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.LecternMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * What a player has open in front of them. The numbers:
 * <ul>
 * <li>furnaces: how far the arrow is, 0 to 24, and how much fire is left, 0 to 14
 * <li>brewing stand: how far it is, 0 to 28, and how much fuel is left, 0 to 18
 * <li>anvil: the cost in levels, and whether the player can pay it: 0 yes, 1 no, 2 nobody can
 * <li>enchanting table: three costs, three enchantments, three levels of them, each -1 for none
 * <li>lectern: the open page, from 0, and how many there are
 * <li>a book in the hand: the same
 * <li>their own inventory: the slot of the hotbar in hand, from 0
 * <li>crafter: a bit for each slot that is locked
 * <li>beacon: its levels, and its two powers as Minecraft sends them, 0 for none
 * <li>villager: which trade is paid for, -1 for none, and a bit for each that is sold out
 * <li>horses and others that are ridden: whether it can have a saddle, and armor
 * </ul>
 * As coarse as they are drawn, so that a fire is no message every tick.
 */
final class OpenScreen {
	/** Minecraft has no name for it. */
	private static final Identifier INVENTORY = Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "inventory");
	/** Nor for what a horse carries. */
	private static final Identifier MOUNT = Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "mount");
	private static final Identifier BOOK = Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "book");
	private static final int CRAFTER_SLOTS = 9;
	private static final int ARROW = 24;
	private static final int FLAME = 14;
	private static final int BREWED = 28;
	private static final int FUEL = 18;
	/** Minecraft's anvil takes no more. */
	private static final int TOO_EXPENSIVE = 40;

	private OpenScreen() {
	}

	static Optional<OpenContainer> of(ServerPlayer target) {
		var memory = (MenuMemory) target;
		if (!target.hasContainerOpen()) {
			return memory.ghostcam$inventoryOpen() ? Optional.of(inventory(target)) : bookInHand(target, memory.ghostcam$ownScreen().page());
		}
		AbstractContainerMenu menu = target.containerMenu;
		if (menu instanceof LecternMenu lectern) {
			// A whole book is much to send, and nobody sees more than a page of it.
			return Optional.of(book(memory.ghostcam$menuTitle(), kind(menu), pages(lectern.getBook()), lectern.getPage()));
		}
		// With copies: the stacks go on changing.
		var items = new ArrayList<ItemStack>(menu.slots.stream().filter(s -> s.container != target.getInventory()).map(s -> s.getItem().copy()).toList());
		if (items.isEmpty()) {
			return Optional.empty();
		}
		if (menu instanceof MerchantMenu merchant) {
			for (MerchantOffer offer : merchant.getOffers()) {
				items.addAll(List.of(offer.getCostA().copy(), offer.getCostB().copy(), offer.getResult().copy()));
			}
		}
		return Optional.of(new OpenContainer(title(menu, memory), List.copyOf(items), menu.getCarried().copy(), pointed(target, menu), kind(menu), numbers(menu, target), Optional.empty()));
	}

	private static Component title(AbstractContainerMenu menu, MenuMemory memory) {
		return switch (menu) {
			// These do not go the way of the other menus.
			case AbstractMountInventoryMenu mount -> ((MountMenuAccess) mount).ghostcam$mount().getDisplayName();
			case MerchantMenu merchant when ((MerchantMenuAccess) merchant).ghostcam$trader() instanceof Villager villager ->
					Component.translatable("merchant.title", memory.ghostcam$menuTitle(), Component.translatable("merchant.level." + villager.getVillagerData().level()));
			default -> memory.ghostcam$menuTitle();
		};
	}

	/** Where the mouse rests, if the player's own client has told. */
	private static ItemStack pointed(ServerPlayer target, AbstractContainerMenu menu) {
		var screen = ((MenuMemory) target).ghostcam$ownScreen();
		return screen.menu() == menu.containerId && screen.slot() >= 0 && screen.slot() < menu.slots.size() ? menu.getSlot(screen.slot()).getItem().copy() : ItemStack.EMPTY;
	}

	private static OpenContainer book(Component title, Optional<Identifier> kind, List<Component> pages, int page) {
		return new OpenContainer(title, List.of(), ItemStack.EMPTY, ItemStack.EMPTY, kind, List.of(page, pages.size()), page >= 0 && page < pages.size() ? Optional.of(pages.get(page)) : Optional.empty());
	}

	/** A signed one: what somebody still writes is known only to their own client. */
	private static Optional<OpenContainer> bookInHand(ServerPlayer target, int page) {
		if (page < 0) {
			return Optional.empty();
		}
		return Stream.of(target.getMainHandItem(), target.getOffhandItem()).filter(s -> s.has(DataComponents.WRITTEN_BOOK_CONTENT)).findFirst()
				.map(s -> book(s.getHoverName(), Optional.of(BOOK), pages(s), page)).filter(b -> b.page().isPresent());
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
		return new OpenContainer(Component.translatable("container.inventory"), List.copyOf(items), menu.getCarried().copy(), pointed(target, menu), Optional.of(INVENTORY), List.of(inventory.getSelectedSlot()), Optional.empty());
	}

	private static Optional<Identifier> kind(AbstractContainerMenu menu) {
		if (menu instanceof AbstractMountInventoryMenu) {
			return Optional.of(MOUNT);
		}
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
				//? if >=26.3 {
				int all = Math.max(1, stand.getTotalBrewingTicks());
				//?} else
				//int all = 400;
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
			case CrafterMenu crafter -> List.of(bits(CRAFTER_SLOTS, crafter::isSlotDisabled));
			case BeaconMenu beacon -> List.of(beacon.getLevels(), BeaconMenu.encodeEffect(beacon.getPrimaryEffect()), BeaconMenu.encodeEffect(beacon.getSecondaryEffect()));
			case MerchantMenu merchant -> {
				var offers = merchant.getOffers();
				yield List.of(chosen(merchant), bits(Math.min(offers.size(), Integer.SIZE), i -> offers.get(i).isOutOfStock()));
			}
			case AbstractMountInventoryMenu mount -> List.of(mount.getSlot(0).isActive() ? 1 : 0, mount.getSlot(1).isActive() ? 1 : 0);
			default -> List.of();
		};
	}

	private static int bits(int count, IntPredicate set) {
		return IntStream.range(0, count).filter(set).reduce(0, (all, i) -> all | 1 << i);
	}

	/** The trade that what lies in the slots pays for, or -1. */
	private static int chosen(MerchantMenu menu) {
		ItemStack a = menu.getSlot(0).getItem();
		ItemStack b = menu.getSlot(1).getItem();
		ItemStack result = menu.getSlot(2).getItem();
		var offers = menu.getOffers();
		return result.isEmpty() ? -1 : IntStream.range(0, offers.size())
				.filter(i -> ItemStack.isSameItemSameComponents(offers.get(i).getResult(), result) && (offers.get(i).satisfiedBy(a, b) || offers.get(i).satisfiedBy(b, a))).findFirst().orElse(-1);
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
