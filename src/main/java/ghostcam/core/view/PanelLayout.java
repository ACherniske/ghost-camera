package ghostcam.core.view;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the things of an open menu go on its panel, simpler than Minecraft's own screen. The title is above {@link #TOP}.
 *
 * @param width at least; a long title needs more
 * @param slots which item of the menu goes where
 * @param marks everything else
 */
public record PanelLayout(int width, int height, List<Slot> slots, List<Mark> marks) {
	/** Nothing is nearer to the edge. */
	public static final int EDGE = 7;
	/** Everything is below. */
	public static final int TOP = 18;

	/** The player's own inventory, for which Minecraft has no name. */
	public static final String INVENTORY = "ghostcam:inventory";
	/** Which items of it are what: before these come helmet to boots. */
	public static final int OFFHAND = 4;
	public static final int HOTBAR = 32;
	private static final int CRAFTED = 41;

	private static final int COLUMNS = 9;
	private static final int LEFT = 8;
	private static final int BIG = 26;
	private static final int ARROW_WIDTH = 22;
	private static final int ARROW_HEIGHT = 15;
	private static final int LINE = 9;
	/** Enough for Projectile Protection IV. */
	private static final int OFFER_WIDTH = 160;
	/** What Minecraft's book has room for. */
	private static final int PAGE_WIDTH = 114;
	private static final int PAGE_LINES = 14;

	/** @param index in the menu */
	public record Slot(int index, int x, int y, int size) {
	}

	/** @param number which of the menu's numbers it shows, -1 for none */
	public record Mark(MarkKind kind, int x, int y, int width, int height, int number) {
	}

	public enum MarkKind {
		ARROW, PLUS, FLAME, BUBBLES, BREW, FUEL, COST, OFFER, PAGE, PAGE_NUMBER
	}

	/**
	 * @param kind as Minecraft calls the menu; anything unknown is rows of slots
	 * @param items how many the menu has
	 * @param roomy whether the slots have some air around the item
	 * @param most how high it may be: rows that do not fit are left out
	 */
	public static PanelLayout of(String kind, int items, boolean roomy, int most) {
		var b = new Builder(roomy);
		boolean known = switch (kind) {
			case "minecraft:crafting" -> items == 10 && b.crafting(1, 0);
			case "minecraft:crafter_3x3" -> items == 10 && b.crafting(0, 9);
			case "minecraft:furnace", "minecraft:blast_furnace", "minecraft:smoker" -> items == 3 && b.furnace();
			case "minecraft:brewing_stand" -> items == 5 && b.brewing();
			case "minecraft:anvil" -> items == 3 && b.anvil();
			case "minecraft:cartography_table" -> items == 3 && b.twoToOne();
			case "minecraft:grindstone" -> items == 3 && b.inARow(2);
			case "minecraft:smithing", "minecraft:loom" -> items == 4 && b.inARow(3);
			case "minecraft:stonecutter" -> items == 2 && b.inARow(1);
			case "minecraft:enchantment" -> items == 2 && b.enchanting();
			case INVENTORY -> (items == HOTBAR + COLUMNS || items == CRAFTED + 5) && b.inventory(items > CRAFTED);
			case "minecraft:lectern" -> items == 0 && b.lectern();
			default -> false;
		};
		if (!known) {
			b.rows(items, kind.equals("minecraft:generic_3x3") ? 3 : COLUMNS, most);
		}
		return b.done();
	}

	private static final class Builder {
		private final List<Slot> slots = new ArrayList<>();
		private final List<Mark> marks = new ArrayList<>();
		private final int size;
		private final int pitch;
		private final int top;
		private int right = LEFT;
		private int bottom;

		Builder(boolean roomy) {
			size = roomy ? 20 : 18;
			// Lines need a gap between them, the sunk slots of Minecraft do not.
			pitch = roomy ? 21 : 18;
			top = roomy ? 23 : TOP;
			bottom = top;
		}

		private void slot(int index, int x, int y, int size) {
			slots.add(new Slot(index, x, y, size));
			reach(x + size, y + size);
		}

		private void mark(MarkKind kind, int x, int y, int width, int height, int number) {
			marks.add(new Mark(kind, x, y, width, height, number));
			reach(x + width, y + height);
		}

		private void reach(int x, int y) {
			right = Math.max(right, x);
			bottom = Math.max(bottom, y);
		}

		/** From here to what comes out. */
		private void arrowTo(int result, int x, int middle, int number) {
			mark(MarkKind.ARROW, x + 7, middle - ARROW_HEIGHT / 2, ARROW_WIDTH, ARROW_HEIGHT, number);
			slot(result, x + 14 + ARROW_WIDTH, middle - BIG / 2, BIG);
		}

