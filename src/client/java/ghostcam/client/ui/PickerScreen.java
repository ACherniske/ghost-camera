package ghostcam.client.ui;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.target.Targets;
import ghostcam.client.ui.ActionList.Action;
import ghostcam.client.ui.ActionList.Row;
import ghostcam.client.view.GhostView;
import ghostcam.client.zone.ZoneEditor;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.SavedCameras.Saved;
import ghostcam.core.geom.Box3i;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.net.StayingMobsPayload;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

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
	/** Only over the mobs, whose list begins that much lower. */
	private static final int FILTERS_HEIGHT = TAB_HEIGHT + TAB_GAP;
	private static final int FILTER_GAP = 8;
	private static final int BOTTOM_MARGIN = 20;
	private static final Component EDIT = Component.translatable("ghostcam.picker.edit");
	private static final Component REMOVE = Component.translatable("ghostcam.picker.remove");
	private static final Component SETTINGS = Component.translatable("ghostcam.picker.settings");
	private static final int SETTINGS_WIDTH = 60;
	private static final int SHOWN_WIDTH = 82;
	private static final int SETTINGS_HEIGHT = 16;
	private static final int SETTINGS_Y = 8;

	private enum Tab {
		PLAYERS, CAMERAS, ZONES, MOBS;

		private final Component title = Component.translatable("ghostcam.picker.tab." + name().toLowerCase(Locale.ROOT));
		/** Shown when there is nothing in it. */
		private final Component none = Component.translatable("ghostcam.picker.no_" + name().toLowerCase(Locale.ROOT));
	}

	/** Which mobs are listed: without the first two of both kinds, and those that the others let through. */
	private enum Filter {
		HOSTILE, PASSIVE, NAMED, STAYS;

		private final Component title = Component.translatable("ghostcam.picker.filter." + name().toLowerCase(Locale.ROOT));
		private final Component tip = Component.translatable("ghostcam.picker.filter." + name().toLowerCase(Locale.ROOT) + ".tip");
	}

	/** The one used last, until the game ends. */
	private static Tab tab = Tab.PLAYERS;
	/** The same. */
	private static final Set<Filter> chosen = EnumSet.noneOf(Filter.class);

	private final Map<Tab, Button> tabs = new EnumMap<>(Tab.class);
	private final Map<Filter, Checkbox> filters = new EnumMap<>(Filter.class);
	/** Mobs that never despawn, as the server says. */
	private Set<Integer> staying = Set.of();
	private List<ZoneInfo> zones = List.of();
	private Optional<Box3i> box = Optional.empty();
	private EditBox search;
	private ActionList list;
	private StringWidget message;
	/** Whether zones or cameras are to be seen in the world. */
	private Button shown;

	public PickerScreen() {
		super(Component.translatable("ghostcam.picker.title"));
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(StayingMobsPayload.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof PickerScreen screen) {
				screen.staying = Set.copyOf(payload.mobs());
				if (tab == Tab.MOBS && wants(Filter.STAYS)) {
					screen.showRows();
				}
			}
		});
	}

	/** Without the mod on the server nobody knows which mobs stay. */
	private static boolean knowsStaying() {
		return ClientPlayNetworking.canSend(StayingMobsPayload.TYPE);
	}

	private static boolean wants(Filter filter) {
		return chosen.contains(filter) && (filter != Filter.STAYS || knowsStaying());
	}

	private static void askWhichStay() {
		if (tab == Tab.MOBS && knowsStaying()) {
			ClientPlayNetworking.send(new StayingMobsPayload(Targets.mobs("").stream().limit(StayingMobsPayload.MOST).map(Entity::getId).toList()));
		}
	}

	private void choose(Filter filter, boolean on) {
		if (on) {
			chosen.add(filter);
		} else {
			chosen.remove(filter);
		}
		askWhichStay();
		showRows();
		setFocused(search);
	}

	private boolean passes(Entity mob) {
		return (wants(Filter.HOSTILE) == wants(Filter.PASSIVE) || wants(Filter.HOSTILE) == Targets.hostile(mob))
				&& (!wants(Filter.NAMED) || mob.hasCustomName()) && (!wants(Filter.STAYS) || staying.contains(mob.getId()));
	}

	@Override
	protected void init() {
		int left = (width - WIDTH) / 2;
		addRenderableWidget(new StringWidget((width - font.width(title)) / 2, TITLE_Y, font.width(title), font.lineHeight, title, font));
		// The old box keeps its text when the window changes size.
		search = addRenderableWidget(new EditBox(font, left, SEARCH_Y, WIDTH, SEARCH_HEIGHT, search, SEARCH));
		search.setHint(SEARCH.copy().withStyle(EditBox.SEARCH_HINT_STYLE));
		search.setResponder(text -> showRows());
		list = addRenderableWidget(new ActionList(minecraft, width, height - LIST_Y - BOTTOM_MARGIN, LIST_Y, WIDTH));
		message = addRenderableWidget(new StringWidget(Component.empty(), font));
		int tabWidth = (WIDTH - TAB_GAP * (Tab.values().length - 1)) / Tab.values().length;
		for (Tab t : Tab.values()) {
			tabs.put(t, addRenderableWidget(Button.builder(t.title, b -> show(t))
					.bounds(left + t.ordinal() * (tabWidth + TAB_GAP), TABS_Y, tabWidth, TAB_HEIGHT).build()));
		}
		for (Filter f : Filter.values()) {
			filters.put(f, addRenderableWidget(Checkbox.builder(f.title, font).selected(chosen.contains(f)).onValueChange((b, on) -> choose(f, on)).tooltip(Tooltip.create(f.tip)).build()));
		}
		int x = (width - filters.values().stream().mapToInt(b -> b.getWidth() + FILTER_GAP).sum() + FILTER_GAP) / 2;
		for (Checkbox filter : filters.values()) {
			filter.setPosition(x, TABS_Y + FILTERS_HEIGHT);
			x += filter.getWidth() + FILTER_GAP;
		}
		addRenderableWidget(Button.builder(SETTINGS, b -> minecraft.gui.setScreen(new SettingsScreen(this)))
				.bounds(left + WIDTH - SETTINGS_WIDTH, SETTINGS_Y, SETTINGS_WIDTH, SETTINGS_HEIGHT).build());
		shown = addRenderableWidget(Button.builder(Component.empty(), b -> showOthers()).bounds(left, SETTINGS_Y, SHOWN_WIDTH, SETTINGS_HEIGHT).build());
		zones = zonesHere();
		box = ZoneEditor.get().box();
		askWhichStay();
		showRows();
	}

	private static ClientSettings settings() {
		return SettingsFile.get().settings();
	}

	/** The next of what can be seen in the world of this tab. */
	private void showOthers() {
		var now = settings();
		var zonesShown = ClientSettings.ZonesShown.values();
		SettingsFile.get().set(tab == Tab.ZONES ? now.withMarkers(now.markers().withZones(zonesShown[(now.markers().zones().ordinal() + 1) % zonesShown.length]))
				: now.with(Toggle.SHOW_CAMERAS, !now.on(Toggle.SHOW_CAMERAS)));
		SettingsFile.get().save();
		nameShown();
	}

	private void nameShown() {
		Shown.set(shown, tab == Tab.ZONES || tab == Tab.CAMERAS);
		String now = tab == Tab.ZONES ? settings().markers().zones().name().toLowerCase(Locale.ROOT) : settings().on(Toggle.SHOW_CAMERAS) ? "on" : "off";
		String key = "ghostcam.picker.shown." + tab.name().toLowerCase(Locale.ROOT);
		shown.setMessage(Component.translatable(key + "." + now));
		shown.setTooltip(Tooltip.create(Component.translatable(key + ".tip")));
	}

	@Override
	protected void setInitialFocus() {
		setInitialFocus(search);
	}

	@Override
	public void tick() {
		var now = zonesHere();
		var marked = ZoneEditor.get().box();
		if (!now.equals(zones) || !marked.equals(box)) {
			zones = now;
			box = marked;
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
		if (tabs.containsValue(getFocused()) || filters.containsValue(getFocused())) {
			setFocused(search);
		}
		return handled;
	}

	private void show(Tab opened) {
		tab = opened;
		askWhichStay();
		showRows();
		setFocused(search);
	}

	private void showRows() {
		// The open one cannot be pressed.
		tabs.forEach((t, button) -> button.active = t != tab);
		nameShown();
		int listY = tab == Tab.MOBS ? LIST_Y + FILTERS_HEIGHT : LIST_Y;
		list.updateSizeAndPosition(width, height - listY - BOTTOM_MARGIN, listY);
		filters.forEach((f, button) -> {
			Shown.set(button, tab == Tab.MOBS);
			button.active = f != Filter.STAYS || knowsStaying();
		});
		String wanted = search.getValue().toLowerCase(Locale.ROOT);
		var rows = new ArrayList<Row>();
		switch (tab) {
			case PLAYERS -> Targets.players().forEach(p -> rows.add(follow(p)));
			case CAMERAS -> {
				CameraFile.get().cameras().all().forEach(c -> rows.add(own(c)));
				zones.forEach(z -> z.cameras().forEach(c -> rows.add(shared(z, c))));
			}
			case ZONES -> {
				ZoneEditor.get().box().ifPresent(box -> rows.add(new Row(Component.translatable("ghostcam.picker.new_zone").getString(), () -> newZone(box)).asButton()));
				zones.forEach(z -> rows.add(zone(z)));
			}
			case MOBS -> Targets.mobs(wanted).stream().filter(this::passes).forEach(m -> rows.add(follow(m)));
		}
		rows.removeIf(r -> !r.label().toLowerCase(Locale.ROOT).contains(wanted));
		list.show(rows);
		list.setScrollAmount(0);

		Component text = wanted.isEmpty() && (tab != Tab.MOBS || Arrays.stream(Filter.values()).noneMatch(PickerScreen::wants)) ? tab.none : NO_MATCH;
		Shown.set(message, rows.isEmpty());
		message.setMessage(text);
		message.setWidth(font.width(text));
		message.setPosition((width - font.width(text)) / 2, listY + ActionList.ROW_HEIGHT);
	}

	/** Closes the list first. */
	private Runnable then(Runnable action) {
		return () -> {
			onClose();
			action.run();
		};
	}

	private Row follow(Entity entity) {
		return new Row(Targets.label(entity), then(() -> CameraRig.get().follow(entity)));
	}

	private Row own(Saved camera) {
		return new Row(camera.number() + ": " + camera.camera().name(), then(() -> CameraRig.get().goTo(camera)),
				new Action(EDIT, () -> minecraft.gui.setScreen(CameraScreen.own(camera.number(), camera.camera().name(), this))), new Action(REMOVE, () -> remove(camera)));
	}

	private Row shared(ZoneInfo zone, Camera camera) {
		String label = zone.name() + ": " + camera.name();
		Runnable show = then(() -> CameraRig.get().goTo(new Saved(0, zone.dimension(), camera)));
		return zone.rights().isEmpty() ? new Row(label, show) : new Row(label, show, new Action(EDIT, () -> minecraft.gui.setScreen(CameraScreen.shared(zone, camera, this))));
	}

	private Row zone(ZoneInfo zone) {
		Runnable enter = then(() -> CameraRig.get().enterZone(zone));
		return zone.rights().isEmpty() ? new Row(zone.name(), enter)
				: new Row(zone.name(), enter, new Action(EDIT, () -> minecraft.gui.setScreen(new ZoneScreen(zone, this))));
	}

	private void newZone(Box3i box) {
		String dimension = minecraft.player.level().dimension().identifier().toString();
		minecraft.gui.setScreen(new NameScreen(Component.translatable("ghostcam.picker.new_zone_name"),
				Component.translatable("ghostcam.picker.new_zone_default").getString(), this, name -> ZoneEditor.get().ask(new ZoneEdit.Create(name, dimension, box))));
	}

	/** Asks first, as a shot cannot be brought back. */
	private void remove(Saved camera) {
		ListScreen.confirm(minecraft, this, Component.translatable("ghostcam.picker.remove_title", camera.number()), Component.literal(camera.camera().name()),
				() -> {
					CameraFile.get().remove(camera.number());
					showRows();
				});
	}
}
