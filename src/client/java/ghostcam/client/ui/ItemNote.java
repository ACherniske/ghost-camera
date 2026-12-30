package ghostcam.client.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** What is special about one item: enchantments, durability, effects, words, and what is in it. */
final class ItemNote {
	private static final int EDGE = 7;
	private static final int TEXT_X = EDGE + 22;
	private static final int LINE = 10;
	private static final int TEXT_WIDTH = 150;
	/** No lower: the item itself, and the paper needs it. */
	private static final int LOWEST = 32;
	private static final int COLUMNS = 9;
	private static final int PITCH = 18;
	/** Of the durability; below it is told in red. */
	private static final double WORN = 0.15;

	private record Line(FormattedCharSequence text, boolean bad) {
	}

	private final Font font = Minecraft.getInstance().font;
	private final ItemStack stack;
	private final List<Line> lines = new ArrayList<>();
	private final List<ItemStack> contents;

	ItemNote(ItemStack stack) {
		this.stack = stack;
		contents = contents(stack);
		var level = Minecraft.getInstance().level;
		var display = stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT);
		if (stack.isEmpty() || level == null || display.hideTooltip()) {
			return;
		}
		// What a sword does in the main hand is the same for every sword, and the contents are drawn.
		display = display.withHidden(DataComponents.ATTRIBUTE_MODIFIERS, true).withHidden(DataComponents.CONTAINER, true).withHidden(DataComponents.BUNDLE_CONTENTS, true);
		var details = new ArrayList<Component>();
		stack.addDetailsToTooltip(Item.TooltipContext.of(level), display, null, TooltipFlag.NORMAL, details::add);
		for (Component detail : details) {
			String text = detail.getString().strip();
			if (text.isEmpty()) {
				if (stack.has(DataComponents.POTION_CONTENTS)) {
					// Below it the same again in numbers.
					break;
				}
				continue;
			}
			// Minecraft's colours for it are made for a dark tooltip.
			add(text, TextColor.fromLegacyFormat(ChatFormatting.RED).equals(detail.getStyle().getColor()));
		}
		if (stack.isDamageableItem()) {
			int left = stack.getMaxDamage() - stack.getDamageValue();
			add(Component.translatable("item.durability", left, stack.getMaxDamage()).getString(), left < stack.getMaxDamage() * WORN);
		}
	}

	private void add(String text, boolean bad) {
		font.split(Component.literal(text), TEXT_WIDTH).forEach(line -> lines.add(new Line(line, bad)));
	}

	private static List<ItemStack> contents(ItemStack stack) {
		var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
		var box = stack.get(DataComponents.CONTAINER);
		return Stream.concat(bundle == null ? Stream.empty() : bundle.itemCopies(), box == null ? Stream.empty() : box.nonEmptyItemCopyStream()).toList();
	}

	/** Whether there is more than its name. */
	boolean says() {
		return !lines.isEmpty() || !contents.isEmpty();
	}

	int width() {
		int text = Math.max(Math.min(TEXT_WIDTH, font.width(stack.getHoverName())), lines.stream().mapToInt(l -> font.width(l.text)).max().orElse(0));
		return Math.max(TEXT_X + text, EDGE + Math.min(COLUMNS, contents.size()) * PITCH) + EDGE;
	}

	private int linesThatFit(int most) {
		return Math.clamp((most - 2 * EDGE) / LINE - 1, 0, lines.size());
	}

	private int rowsThatFit(int most) {
		int rows = (contents.size() + COLUMNS - 1) / COLUMNS;
		return Math.clamp((most - head(linesThatFit(most)) - EDGE) / PITCH, 0, rows);
	}

	/** Down to where the contents begin. */
	private static int head(int lines) {
		return EDGE + Math.max(18, (1 + lines) * LINE);
	}

	/** {@code most}: what does not fit is left out. */
	int height(int most) {
		return Math.max(LOWEST, head(linesThatFit(most)) + rowsThatFit(most) * PITCH + EDGE);
	}

	/** At its top left corner. */
	void extract(GuiGraphicsExtractor graphics, PanelLook look, int most, int accent) {
		look.panel(graphics, width(), height(most), 0, accent);
		graphics.fakeItem(stack, EDGE, EDGE);
		graphics.itemDecorations(font, stack, EDGE, EDGE);
		graphics.text(font, Component.literal(font.plainSubstrByWidth(stack.getHoverName().getString(), TEXT_WIDTH)), TEXT_X, EDGE, look.ink, look.shadow);
		int shown = linesThatFit(most);
		for (int i = 0; i < shown; i++) {
			graphics.text(font, lines.get(i).text, TEXT_X, EDGE + (i + 1) * LINE, lines.get(i).bad ? look.dark() : look.soft, look.shadow);
		}
		int top = head(shown);
		for (int i = 0; i < Math.min(contents.size(), rowsThatFit(most) * COLUMNS); i++) {
			int x = EDGE + i % COLUMNS * PITCH;
			int y = top + i / COLUMNS * PITCH;
			look.slot(graphics, x, y, PITCH, PITCH);
			graphics.fakeItem(contents.get(i), x + 1, y + 1);
			graphics.itemDecorations(font, contents.get(i), x + 1, y + 1);
		}
	}
}
