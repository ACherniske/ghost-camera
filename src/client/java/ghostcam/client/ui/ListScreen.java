package ghostcam.client.ui;

import ghostcam.client.ui.ActionList.Row;
import java.util.ArrayList;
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

/** A title, perhaps some tabs, a list that is kept up to date, and a button to go back. */
abstract class ListScreen extends Screen {
	private static final int TITLE_Y = 12;
	private static final int LIST_Y = 28;
	private static final int TABS_WIDTH = 300;
	private static final int TAB_HEIGHT = 16;
	private static final int TAB_GAP = 4;
	private static final int BUTTON_WIDTH = 200;
	private static final int BUTTON_HEIGHT = 20;
	private static final int BOTTOM = 28;

	protected final @Nullable Screen parent;
	private ActionList list;
	private @Nullable Object shown;
	private final List<Component> tabs;
	private final List<Button> tabButtons = new ArrayList<>();
	/** The place of the open one in the list of them. */
	private int tab;

	protected ListScreen(Component title, @Nullable Screen parent) {
		this(title, parent, List.of());
	}

	protected ListScreen(Component title, @Nullable Screen parent, List<Component> tabs) {
		super(title);
		this.tabs = tabs;
		this.parent = parent;
	}

	/** What the rows are made from; null closes the screen. */
	protected abstract @Nullable Object source();

	/** Of the open tab, if there are some. */
	protected abstract List<Row> rows();

	protected int tab() {
		return tab;
	}

	private void fill() {
		list.show(rows().stream().map(Row::asButton).toList());
	}

	private void show(int chosen) {
		tab = chosen;
		showOpenTab();
		if (shown != null) {
			fill();
			list.setScrollAmount(0);
		}
	}

	/** The open one cannot be pressed. */
	private void showOpenTab() {
		for (int i = 0; i < tabButtons.size(); i++) {
			tabButtons.get(i).active = i != tab;
		}
	}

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
		int top = tabs.isEmpty() ? LIST_Y : LIST_Y + TAB_HEIGHT + TAB_GAP;
		list = addRenderableWidget(new ActionList(minecraft, width, height - top - BOTTOM, top, TABS_WIDTH));
		tabButtons.clear();
		for (int i = 0; i < tabs.size(); i++) {
			int place = i;
			int wide = (TABS_WIDTH - TAB_GAP * (tabs.size() - 1)) / tabs.size();
			tabButtons.add(addRenderableWidget(Button.builder(tabs.get(i), b -> show(place)).bounds((width - TABS_WIDTH) / 2 + i * (wide + TAB_GAP), LIST_Y - 2, wide, TAB_HEIGHT).build()));
		}
		showOpenTab();
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
				.bounds((width - BUTTON_WIDTH) / 2, height - BOTTOM + 4, BUTTON_WIDTH, BUTTON_HEIGHT).build());
		shown = source();
		if (shown != null) {
			fill();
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
			fill();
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
