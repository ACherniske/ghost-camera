package ghostcam.client.ui;

import ghostcam.core.camera.ClientSettings;
import ghostcam.core.view.PanelLayout;
import ghostcam.core.view.PanelLayout.Mark;
import ghostcam.core.view.PanelLayout.Slot;
import ghostcam.net.TargetInfoPayload.OpenContainer;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.jspecify.annotations.Nullable;

/** What the followed player has open, at the side of the picture where the player is not: a chest, or a workstation and what it is doing. */
final class ContainerPanel {
	/** From the edge of the picture. */
	private static final int MARGIN = 6;
	/** Half the width of a player who is not far away. */
	private static final int PLAYER = 12;
	private static final int LINE = 9;
	/** Minecraft's outlines for what could be worn, as the inventory begins. */
	private static final List<String> WORN = List.of("helmet", "chestplate", "leggings", "boots", "shield");
	private static final int TITLE_X = 8;
	private static final int TITLE_Y = 6;

	/** Where the page is in an open book. */
	private static final int PAGE_X = 16;
	private static final int PAGE_Y = 30;
	private static final int PAGE_WIDTH = 114;
	private static final int PAGE_LINES = 14;
	private static final int PAGE_NUMBER_RIGHT = 128;
	private static final int PAGE_NUMBER_Y = 15;
	/** From a panel to the note below it. */
	private static final int NOTE_GAP = 3;

	/** So that at least a few lines fit. */
	private static final int NOTE_ROOM = 54;

	private static double lift;
	private static long liftedAt;

	private final GuiGraphicsExtractor graphics;
	private final Font font = Minecraft.getInstance().font;
	private final OpenContainer open;
	private final PanelLook look;

	private ContainerPanel(GuiGraphicsExtractor graphics, OpenContainer open, PanelLook look) {
		this.graphics = graphics;
		this.open = open;
		this.look = look;
	}

	/** Slides in from its side. {@code in} is how far, from 0 to 1. */
	static void extract(GuiGraphicsExtractor graphics, OpenContainer open, boolean left, ClientSettings.Panel panel, double in) {
		new ContainerPanel(graphics, open, PanelLook.valueOf(panel.name())).extract(left, in);
	}

	/** How much of the picture's width it takes from its side when it is all there. */
	static double reach(GuiGraphicsExtractor graphics, OpenContainer open, ClientSettings.Panel panel) {
		return new ContainerPanel(graphics, open, PanelLook.valueOf(panel.name())).measure().reach();
	}

	/** Around the middle, without a note. */
	static void example(GuiGraphicsExtractor graphics, OpenContainer open, ClientSettings.Panel style) {
		var panel = new ContainerPanel(graphics, open, PanelLook.valueOf(style.name()));
		var size = panel.measure();
		graphics.pose().translate(-size.width / 2, -size.height / 2);
		panel.inside(size);
	}

	private record Size(PanelLayout layout, int width, int height, int border, int noteTop, float scale) {
		private double reach() {
			return (width + border) * scale + MARGIN;
		}
	}

	private Size measure() {
		boolean book = book();
		var layout = PanelLayout.of(kind(), open.items().size(), look.roomy, graphics.guiHeight() - 2 * (look.border + MARGIN));
		int width = book ? PanelLook.BOOK_WIDTH : Math.max(layout.width(), Math.max(font.width(open.title()), font.width(cost())) + 2 * TITLE_X);
		int height = book ? PanelLook.BOOK_HEIGHT : layout.height();
		int border = book ? 0 : look.border;
		int noteTop = height + border + NOTE_GAP + look.border;
		// The same with a note and without, or it would change as the mouse moves.
		return new Size(layout, width, height, border, noteTop, scale(width + 2 * border, book ? 0 : border + noteTop + NOTE_ROOM + look.border));
	}

	private String kind() {
		return open.kind().map(Identifier::toString).orElse("");
	}