		boolean crafting(int first, int result) {
			for (int i = 0; i < 9; i++) {
				slot(first + i, LEFT + i % 3 * pitch, top + i / 3 * pitch, size);
			}
			arrowTo(result, right, (top + bottom) / 2, -1);
			return true;
		}

		boolean furnace() {
			int x = LEFT + 8;
			slot(0, x, top, size);
			mark(MarkKind.FLAME, x + size / 2 - 7, top + size + 1, 14, 14, 1);
			slot(1, x, top + size + 16, size);
			arrowTo(2, x + size + 5, (top + bottom) / 2, 0);
			return true;
		}

		boolean brewing() {
			int middle = LEFT + size + 12 + 14 + size / 2;
			slot(4, LEFT, top, size);
			mark(MarkKind.FUEL, LEFT + size / 2 - 9, top + size + 3, 18, 4, 1);
			slot(3, middle - size / 2, top, size);
			mark(MarkKind.BUBBLES, middle - size / 2 - 16, top + 2, 12, 29, 0);
			mark(MarkKind.BREW, middle + size / 2 + 5, top + 3, 9, 28, 0);
			for (int i = 0; i < 3; i++) {
				slot(i, middle - size / 2 + (i - 1) * (size + 5), top + 35, size);
			}
			return true;
		}

		boolean twoToOne() {
			int middle = top + BIG / 2;
			slot(0, LEFT, middle - size / 2, size);
			mark(MarkKind.PLUS, right + 5, middle - 4, 5, LINE, -1);
			slot(1, right + 5, middle - size / 2, size);
			arrowTo(2, right, middle, -1);
			return true;
		}

		boolean anvil() {
			twoToOne();
			mark(MarkKind.COST, LEFT, bottom + 5, right - LEFT, LINE, 0);
			return true;
		}

		/** Some slots, then what they make. */
		boolean inARow(int from) {
			int middle = top + BIG / 2;
			for (int i = 0; i < from; i++) {
				slot(i, LEFT + i * pitch, middle - size / 2, size);
			}
			arrowTo(from, right, middle, -1);
			return true;
		}

		boolean enchanting() {
			int height = size + 1;
			for (int i = 0; i < 3; i++) {
				mark(MarkKind.OFFER, LEFT + size + 8, top + i * (height + 2), OFFER_WIDTH, height, i);
			}
			int middle = (top + bottom) / 2;
			slot(0, LEFT, middle - 3 - size, size);
			slot(1, LEFT, middle + 3, size);
			return true;
		}

		boolean lectern() {
			mark(MarkKind.PAGE, LEFT + 2, top + 1, PAGE_WIDTH + 2, PAGE_LINES * LINE, -1);
			mark(MarkKind.PAGE_NUMBER, LEFT, bottom + 4, PAGE_WIDTH + 6, LINE, 0);
			return true;
		}

		/** Armor, offhand, the rows, the hotbar, and below what is crafted. */
		boolean inventory(boolean crafts) {
			int left = LEFT + 2 * pitch + 8;
			int low = top + 3 * pitch + 5;
			for (int i = 0; i < OFFHAND; i++) {
				// As high as the rows and the hotbar together.
				slot(i, LEFT, top + (low - top) * i / 3, size);
			}
			slot(OFFHAND, LEFT + pitch, low, size);
			for (int i = OFFHAND + 1; i < CRAFTED; i++) {
				int place = i - OFFHAND - 1;
				slot(i, left + place % COLUMNS * pitch, i < HOTBAR ? top + place / COLUMNS * pitch : low, size);
			}
			if (crafts) {
				int y = bottom + 5;
				for (int i = 0; i < 4; i++) {
					slot(CRAFTED + 1 + i, left + i % 2 * pitch, y + i / 2 * pitch, size);
				}
				int end = left + 2 * pitch;
				mark(MarkKind.ARROW, end + 7, y + pitch - ARROW_HEIGHT / 2, ARROW_WIDTH, ARROW_HEIGHT, -1);
				slot(CRAFTED, end + 14 + ARROW_WIDTH, y + pitch - size / 2, size);
			}
			return true;
		}

		void rows(int items, int columns, int most) {
			int rows = Math.clamp((most - top - EDGE - 1) / pitch, 1, Math.max(1, (items + columns - 1) / columns));
			for (int i = 0; i < Math.min(items, rows * columns); i++) {
				slot(i, LEFT + i % columns * pitch, top + i / columns * pitch, size);
			}
		}

		PanelLayout done() {
			return new PanelLayout(right + LEFT, bottom + EDGE, List.copyOf(slots), List.copyOf(marks));
		}
	}
}
