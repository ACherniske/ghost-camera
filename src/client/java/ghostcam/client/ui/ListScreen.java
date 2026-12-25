package ghostcam.client.ui;

import ghostcam.client.ui.ActionList.Row;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** A title, a list that is kept up to date, and a button to go back. */
abstract class ListScreen extends Screen {
	private static final int TITLE_Y = 12;
	private static final int LIST_Y = 28;
	private static final int BUTTON_WIDTH = 200;
	private static final int BUTTON_HEIGHT = 20;
	private static final int BOTTOM = 28;

	protected final @Nullable Screen parent;
	private ActionList list;
	private @Nullable Object shown;

	protected ListScreen(Component title, @Nullable Screen parent) {
		super(title);
		this.parent = parent;
	}

	/** What the rows are made from; null closes the screen. */
	protected abstract @Nullable Object source();

	protected abstract List<Row> rows();

	/** Asks first. */
	static void confirm(Minecraft minecraft, Screen back, Component title, Component text, Runnable yes) {
		minecraft.gui.setScreen(new ConfirmScreen(sure -> {
			minecraft.gui.setScreen(back);
			if (sure) {
				yes.run();
			}
		}, title, text) {
			@Override
			public boolean isPauseScreen() {
				return false;
			}
		});
	}

	@Override
	protected void init() {
		addRenderableWidget(new StringWidget((width - font.width(title)) / 2, TITLE_Y, font.width(title), font.lineHeight, title, font));
		double scrolled = list == null ? 0 : list.scrollAmount();
		list = addRenderableWidget(new ActionList(minecraft, width, height - LIST_Y - BOTTOM, LIST_Y));
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
				.bounds((width - BUTTON_WIDTH) / 2, height - BOTTOM + 4, BUTTON_WIDTH, BUTTON_HEIGHT).build());
		shown = source();
		if (shown != null) {
			list.show(rows());
			list.setScrollAmount(scrolled);
		}
	}

	@Override
	public void tick() {
		Object now = source();
		if (now == null) {
			onClose();
		} else if (!Objects.equals(now, shown)) {
			shown = now;
			double scrolled = list.scrollAmount();
			list.show(rows());
			list.setScrollAmount(scrolled);
		}
	}

	/** The world goes on, so that the answers can arrive. */
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}
}