	private boolean book() {
		return kind().equals("minecraft:lectern") || kind().equals("ghostcam:book");
	}

	private void extract(boolean left, double in) {
		boolean book = book();
		var size = measure();
		int width = size.width;
		int height = size.height;
		int border = size.border;
		int noteTop = size.noteTop;
		float scale = size.scale;
		var note = note();
		int most = (int) ((graphics.guiHeight() - 2 * MARGIN) / scale) - border - noteTop - look.border;
		double top = (graphics.guiHeight() - height * scale) / 2;
		double over = note == null ? 0 : top + (noteTop + note.height(most) + look.border) * scale - (graphics.guiHeight() - MARGIN);
		// Up, if there is no room for it below, but not out of the picture.
		top -= lift(Math.clamp(over, 0, Math.max(0, top - border * scale - MARGIN)));
		var pose = graphics.pose();
		pose.pushMatrix();
		double shown = size.reach() * in;
		pose.translate((float) Math.round(left ? shown - width * scale : graphics.guiWidth() - shown), Math.round(top));
		pose.scale(scale);
		if (book) {
			look.book(graphics);
			page();
		} else {
			inside(size);
		}
		if (note != null) {
			pose.translate(left ? 0 : width - note.width(), noteTop);
			note.extract(graphics, look, most, accent());
		}
		pose.popMatrix();
	}

	private void inside(Size size) {
		var layout = size.layout;
		look.panel(graphics, size.width, size.height, font.width(open.title()), accent());
		text(open.title(), TITLE_X, TITLE_Y, look.ink);
		// What is narrower than its title is in the middle.
		int aside = (size.width - layout.width()) / 2;
		graphics.pose().translate(aside, 0);
		layout.slots().forEach(this::slot);
		layout.marks().forEach(this::mark);
		graphics.pose().translate(-aside, 0);
	}

	/** Softly there, except in a panel that has just opened. */
	private static double lift(double to) {
		long now = Util.getMillis();
		double seconds = (now - liftedAt) / 1000.0;
		liftedAt = now;
		lift = seconds > 0.5 ? to : lift + (to - lift) * (1 - Math.exp(-10 * seconds));
		return lift;
	}

	/** About what the mouse holds, or what it rests on, or else what it is all about here. */
	private @Nullable ItemNote note() {
		if (!open.carried().isEmpty()) {
			return new ItemNote(open.carried());
		}
		int[] main = switch (kind()) {
			case "minecraft:crafting" -> new int[] {0};
			case "minecraft:crafter_3x3" -> new int[] {9};
			case "minecraft:anvil", "minecraft:grindstone", "minecraft:cartography_table" -> new int[] {2, 0};
			case "minecraft:smithing" -> new int[] {3, 1};
			case "minecraft:enchantment" -> new int[] {0};
			case "minecraft:merchant" -> new int[] {2};
			case PanelLayout.INVENTORY -> new int[] {PanelLayout.HOTBAR + number(0)};
			default -> new int[0];
		};
		return Stream.concat(Stream.of(open.pointed()), Arrays.stream(main).filter(i -> i < open.items().size()).mapToObj(open.items()::get))
				.filter(s -> !s.isEmpty()).map(ItemNote::new).filter(ItemNote::says).findFirst().orElse(null);
	}

	/** Smaller if it would cover a player in the middle or be too high, but only so that the pixels stay sharp. */
	private float scale(int width, int height) {
		int gui = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
		int room = graphics.guiWidth() / 2 - PLAYER - MARGIN;
		int pixels = gui;
		// Not so small that it is hard to read, unless it would hide the player.
		int least = width + MARGIN > graphics.guiWidth() / 2 ? (gui + 1) / 2 : (2 * gui + 2) / 3;
		while (pixels > least && width * pixels > room * gui) {
			pixels--;
		}
		while (pixels > (gui + 1) / 2 && height * pixels > (graphics.guiHeight() - 2 * MARGIN) * gui) {
			pixels--;
		}
		return pixels / (float) gui;
	}

