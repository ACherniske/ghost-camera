package ghostcam.client.ui;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.target.Targets;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.SavedCameras.Saved;
import ghostcam.core.zone.ZoneInfo;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/** Whom to follow, which saved camera to show or where to put the camera: a searchable list for each. Mobs are as near as they were when it was last filled. */
public class PickerScreen extends Screen {
	private static final Component SEARCH = Component.translatable("ghostcam.picker.search");
	private static final Component NO_MATCH = Component.translatable("ghostcam.picker.no_match");
	private static final int WIDTH = 220;
	private static final int TITLE_Y = 12;
	private static final int SEARCH_Y = 28;
	private static final int SEARCH_HEIGHT = 18;
	private static final int TABS_Y = 50;
	private static final int TAB_HEIGHT = 16;
	private static final int TAB_GAP = 4;
	private static final int LIST_Y = 72;
	private static final int BOTTOM_MARGIN = 20;
	private static final int ROW_HEIGHT = 18;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFA0A0A0;
	private static final Component RENAME = Component.translatable("ghostcam.picker.rename");
	private static final Component REMOVE = Component.translatable("ghostcam.picker.remove");
	private static final int GAP = 8;
	private static final Component SETTINGS = Component.translatable("ghostcam.picker.settings");
	private static final int SETTINGS_WIDTH = 60;
	private static final int SETTINGS_HEIGHT = 16;
	private static final int SETTINGS_Y = 8;

	private enum Tab {
		PLAYERS, CAMERAS, ZONES, MOBS;

		private final Component title = Component.translatable("ghostcam.picker.tab." + name().toLowerCase(Locale.ROOT));
		/** Shown when there is nothing in it. */
		private final Component none = Component.translatable("ghostcam.picker.no_" + name().toLowerCase(Locale.ROOT));
	}

	/** The one used last, until the game ends. */
	private static Tab tab = Tab.PLAYERS;

	/** One line of the list and what choosing it does. A saved camera can also be renamed and removed. */
	private record Row(String label, Runnable choose, @Nullable Saved camera) {
		Row(String label, Runnable choose) {
			this(label, choose, null);
		}
	}

	private final Map<Tab, Button> tabs = new EnumMap<>(Tab.class);
	private List<ZoneInfo> zones = List.of();
	private EditBox search;
	private RowList list;
	private StringWidget message;

	public PickerScreen() {
		super(Component.translatable("ghostcam.picker.title"));
	}

	@Override
	protected void init() {
		int left = (width - WIDTH) / 2;
		addRenderableWidget(new StringWidget((width - font.width(title)) / 2, TITLE_Y, font.width(title), font.lineHeight, title, font));
		// The old box keeps its text when the window changes size.
		search = addRenderableWidget(new EditBox(font, left, SEARCH_Y, WIDTH, SEARCH_HEIGHT, search, SEARCH));
		search.setHint(SEARCH.copy().withStyle(EditBox.SEARCH_HINT_STYLE));
		search.setResponder(text -> showRows());
		list = addRenderableWidget(new RowList(minecraft, width, height - LIST_Y - BOTTOM_MARGIN));
		message = addRenderableWidget(new StringWidget(Component.empty(), font));
		int tabWidth = (WIDTH - TAB_GAP * (Tab.values().length - 1)) / Tab.values().length;
		for (Tab t : Tab.values()) {
			tabs.put(t, addRenderableWidget(Button.builder(t.title, b -> show(t))
					.bounds(left + t.ordinal() * (tabWidth + TAB_GAP), TABS_Y, tabWidth, TAB_HEIGHT).build()));
		}
		addRenderableWidget(Button.builder(SETTINGS, b -> minecraft.gui.setScreen(new SettingsScreen(this)))
				.bounds(left + WIDTH - SETTINGS_WIDTH, SETTINGS_Y, SETTINGS_WIDTH, SETTINGS_HEIGHT).build());
		zones = zonesHere();
		showRows();
	}

	@Override
	protected void setInitialFocus() {
		setInitialFocus(search);
	}

	@Override
	public void tick() {
		var now = zonesHere();
		if (!now.equals(zones)) {
			zones = now;
			showRows();
		}
	}

	/** The world goes on, so that the view can arrive. */
	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private List<ZoneInfo> zonesHere() {
		String dimension = minecraft.player.level().dimension().identifier().toString();
		return GhostView.get().state().zones().stream().filter(z -> z.dimension().equals(dimension)).toList();
	}

