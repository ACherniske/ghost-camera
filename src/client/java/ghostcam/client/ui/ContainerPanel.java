package ghostcam.client.ui;

import ghostcam.core.camera.ClientSettings;
import ghostcam.core.view.PanelLayout;
import ghostcam.core.view.PanelLayout.Mark;
import ghostcam.core.view.PanelLayout.Slot;
import ghostcam.net.TargetInfoPayload.OpenContainer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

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

	/** Minecraft's open book, and where its page is. */
	private static final Identifier BOOK = Identifier.withDefaultNamespace("textures/gui/book.png");
	private static final int BOOK_WIDTH = 146;
	private static final int BOOK_HEIGHT = 180;
	private static final Mark BOOK_PAGE = new Mark(PanelLayout.MarkKind.PAGE, 16, 30, 114, 14 * LINE, -1);
	private static final int BOOK_NUMBER_RIGHT = 128;
	private static final int BOOK_NUMBER_Y = 15;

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

	private String kind() {
		return open.kind().map(Identifier::toString).orElse("");
	}

	private void extract(boolean left, double in) {
		boolean book = look == PanelLook.INVENTORY && kind().equals("minecraft:lectern");
		var layout = PanelLayout.of(kind(), open.items().size(), look.roomy, graphics.guiHeight() - 2 * (look.border + MARGIN));
		int width = book ? BOOK_WIDTH : Math.max(layout.width(), Math.max(font.width(open.title()), font.width(cost())) + 2 * TITLE_X);
		int height = book ? BOOK_HEIGHT : layout.height();
		int border = book ? 0 : look.border;
		float scale = scale(width + 2 * border);
		var pose = graphics.pose();
		pose.pushMatrix();
		double shown = ((width + border) * scale + MARGIN) * in;
		pose.translate((float) Math.round(left ? shown - width * scale : graphics.guiWidth() - shown), Math.round((graphics.guiHeight() - height * scale) / 2));
		pose.scale(scale);
		if (book) {
			book();
		} else {
			look.panel(graphics, width, height, font.width(open.title()), accent());
			text(open.title(), TITLE_X, TITLE_Y, look.ink);
			// What is narrower than its title is in the middle.
			pose.translate((width - layout.width()) / 2, 0);
			layout.slots().forEach(this::slot);
			layout.marks().forEach(this::mark);
			pose.translate(-((width - layout.width()) / 2), 0);
		}
		if (!open.carried().isEmpty()) {
			// Nobody tells the server where the mouse is.
			item(open.carried(), width - 16, height + border + 4);
		}
		pose.popMatrix();
	}

	/** Smaller if it would cover a player in the middle, but only so that the pixels stay sharp. */
	private float scale(int width) {
		int gui = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
		int room = graphics.guiWidth() / 2 - PLAYER - MARGIN;
		int pixels = gui;
		// Not so small that it is hard to read, unless it would hide the player.
		int least = width + MARGIN > graphics.guiWidth() / 2 ? (gui + 1) / 2 : (2 * gui + 2) / 3;
		while (pixels > least && width * pixels > room * gui) {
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
			case "minecraft:lectern" -> 0xD6B270;
			case "minecraft:shulker_box" -> 0xA878B0;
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
		look.slot(graphics, slot.x(), slot.y(), slot.size(), slot.size());
		int inset = look.inset(slot.size());
		ItemStack stack = open.items().get(slot.index());
		if (kind().equals(PanelLayout.INVENTORY)) {
			if (stack.isEmpty() && slot.index() < WORN.size()) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, game("slot/" + WORN.get(slot.index())), slot.x() + inset, slot.y() + inset, 16, 16, look.hint);
			}
			if (slot.index() == PanelLayout.HOTBAR + number(0)) {
				look.selected(graphics, slot.x(), slot.y(), slot.size());
			}
		}
		item(stack, slot.x() + inset, slot.y() + inset);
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
				var colors = look == PanelLook.INVENTORY ? PanelLook.PARCHMENT : look;
				text(cost(), mark.x(), mark.y(), number(1) == 0 ? colors.good : colors.bad);
			}
			case OFFER -> offer(mark);
			case PAGE -> page(mark, look.ink);
			case PAGE_NUMBER -> {
				if (open.page().isPresent()) {
					text(pageNumber(), mark.x() + (mark.width() - font.width(pageNumber())) / 2, mark.y(), look.ink);
				}
			}
		}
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

	private Component pageNumber() {
		return Component.translatable("book.pageIndicator", number(0) + 1, number(1));
	}

	private void page(Mark mark, int color) {
		open.page().ifPresent(page -> {
			int y = mark.y();
			for (var line : font.split(page, BOOK_PAGE.width())) {
				if (y + LINE > mark.y() + mark.height()) {
					return;
				}
				graphics.text(font, line, mark.x(), y, color, look.shadow);
				y += LINE;
			}
		});
	}

	private void book() {
		graphics.blit(RenderPipelines.GUI_TEXTURED, BOOK, 0, 0, 20, 1, BOOK_WIDTH, BOOK_HEIGHT, 256, 256);
		if (open.page().isPresent()) {
			graphics.text(font, pageNumber(), BOOK_NUMBER_RIGHT - font.width(pageNumber()), BOOK_NUMBER_Y, 0xFF000000, false);
			page(BOOK_PAGE, 0xFF000000);
		}
	}
}