	private int accent() {
		return switch (kind()) {
			case "minecraft:crafting", "minecraft:crafter_3x3" -> 0xC49054;
			case "minecraft:furnace", "minecraft:blast_furnace", "minecraft:smoker" -> 0xEC8030;
			case "minecraft:brewing_stand" -> 0x5CBEC8;
			case "minecraft:enchantment" -> 0xA860E8;
			case "minecraft:anvil", "minecraft:grindstone", "minecraft:stonecutter", "minecraft:smithing" -> 0x969CAA;
			case "minecraft:loom" -> 0xD8607A;
			case "minecraft:cartography_table" -> 0x7A9660;
			case "minecraft:shulker_box" -> 0xA878B0;
			case "minecraft:beacon" -> 0x5CC8C0;
			case "minecraft:merchant" -> 0x5FA04E;
			case PanelLayout.MOUNT -> 0xA87848;
			case PanelLayout.INVENTORY -> 0x7A9660;
			default -> 0xC89040;
		};
	}

	private void text(Component text, int x, int y, int color) {
		graphics.text(font, text, x, y, color, look.shadow);
	}

	/** One of the numbers that belong to the menu, or 0. */
	private int number(int index) {
		return index >= 0 && index < open.numbers().size() ? open.numbers().get(index) : 0;
	}

