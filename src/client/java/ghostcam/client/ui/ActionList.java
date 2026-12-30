package ghostcam.client.ui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/** A list whose lines do something when chosen, and may have more to do at their right end. */
final class ActionList extends ObjectSelectionList<ActionList.Line> {
	static final int ROW_HEIGHT = 20;
	private static final int BUTTON_HEIGHT = 18;
	private static final Identifier BUTTON = Identifier.withDefaultNamespace("widget/button");
	private static final Identifier BUTTON_HOVERED = Identifier.withDefaultNamespace("widget/button_highlighted");
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFA0A0A0;
	private static final int GAP = 4;
	/** Beside the text on a small button. */
	private static final int PADDING = 5;

	/** Something a line can do besides being chosen. */
	record Action(Component label, Runnable run) {
	}

	/**
	 * @param choose what choosing the line does; null if nothing
	 * @param button whether it looks like a button, and not like one of many things to choose from
	 */
	record Row(String label, @Nullable Runnable choose, boolean button, List<Action> actions) {
		Row {
			actions = List.copyOf(actions);
		}

		Row(String label, @Nullable Runnable choose, Action... actions) {
			this(label, choose, false, List.of(actions));
		}

		Row asButton() {
			return new Row(label, choose, choose != null, actions);
		}
	}

	private final Font font;

	private final int rowWidth;

	ActionList(Minecraft minecraft, int width, int height, int y, int rowWidth) {
		super(minecraft, width, height, y, ROW_HEIGHT);
		this.rowWidth = rowWidth;
		this.font = minecraft.font;
	}

	@Override
	public int getRowWidth() {
		return rowWidth;
	}

	void show(List<Row> rows) {
		replaceEntries(rows.stream().map(Line::new).toList());
	}

	final class Line extends ObjectSelectionList.Entry<Line> {
		private final Row row;

		Line(Row row) {
			this.row = row;
		}

		@Override
		public Component getNarration() {
			return Component.translatable("narrator.select", row.label());
		}

		private int width(int action) {
			return font.width(row.actions().get(action).label()) + 2 * PADDING;
		}

		/** Where an action's button begins; the last one is at the right end. */
		private int left(int action) {
			int x = getContentRight();
			for (int i = row.actions().size() - 1; i >= action; i--) {
				x -= width(i) + (i < row.actions().size() - 1 ? GAP : 0);
			}
			return x;
		}

		/** Where the line itself ends. */
		private int end() {
			return row.actions().isEmpty() ? getContentRight() : left(0) - GAP;
		}

		/** The action at a place, or -1. */
		private int actionAt(double x) {
			for (int i = 0; i < row.actions().size(); i++) {
				if (x >= left(i) && x < left(i) + width(i)) {
					return i;
				}
			}
			return -1;
		}

		private void button(GuiGraphicsExtractor graphics, int x, int width, Component text, boolean hovered) {
			int top = getContentYMiddle() - BUTTON_HEIGHT / 2;
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hovered ? BUTTON_HOVERED : BUTTON, x, top, width, BUTTON_HEIGHT);
			graphics.text(font, text, x + (width - font.width(text)) / 2, getContentYMiddle() - font.lineHeight / 2, WHITE);
		}

		@Override
		//? if >=26.4 {
		/*public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
			int mouseX = graphics.mouseX();
		*///?} else {
		public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
		//?}
			int x = getContentX();
			String label = font.plainSubstrByWidth(row.label(), end() - x - 4);
			if (row.button()) {
				button(graphics, x, end() - x, Component.literal(label), hovered && mouseX < end());
			} else {
				graphics.text(font, label, x + 2, getContentYMiddle() - font.lineHeight / 2, row.choose() == null ? GRAY : WHITE);
			}
			for (int i = 0; i < row.actions().size(); i++) {
				button(graphics, left(i), width(i), row.actions().get(i).label(), hovered && actionAt(mouseX) == i);
			}
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			int action = actionAt(event.x());
			if (action >= 0) {
				row.actions().get(action).run().run();
			} else if (row.choose() != null && event.x() < end()) {
				row.choose().run();
			}
			return true;
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (event.isSelection() && row.choose() != null) {
				row.choose().run();
				return true;
			}
			return super.keyPressed(event);
		}
	}
}
