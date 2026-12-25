package ghostcam.client.ui;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.target.Targets;
import ghostcam.client.view.GhostView;
import ghostcam.core.zone.ZoneInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/** Whom to follow or where to put the camera: a searchable list. Mobs are as near as they were when it was last filled. */
public class PickerScreen extends Screen {
	private static final Component SEARCH = Component.translatable("ghostcam.picker.search");
	private static final Component NO_ZONES = Component.translatable("ghostcam.picker.no_zones");
	private static final Component NO_MATCH = Component.translatable("ghostcam.picker.no_match");
	private static final int WIDTH = 220;
	private static final int TITLE_Y = 12;
	private static final int SEARCH_Y = 28;
	private static final int SEARCH_HEIGHT = 18;
	private static final int LIST_Y = 54;
	private static final int BOTTOM_MARGIN = 20;
	private static final int ROW_HEIGHT = 18;
	private static final int WHITE = 0xFFFFFFFF;

	/** One line of the list and what choosing it does. */
	private record Row(String label, Runnable choose) {
	}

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

	private void showRows() {
		String wanted = search.getValue().toLowerCase(Locale.ROOT);
		var rows = new ArrayList<Row>();
		Targets.players().forEach(p -> rows.add(follow(p)));
		Targets.mobs(wanted).forEach(m -> rows.add(follow(m)));
		zones.forEach(z -> rows.add(new Row(z.name(), () -> CameraRig.get().enterZone(z))));
		rows.removeIf(r -> !r.label().toLowerCase(Locale.ROOT).contains(wanted));
		list.replaceEntries(rows.stream().map(RowEntry::new).toList());
		list.setScrollAmount(0);

		Component text = wanted.isEmpty() ? NO_ZONES : NO_MATCH;
		message.visible = rows.isEmpty();
		message.setMessage(text);
		message.setWidth(font.width(text));
		message.setPosition((width - font.width(text)) / 2, LIST_Y + ROW_HEIGHT);
	}

	private static Row follow(Entity entity) {
		return new Row(Targets.label(entity), () -> CameraRig.get().follow(entity));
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
			graphics.text(font, row.label(), getContentX() + 2, getContentYMiddle() - font.lineHeight / 2, WHITE);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			choose();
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