	/** Minecraft gives a clicked button the focus, but one goes on typing after changing the tab. */
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean handled = super.mouseClicked(event, doubleClick);
		if (tabs.containsValue(getFocused())) {
			setFocused(search);
		}
		return handled;
	}

	private void show(Tab chosen) {
		tab = chosen;
		showRows();
		setFocused(search);
	}

	private void showRows() {
		// The open one cannot be pressed.
		tabs.forEach((t, button) -> button.active = t != tab);
		String wanted = search.getValue().toLowerCase(Locale.ROOT);
		var rows = new ArrayList<Row>();
		switch (tab) {
			case PLAYERS -> Targets.players().forEach(p -> rows.add(follow(p)));
			case CAMERAS -> CameraFile.get().cameras().all().forEach(c -> rows.add(new Row(c.number() + ": " + c.camera().name(), () -> CameraRig.get().goTo(c), c)));
			case ZONES -> zones.forEach(z -> rows.add(new Row(z.name(), () -> CameraRig.get().enterZone(z))));
			case MOBS -> Targets.mobs(wanted).forEach(m -> rows.add(follow(m)));
		}
		rows.removeIf(r -> !r.label().toLowerCase(Locale.ROOT).contains(wanted));
		list.replaceEntries(rows.stream().map(RowEntry::new).toList());
		list.setScrollAmount(0);

		Component text = wanted.isEmpty() ? tab.none : NO_MATCH;
		message.visible = rows.isEmpty();
		message.setMessage(text);
		message.setWidth(font.width(text));
		message.setPosition((width - font.width(text)) / 2, LIST_Y + ROW_HEIGHT);
	}

	private static Row follow(Entity entity) {
		return new Row(Targets.label(entity), () -> CameraRig.get().follow(entity));
	}

	private void rename(Saved camera) {
		minecraft.gui.setScreen(new NameScreen(Component.translatable("ghostcam.name.rename", camera.number()), camera.camera().name(), this,
				name -> CameraFile.get().rename(camera.number(), name)));
	}

	/** Asks first, as a shot cannot be brought back. */
	private void remove(Saved camera) {
		minecraft.gui.setScreen(new ConfirmScreen(yes -> {
			if (yes) {
				CameraFile.get().remove(camera.number());
			}
			minecraft.gui.setScreen(this);
		}, Component.translatable("ghostcam.picker.remove_title", camera.number()), Component.literal(camera.camera().name())) {
			@Override
			public boolean isPauseScreen() {
				return false;
			}
		});
	}

	private static final class RowList extends ObjectSelectionList<RowEntry> {
		RowList(Minecraft minecraft, int width, int height) {
			super(minecraft, width, height, LIST_Y, ROW_HEIGHT);
		}
	}

	private final class RowEntry extends ObjectSelectionList.Entry<RowEntry> {
		private final Row row;

		RowEntry(Row row) {
			this.row = row;
		}

		@Override
		public Component getNarration() {
			return Component.translatable("narrator.select", row.label());
		}

		@Override
		public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
			int y = getContentYMiddle() - font.lineHeight / 2;
			if (row.camera() == null) {
				graphics.text(font, row.label(), getContentX() + 2, y, WHITE);
				return;
			}
			graphics.text(font, font.plainSubstrByWidth(row.label(), renameX() - GAP - getContentX()), getContentX() + 2, y, WHITE);
			graphics.text(font, RENAME, renameX(), y, hovered && mouseX >= renameX() && mouseX < removeX() ? WHITE : GRAY);
			graphics.text(font, REMOVE, removeX(), y, hovered && mouseX >= removeX() ? WHITE : GRAY);
		}

		private int removeX() {
			return getContentRight() - font.width(REMOVE) - 2;
		}

		private int renameX() {
			return removeX() - GAP - font.width(RENAME);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			if (row.camera() == null || event.x() < renameX()) {
				choose();
			} else if (event.x() < removeX()) {
				rename(row.camera());
			} else {
				remove(row.camera());
			}
			return true;
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (event.isSelection()) {
				choose();
				return true;
			}
			return super.keyPressed(event);
		}

		private void choose() {
			onClose();
			row.choose().run();
		}
	}
}
