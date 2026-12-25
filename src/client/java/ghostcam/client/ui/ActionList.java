package ghostcam.client.ui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** A list whose lines do something when chosen, and may have more to do at their right end. */
final class ActionList extends ObjectSelectionList<ActionList.Line> {
	static final int ROW_HEIGHT = 18;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFA0A0A0;
	private static final int GAP = 8;

	/** Something a line can do besides being chosen. */
	record Action(Component label, Runnable run) {
	}

	/** @param choose what choosing the line does; null if nothing */
	record Row(String label, @Nullable Runnable choose, List<Action> actions) {
		Row {
			actions = List.copyOf(actions);
		}

		Row(String label, @Nullable Runnable choose, Action... actions) {
			this(label, choose, List.of(actions));
		}
	}

	private final Font font;

	ActionList(Minecraft minecraft, int width, int height, int y) {
		super(minecraft, width, height, y, ROW_HEIGHT);
		this.font = minecraft.font;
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

		/** Where an action's text begins; the last one is at the right end. */
		private int left(int action) {
			int x = getContentRight() - 2;
			for (int i = row.actions().size() - 1; i >= action; i--) {
				x -= font.width(row.actions().get(i).label()) + (i < row.actions().size() - 1 ? GAP : 0);
			}
			return x;
		}

		/** The action at a place, or -1. */
		private int actionAt(double x) {
			for (int i = row.actions().size() - 1; i >= 0; i--) {
				if (x >= left(i)) {
					return i;
				}
			}
			return -1;
		}

		@Override
		public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
			int y = getContentYMiddle() - font.lineHeight / 2;
			int end = row.actions().isEmpty() ? getContentRight() : left(0) - GAP;
			graphics.text(font, font.plainSubstrByWidth(row.label(), end - getContentX()), getContentX() + 2, y, row.choose() == null ? GRAY : WHITE);
			for (int i = 0; i < row.actions().size(); i++) {
				graphics.text(font, row.actions().get(i).label(), left(i), y, hovered && actionAt(mouseX) == i ? WHITE : GRAY);
			}
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			int action = actionAt(event.x());
			if (action >= 0) {
				row.actions().get(action).run().run();
			} else if (row.choose() != null) {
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