	private void slot(Slot slot) {
		ItemStack stack = open.items().get(slot.index());
		int inset = look.inset(slot.size());
		String outline = null;
		boolean selected = false;
		switch (kind()) {
			case PanelLayout.INVENTORY -> {
				outline = slot.index() < WORN.size() ? WORN.get(slot.index()) : null;
				selected = slot.index() == PanelLayout.HOTBAR + number(0);
			}
			case PanelLayout.MOUNT -> {
				if (slot.index() < 2 && number(slot.index()) == 0) {
					return;
				}
				// Without a saddle it is a llama.
				outline = slot.index() == 0 ? "saddle" : slot.index() > 1 ? null : number(0) == 0 ? "llama_armor" : "horse_armor";
			}
			case "minecraft:merchant" -> {
				if (slot.index() >= 3 && slot.index() % 3 == 1 && stack.isEmpty()) {
					return;
				}
				selected = slot.index() % 3 == 2 && slot.index() / 3 - 1 == number(0) && number(0) >= 0;
			}
			case "minecraft:crafter_3x3" -> {
				if (slot.index() < 9 && (number(0) >> slot.index() & 1) != 0) {
					locked(slot);
					return;
				}
			}
			default -> { }
		}
		look.slot(graphics, slot.x(), slot.y(), slot.size(), slot.size());
		if (stack.isEmpty() && outline != null) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, game("slot/" + outline), slot.x() + inset, slot.y() + inset, 16, 16, look.hint);
		}
		if (selected) {
			look.selected(graphics, slot.x(), slot.y(), slot.size());
		}
		item(stack, slot.x() + inset, slot.y() + inset);
	}

	private void locked(Slot slot) {
		if (look == PanelLook.INVENTORY) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, game("crafter/disabled_slot"), slot.x(), slot.y(), 18, 18);
			return;
		}
		look.slot(graphics, slot.x(), slot.y(), slot.size(), slot.size());
		cross(slot.x() + 5, slot.y() + 5, slot.size() - 11, look.pale);
		cross(slot.x() + 6, slot.y() + 5, slot.size() - 11, look.pale);
	}

	private void cross(int x, int y, int size, int color) {
		for (int i = 0; i < size; i++) {
			graphics.fill(x + i, y + i, x + i + 1, y + i + 1, color);
			if (i != size - 1 - i) {
				graphics.fill(x + size - 1 - i, y + i, x + size - i, y + i + 1, color);
			}
		}
	}

	private void item(ItemStack stack, int x, int y) {
		if (!stack.isEmpty()) {
			graphics.fakeItem(stack, x, y);
			graphics.itemDecorations(font, stack, x, y);
		}
	}

	private void mark(Mark mark) {
		switch (mark.kind()) {
			case ARROW -> {
				arrow(mark, look.pale, mark.width());
				if (mark.number() >= 0) {
					arrow(mark, look.full, Math.min(mark.width(), number(mark.number()) * mark.width() / 23));
				} else if (look != PanelLook.INVENTORY) {
					arrow(mark, look.full, mark.width());
				}
			}
			case PLUS -> {
				int color = look == PanelLook.INVENTORY ? look.pale : look.full;
				graphics.fill(mark.x(), mark.y() + 4, mark.x() + 5, mark.y() + 5, color);
				graphics.fill(mark.x() + 2, mark.y() + 2, mark.x() + 3, mark.y() + 7, color);
			}
			case FLAME -> part(mark, look == PanelLook.INVENTORY ? game("furnace/lit_progress") : PanelLook.sprite("flame"), -1, number(mark.number()), true);
			case BUBBLES -> {
				boolean brews = number(mark.number()) > 0;
				// They rise again and again.
				int high = brews ? (int) (System.currentTimeMillis() / 60 % (mark.height() + 1)) : 0;
				part(mark, look == PanelLook.INVENTORY ? game("brewing_stand/bubbles") : PanelLook.sprite("bubbles"), look == PanelLook.INVENTORY ? -1 : look.full, high, true);
			}
			case BREW -> {
				part(mark, PanelLook.sprite("brew"), look.pale, mark.height(), false);
				part(mark, PanelLook.sprite("brew"), look.full, number(mark.number()), false);
			}
			case FUEL -> {
				graphics.fill(mark.x(), mark.y(), mark.x() + mark.width(), mark.y() + mark.height(), look.pale);
				int wide = Math.min(mark.width(), number(mark.number()));
				if (wide > 0) {
					graphics.blitSprite(RenderPipelines.GUI_TEXTURED, game("brewing_stand/fuel_length"), mark.width(), mark.height(), 0, 0, mark.x(), mark.y(), wide, mark.height());
				}
			}
			case COST -> {
				// The light colours are for dark boxes, and Minecraft's window has none here.
				text(cost(), mark.x(), mark.y(), number(1) != 0 ? look.dark() : look == PanelLook.INVENTORY ? PanelLook.PARCHMENT.good : look.good);
			}
			case OFFER -> offer(mark);
			case PYRAMID -> pyramid(mark);
			case POWER -> power(mark);
			case TRADE -> {
				boolean soldOut = (number(1) >> mark.number() & 1) != 0;
				arrow(mark, soldOut || look == PanelLook.INVENTORY ? look.pale : look.full, mark.width());
				if (soldOut) {
					cross(mark.x() + 3, mark.y() + 4, 7, look.dark());
				}
			}
		}
	}

	/** The beacon and what it stands on. */
	private void pyramid(Mark mark) {
		int middle = mark.x() + mark.width() / 2;
		graphics.fill(middle - 3, mark.y(), middle + 3, mark.y() + 6, 0xFF000000 | accent());
		for (int i = 0; i < 4; i++) {
			int half = mark.width() / 2 - 4 * (3 - i);
			int y = mark.y() + 7 + 6 * i;
			graphics.fill(middle - half, y, middle + half, y + 5, i < number(mark.number()) ? 0xFF000000 | accent() : look.pale);
		}
	}

	/** Both powers the same makes it a strong one. */
	private void power(Mark mark) {
		int id = number(mark.number());
		boolean second = mark.number() == 2;
		if (second && (number(0) < 4 || id != 0 && id == number(1))) {
			return;
		}
		look.slot(graphics, mark.x(), mark.y(), mark.height(), mark.height());
		var effect = BeaconMenu.decodeEffect(id);
		if (effect == null) {
			return;
		}
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, Hud.getMobEffectSprite(effect), mark.x() + 1, mark.y() + 1, 18, 18);
		String name = effect.value().getDisplayName().getString() + (!second && id == number(2) ? " II" : "");
		text(Component.literal(name), mark.x() + mark.height() + 4, mark.y() + 6, look.ink);
	}

	private static Identifier game(String name) {
		return Identifier.withDefaultNamespace("container/" + name);
	}

	/** So many lines of a sprite, from below or from above. */
	private void part(Mark mark, Identifier sprite, int color, int lines, boolean fromBelow) {
		int high = Math.clamp(lines, 0, mark.height());
		if (high > 0) {
			int top = fromBelow ? mark.height() - high : 0;
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, mark.width(), mark.height(), 0, top, mark.x(), mark.y() + top, mark.width(), high, color);
		}
	}

	/** Its first {@code wide} columns. */
	private void arrow(Mark mark, int color, int wide) {
		int shaft = mark.width() - 8;
		int middle = mark.y() + mark.height() / 2;
		graphics.fill(mark.x(), middle - 1, mark.x() + Math.min(wide, shaft), middle + 2, color);
		for (int i = shaft; i < wide; i++) {
			int half = Math.max(0, mark.width() - 1 - i - 1);
			graphics.fill(mark.x() + i, middle - half, mark.x() + i + 1, middle + half + 1, color);
		}
	}

	/** What the anvil wants, or nothing. */
	private Component cost() {
		if (!kind().equals("minecraft:anvil") || number(0) <= 0) {
			return Component.empty();
		}
		return number(1) == 2 ? Component.translatable("container.repair.expensive") : Component.translatable("container.repair.cost", number(0));
	}

	private void offer(Mark mark) {
		look.slot(graphics, mark.x(), mark.y(), mark.width(), mark.height());
		int cost = number(mark.number());
		if (cost <= 0) {
			return;
		}
		int middle = mark.y() + mark.height() / 2;
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, game("enchanting_table/level_" + (mark.number() + 1)), mark.x() + 2, middle - 8, 16, 16);
		var price = Component.literal(String.valueOf(cost));
		int right = mark.x() + mark.width() - 3 - font.width(price);
		text(price, right, middle - 4, look.good);
		int left = mark.x() + 20;
		text(enchantment(number(3 + mark.number()), number(6 + mark.number()), right - 4 - left), left, middle - 4, look == PanelLook.INVENTORY ? 0xFFFFFFFF : look.ink);
	}

	/** With its level, whatever happens to its name. */
	private Component enchantment(int id, int level, int room) {
		var holder = Minecraft.getInstance().level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap().byId(id);
		if (holder == null || level < 1) {
			return Component.empty();
		}
		// As plain text: Minecraft's colours for it are made for a dark tooltip.
		String full = Enchantment.getFullname(holder, level).getString();
		if (font.width(full) <= room) {
			return Component.literal(full);
		}
		String name = holder.value().description().getString();
		String end = "..." + (full.startsWith(name) ? full.substring(name.length()) : "");
		return Component.literal(font.plainSubstrByWidth(name, room - font.width(end)).stripTrailing() + end);
	}

	private void page() {
		open.page().ifPresent(page -> {
			// Minecraft writes in its books in black.
			int color = look == PanelLook.INVENTORY ? 0xFF000000 : look.ink;
			var number = Component.translatable("book.pageIndicator", number(0) + 1, number(1));
			text(number, PAGE_NUMBER_RIGHT - font.width(number), PAGE_NUMBER_Y, color);
			var lines = font.split(page, PAGE_WIDTH);
			for (int i = 0; i < Math.min(lines.size(), PAGE_LINES); i++) {
				graphics.text(font, lines.get(i), PAGE_X, PAGE_Y + i * LINE, color, look.shadow);
			}
		});
	}
}
