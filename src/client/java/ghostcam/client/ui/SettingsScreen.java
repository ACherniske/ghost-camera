package ghostcam.client.ui;

import ghostcam.GhostCam;
import ghostcam.client.camera.SettingsFile;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Effects;
import ghostcam.core.camera.ClientSettings.HeldMap;
import ghostcam.core.camera.ClientSettings.Look;
import ghostcam.core.camera.ClientSettings.Pace;
import ghostcam.core.camera.ClientSettings.Panel;
import ghostcam.core.camera.ClientSettings.Part;
import ghostcam.core.camera.ClientSettings.SignWood;
import ghostcam.core.camera.ClientSettings.TimerLook;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.ClientSettings.ZonesShown;
import ghostcam.core.camera.Flight;
import ghostcam.core.camera.Follow;
import ghostcam.core.director.Shot;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.function.UnaryOperator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The settings, in tabs and to be searched. Changes count at once and are saved when the screen goes. */
public class SettingsScreen extends Screen {
	private static final String KEY = "ghostcam.settings.";
	private static final Component SEARCH = Component.translatable(KEY + "search");
	private static final int WIDTH = 308;
	private static final int GAP = 8;
	/** Two beside each other. */
	private static final int HALF = (WIDTH - GAP) / 2;
	private static final int HEIGHT = 20;
	private static final int ROW = 24;
	private static final int TITLE_Y = 11;
	private static final int SEARCH_WIDTH = 130;
	private static final int SEARCH_Y = 6;
	private static final int SEARCH_HEIGHT = 16;
	private static final int TABS_Y = 26;
	private static final int TAB_HEIGHT = 16;
	private static final int TAB_GAP = 2;
	private static final int BUTTON_GAP = 4;
	private static final int TOP = 52;
	/** The switch for all of a tab is above the others and bigger. */
	private static final int BIG_Y = 47;
	private static final int BIG_HEIGHT = 24;
	private static final int BELOW_BIG = 76;
	private static final int SHOT_ROW = 19;
	private static final int SHOT_ROWS = 8;
	private static final int BOTTOM_Y = 212;
	/** As many as there is room for. */
	private static final int MOST_FOUND = 12;
	private static final int MORE_Y = 199;
	private static final int NEWS_TICKS = 40;

	private enum Tab {
		CAMERA, DIRECTOR, SHOTS, PLAYER, POPUPS, STYLE, WORLD;

		private final Component title = Component.translatable(KEY + "tab." + name().toLowerCase(Locale.ROOT));
	}

	private interface Maker {
		AbstractWidget make(int x, int y, int width, int height);
	}

	/** @param key of the name of what must not be off */
	private record Need(String key, Predicate<ClientSettings> met) {
	}

	/**
	 * One setting.
	 *
	 * @param key of its name and, with ".tip", of what it does
	 * @param needs what must be on, or it does nothing
	 */
	private record Entry(Tab tab, String key, boolean big, List<Need> needs, Maker maker, UnaryOperator<ClientSettings> reset) {
		private Entry asBig() {
			return new Entry(tab, key, true, needs, maker, reset);
		}
	}

	/** The one used last, until the game ends. */
	private static Tab tab = Tab.CAMERA;

	private final @Nullable Screen parent;
	private final Map<Tab, Button> tabs = new EnumMap<>(Tab.class);
	private final Map<Entry, AbstractWidget> shown = new LinkedHashMap<>();
	private final Map<Part, CycleButton<Panel>> styles = new EnumMap<>(Part.class);
	private @Nullable CycleButton<Optional<Panel>> style;
	/** Whose example is there: the one the mouse was on last. Null is the timer. */
	private @Nullable Part example = Part.CHESTS;
	private @Nullable AbstractWidget timerLook;
	private @Nullable AbstractWidget timerWood;
	private EditBox search;
	private StringWidget message;
	private Button reset;
	private Button exports;
	private Button imports;
	private int newsTicks;
	/** What is in the file. */
	private ClientSettings saved = SettingsFile.get().settings();

	/** {@code parent} is shown afterwards; null for the game. */
	public SettingsScreen(@Nullable Screen parent) {
		super(Component.translatable(KEY + "title"));
		this.parent = parent;
	}

	private static ClientSettings now() {
		return SettingsFile.get().settings();
	}

	private static void change(ClientSettings settings) {
		SettingsFile.get().set(settings);
	}

	private int left() {
		return (width - WIDTH) / 2;
	}

	@Override
	protected void init() {
		int left = left();
		addRenderableWidget(new StringWidget(left, TITLE_Y, font.width(title), font.lineHeight, title, font));
		// The old box keeps its text when the window changes size.
		search = addRenderableWidget(new EditBox(font, left + WIDTH - SEARCH_WIDTH, SEARCH_Y, SEARCH_WIDTH, SEARCH_HEIGHT, search, SEARCH));
		search.setHint(SEARCH.copy().withStyle(EditBox.SEARCH_HINT_STYLE));
		search.setResponder(text -> showEntries());
		// Each as wide as its name needs, and a like part of what is left.
		int room = WIDTH - TAB_GAP * (Tab.values().length - 1) - Arrays.stream(Tab.values()).mapToInt(t -> font.width(t.title)).sum();
		int names = 0;
		for (Tab t : Tab.values()) {
			int before = room * t.ordinal() / Tab.values().length;
			int wide = font.width(t.title) + room * (t.ordinal() + 1) / Tab.values().length - before;
			tabs.put(t, addRenderableWidget(Button.builder(t.title, b -> show(t)).bounds(left + t.ordinal() * TAB_GAP + before + names, TABS_Y, wide, TAB_HEIGHT).build()));
			names += font.width(t.title);
		}
		message = addRenderableWidget(new StringWidget(Component.empty(), font));
		reset = bottom(0, "reset", this::resetTab);
		exports = bottom(1, "export", this::exportAll);
		imports = bottom(2, "import", this::importAll);
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(bottomX(3), BOTTOM_Y, bottomWidth(), HEIGHT).build()).setTabOrderGroup(1);
		oldNews();
		showEntries();
	}

	private static int bottomWidth() {
		return (WIDTH - 3 * BUTTON_GAP) / 4;
	}

	private int bottomX(int place) {
		return left() + place * (bottomWidth() + BUTTON_GAP);
	}

	private Button bottom(int place, String name, Runnable press) {
		var button = addRenderableWidget(Button.builder(Component.translatable(KEY + name), b -> press.run()).tooltip(Tooltip.create(Component.translatable(KEY + name + ".tip")))
				.bounds(bottomX(place), BOTTOM_Y, bottomWidth(), HEIGHT).build());
		// After the settings, although these come and go.
		button.setTabOrderGroup(1);
		return button;
	}

	/** Nothing is chosen, so that the box can say what it is for. */
	@Override
	protected void setInitialFocus() {
	}

	/** One can type at once. */
	@Override
	public boolean charTyped(CharacterEvent event) {
		if (getFocused() != search) {
			setFocused(search);
		}
		return super.charTyped(event);
	}

	private void show(Tab chosen) {
		tab = chosen;
		if (search.getValue().isEmpty()) {
			showEntries();
		} else {
			search.setValue("");
		}
	}

	private boolean searches() {
		return !search.getValue().isBlank();
	}

	private void showEntries() {
		shown.values().forEach(this::removeWidget);
		shown.clear();
		styles.clear();
		style = null;
		timerLook = null;
		timerWood = null;
		message.setMessage(Component.empty());
		if (searches()) {
			showFound(search.getValue().strip().toLowerCase(Locale.ROOT));
		} else {
			showTab();
		}
		// The open one cannot be pressed.
		tabs.forEach((t, button) -> button.active = searches() || t != tab);
		reset.active = !searches();
		refresh();
	}

	private void showTab() {
		int left = left();
		var entries = entries().stream().filter(e -> e.tab == tab).toList();
		int top = entries.getFirst().big ? BELOW_BIG : TOP;
		int place = 0;
		for (Entry entry : entries) {
			if (entry.big) {
				add(entry, left, BIG_Y, WIDTH, BIG_HEIGHT);
			} else if (tab == Tab.SHOTS) {
				add(entry, left + place / SHOT_ROWS * ((WIDTH + GAP) / 3), TOP + place % SHOT_ROWS * SHOT_ROW, (WIDTH + GAP) / 3 - 2, HEIGHT);
				place++;
			} else if (tab == Tab.STYLE) {
				// The example is beside them, and the last one is below it.
				boolean last = entry == entries.getLast();
				add(entry, last ? left + HALF + GAP : left, top + (last ? place - 1 : place++) * ROW, HALF, HEIGHT);
			} else {
				add(entry, left + place % 2 * (HALF + GAP), top + place / 2 * ROW, HALF, HEIGHT);
				place++;
			}
		}
	}

	/** Those with the text in their name first, then those with it in what they do. */
	private void showFound(String text) {
		var names = new ArrayList<Entry>();
		var others = new ArrayList<Entry>();
		var keys = new HashSet<String>();
		for (Entry entry : entries()) {
			if (!keys.add(entry.key)) {
				continue;
			}
			if (entry.maker.make(0, 0, HALF, HEIGHT).getMessage().getString().toLowerCase(Locale.ROOT).contains(text)) {
				names.add(entry);
			} else if ((tip(entry).getString() + " " + entry.tab.title.getString()).toLowerCase(Locale.ROOT).contains(text)) {
				others.add(entry);
			}
		}
		names.addAll(others);
		for (int i = 0; i < Math.min(MOST_FOUND, names.size()); i++) {
			add(names.get(i), left() + i % 2 * (HALF + GAP), TOP + i / 2 * ROW, HALF, HEIGHT);
		}
		if (names.isEmpty()) {
			say(Component.translatable(KEY + "no_match"), TOP + ROW);
		} else if (names.size() > MOST_FOUND) {
			say(Component.translatable("ghostcam.info.more", names.size() - MOST_FOUND), MORE_Y);
		}
	}

	private void say(Component text, int y) {
		message.setMessage(text);
		message.setRectangle(font.width(text), font.lineHeight, (width - font.width(text)) / 2, y);
	}

	private void add(Entry entry, int x, int y, int width, int height) {
		shown.put(entry, addRenderableWidget(entry.maker.make(x, y, width, height)));
	}

	private static Component tip(Entry entry) {
		return Component.translatable(entry.key + ".tip");
	}

	/** After every change: one setting may decide whether others do anything. */
	private void refresh() {
		shown.forEach((entry, widget) -> {
			var missing = entry.needs.stream().filter(n -> !n.met.test(now())).findFirst();
			boolean locked = entry.key.equals(shotKey(Shot.Kind.CHASE));
			widget.active = missing.isEmpty() && !locked;
			widget.setTooltip(Tooltip.create(missing.<Component>map(n -> Component.translatable(KEY + "needs", Component.translatable(n.key))).orElseGet(() -> tip(entry))));
		});
		styles.forEach((part, button) -> button.setValue(now().style(part)));
		if (style != null) {
			style.setValue(now().style());
		}
		// These have told what they do anew.
		shown.forEach((entry, widget) -> {
			if (entry.tab == Tab.STYLE && !searches()) {
				// A tip would lie over the example.
				widget.setTooltip(entry.big ? Tooltip.create(tip(entry)) : null);
			}
		});
		if (timerWood != null) {
			// Whoever searches for it is told instead what it needs.
			Shown.set(timerWood, timerWood.active || searches());
		}
	}

	private static String key(Toggle toggle) {
		return KEY + toggle.name().toLowerCase(Locale.ROOT);
	}

	private static String shotKey(Shot.Kind kind) {
		return "ghostcam.shot." + kind.name().toLowerCase(Locale.ROOT);
	}

	/** All there are, in the order they are shown. */
	private List<Entry> entries() {
		var info = Toggle.PLAYER_INFO;
		var all = new ArrayList<Entry>();
		all.add(slider(Tab.CAMERA, "start_speed", Flight.MIN_SPEED, Flight.MAX_SPEED, 1, SettingsScreen::plain, ClientSettings::startSpeed, ClientSettings::withStartSpeed));
		all.add(slider(Tab.CAMERA, "follow_distance", Follow.MIN_DISTANCE, Follow.MAX_DISTANCE, 0.5, SettingsScreen::plain, ClientSettings::followDistance, ClientSettings::withFollowDistance));
		all.add(toggle(Tab.CAMERA, Toggle.GLIDE));
		all.add(slider(Tab.CAMERA, "glide_seconds", ClientSettings.MIN_GLIDE_SECONDS, ClientSettings.MAX_GLIDE_SECONDS, 0.5, SettingsScreen::plain, ClientSettings::glideSeconds, ClientSettings::withGlideSeconds, Toggle.GLIDE));
		all.add(slider(Tab.CAMERA, "smoothing", 0, ClientSettings.MAX_SMOOTHING, 0.1, SettingsScreen::percent, ClientSettings::smoothing, ClientSettings::withSmoothing));
		all.add(choice(Tab.CAMERA, "hear_target", new Boolean[] {true, false}, on -> Component.translatable(KEY + (on ? "hear_target.player" : "hear_target.camera")),
				s -> s.on(Toggle.HEAR_TARGET), (s, on) -> s.with(Toggle.HEAR_TARGET, on)));
		all.add(toggle(Tab.CAMERA, Toggle.CAMERA_TEXTS));
		all.add(toggle(Tab.CAMERA, Toggle.BODY_HURT));

		all.add(choice(Tab.DIRECTOR, "look", Look.values(), named("ghostcam.look."), ClientSettings::look, ClientSettings::withLook));
		all.add(toggle(Tab.DIRECTOR, Toggle.CINEMA_BARS));
		all.add(slider(Tab.DIRECTOR, "brighten_dark", 0, 1, 0.1, SettingsScreen::percent, ClientSettings::brightenDark, ClientSettings::withBrightenDark));
		all.add(slider(Tab.DIRECTOR, "camera_motion", 0, ClientSettings.MAX_CAMERA_MOTION, 0.1, SettingsScreen::percent, ClientSettings::cameraMotion, ClientSettings::withCameraMotion));
		all.add(choice(Tab.DIRECTOR, "pace", Pace.values(), named("ghostcam.pace."), ClientSettings::pace, ClientSettings::withPace));
		all.add(toggle(Tab.DIRECTOR, Toggle.FOLLOW_ACTION));

		for (Shot.Kind kind : Shot.Kind.values()) {
			String key = shotKey(kind);
			all.add(new Entry(Tab.SHOTS, key, false, List.of(), (x, y, width, height) -> Checkbox.builder(Component.translatable(key), font).pos(x, y).maxWidth(width)
					.selected(now().shot(kind)).onValueChange((box, on) -> change(now().withShot(kind, on))).build(), s -> s.withShot(kind, true)));
		}

		all.add(toggle(Tab.PLAYER, info).asBig());
		all.add(toggle(Tab.PLAYER, Toggle.HEARTS, info));
		all.add(slider(Tab.PLAYER, "hearts_seconds", ClientSettings.MIN_HEARTS_SECONDS, ClientSettings.ALWAYS, 1, SettingsScreen::seconds, ClientSettings::heartsSeconds, ClientSettings::withHeartsSeconds, info, Toggle.HEARTS));
		all.add(toggle(Tab.PLAYER, Toggle.AIR_AND_HUNGER, info));
		all.add(choice(Tab.PLAYER, "effects", Effects.values(), named("ghostcam.effects."), ClientSettings::effects, ClientSettings::withEffects, info));
		all.add(choice(Tab.PLAYER, "held_map", HeldMap.values(), named("ghostcam.held_map."), ClientSettings::heldMap, ClientSettings::withHeldMap, info));
		for (Toggle toggle : List.of(Toggle.OPPONENT, Toggle.HOTBAR, Toggle.CLICKS, Toggle.LOW_HEALTH_EDGE, Toggle.EFFECT_EDGE)) {
			all.add(toggle(Tab.PLAYER, toggle, info));
		}

		all.add(toggle(Tab.POPUPS, info).asBig());
		for (Toggle toggle : List.of(Toggle.RARE_FINDS, Toggle.PICKUPS, Toggle.BIG_KILLS, Toggle.TOOLS, Toggle.TOTEM, Toggle.ADVANCEMENTS, Toggle.DEATH_CARD, Toggle.RUN_TIMER, Toggle.CHESTS, Toggle.PLAYER_NAME)) {
			all.add(toggle(Tab.POPUPS, toggle, info));
		}

		all.add(new Entry(Tab.STYLE, KEY + "style", true, List.of(), (x, y, width, height) -> {
			Function<Optional<Panel>, Component> name = panel -> panel.map(named("ghostcam.panel.")).orElseGet(() -> Component.translatable("ghostcam.panel.custom"));
			style = CycleButton.builder(name, now().style()).withValues(Arrays.stream(Panel.values()).map(Optional::of).toList())
					.create(x, y, width, height, Component.translatable(KEY + "style"), (button, panel) -> {
						change(now().withStyle(panel.orElseThrow()));
						refresh();
					});
			return style;
		}, s -> s.withStyle(Panel.PARCHMENT)));
		for (Part part : Part.values()) {
			String key = KEY + "style." + part.name().toLowerCase(Locale.ROOT);
			all.add(new Entry(Tab.STYLE, key, false, List.of(), (x, y, width, height) -> {
				var button = CycleButton.builder(named("ghostcam.panel."), now().style(part)).withValues(Panel.values()).create(x, y, width, height, Component.translatable(key), (b, panel) -> {
					change(now().withStyle(part, panel));
					refresh();
				});
				styles.put(part, button);
				return button;
			}, s -> s));
		}
		var timer = choice(Tab.STYLE, "style.run_timer", TimerLook.values(), named("ghostcam.timer_look."), ClientSettings::timerLook, ClientSettings::withTimerLook);
		all.add(new Entry(timer.tab, timer.key, false, timer.needs, (x, y, width, height) -> timerLook = timer.maker.make(x, y, width, height), timer.reset));
		var wood = choice(Tab.STYLE, "style.timer_wood", SignWood.values(), named("ghostcam.wood."), ClientSettings::timerWood, ClientSettings::withTimerWood);
		var sign = new Need(KEY + "style.sign", s -> s.timerLook() == TimerLook.SIGN);
		all.add(new Entry(wood.tab, wood.key, false, List.of(sign), (x, y, width, height) -> timerWood = wood.maker.make(x, y, width, height), wood.reset));

		var zones = new Need(KEY + "show_zones", s -> s.markers().zones() != ZonesShown.OFF);
		var cameras = new Need(KEY + "show_cameras", s -> s.on(Toggle.SHOW_CAMERAS));
		var any = new Need(KEY + "show_any", s -> zones.met.test(s) || cameras.met.test(s));
		all.add(choice(Tab.WORLD, "show_zones", ZonesShown.values(), named("ghostcam.zones_shown."), s -> s.markers().zones(), (s, v) -> s.withMarkers(s.markers().withZones(v))));
		all.add(entry(Tab.WORLD, Toggle.AREAS, List.of(zones)));
		all.add(toggle(Tab.WORLD, Toggle.SHOW_CAMERAS));
		all.add(entry(Tab.WORLD, Toggle.CAMERA_VIEWS, List.of(cameras)));
		all.add(entry(Tab.WORLD, Toggle.MARKER_NAMES, List.of(any)));
		all.add(entry(Tab.WORLD, Toggle.MARKERS_THROUGH_WALLS, List.of(any)));
		all.add(slider(Tab.WORLD, "marker_distance", ClientSettings.MIN_MARKER_DISTANCE, ClientSettings.MAX_MARKER_DISTANCE, 1, SettingsScreen::plain, s -> s.markers().distance(), (s, v) -> s.withMarkers(s.markers().withDistance(v))));
		return all;
	}

	private Entry toggle(Tab tab, Toggle toggle, Toggle... needs) {
		return entry(tab, toggle, needs(needs));
	}

	private static List<Need> needs(Toggle... toggles) {
		return Arrays.stream(toggles).map(t -> new Need(key(t), s -> s.on(t))).toList();
	}

	private Entry entry(Tab tab, Toggle toggle, List<Need> needs) {
		return new Entry(tab, key(toggle), false, needs, (x, y, width, height) -> CycleButton.onOffBuilder(now().on(toggle)).create(x, y, width, height, Component.translatable(key(toggle)), (button, on) -> {
			change(now().with(toggle, on));
			refresh();
		}), s -> s.with(toggle, ClientSettings.DEFAULTS.on(toggle)));
	}

	private <T> Entry choice(Tab tab, String name, T[] values, Function<? super T, Component> text, Function<ClientSettings, T> get, BiFunction<ClientSettings, T, ClientSettings> with, Toggle... needs) {
		return new Entry(tab, KEY + name, false, needs(needs), (x, y, width, height) -> CycleButton.<T>builder(text::apply, get.apply(now())).withValues(values)
				.create(x, y, width, height, Component.translatable(KEY + name), (button, value) -> {
					change(with.apply(now(), value));
					refresh();
				}), s -> with.apply(s, get.apply(ClientSettings.DEFAULTS)));
	}

	private Entry slider(Tab tab, String name, double min, double max, double step, DoubleFunction<Component> text, ToDoubleFunction<ClientSettings> get, BiFunction<ClientSettings, Double, ClientSettings> with, Toggle... needs) {
		return new Entry(tab, KEY + name, false, needs(needs), (x, y, width, height) -> new Slider(x, y, width, height, name, min, max, step, get.applyAsDouble(now()), text, with),
				s -> with.apply(s, get.applyAsDouble(ClientSettings.DEFAULTS)));
	}

	private static <E extends Enum<E>> Function<E, Component> named(String prefix) {
		return value -> value.name().equals("OFF") ? CommonComponents.OPTION_OFF : Component.translatable(prefix + value.name().toLowerCase(Locale.ROOT));
	}

	private static Component percent(double value) {
		return value == 0 ? CommonComponents.OPTION_OFF : Component.literal(Math.round(value * 100) + "%");
	}

	private static Component seconds(double value) {
		return value >= ClientSettings.ALWAYS ? Component.translatable(KEY + "always") : Component.translatable(KEY + "seconds", plain(value));
	}

	/** With one decimal, if it needs one. */
	private static Component plain(double value) {
		double rounded = Math.round(value * 10) / 10.0;
		return Component.literal(rounded == Math.rint(rounded) ? String.valueOf((long) rounded) : String.valueOf(rounded));
	}

	private void resetTab() {
		var settings = now();
		for (Entry entry : entries()) {
			if (entry.tab == tab) {
				settings = entry.reset.apply(settings);
			}
		}
		change(settings);
		showEntries();
	}

	private void exportAll() {
		minecraft.keyboardHandler.setClipboard(now().text());
		news(exports, "exported", null);
	}

	/** What was there before is kept in a file of its own. */
	private void importAll() {
		ClientSettings settings;
		try {
			settings = ClientSettings.parse(minecraft.keyboardHandler.getClipboard());
		} catch (IllegalArgumentException e) {
			news(imports, "not_imported", Component.translatable(KEY + "not_imported.tip", e.getMessage()));
			return;
		}
		try {
			now().save(SettingsFile.get().path().resolveSibling("ghostcam-client.before-import.json"));
		} catch (IOException e) {
			GhostCam.LOGGER.error("Could not keep the settings before an import", e);
			news(imports, "not_imported", Component.translatable(KEY + "not_saved"));
			return;
		}
		change(settings);
		showEntries();
		news(imports, "imported", null);
	}

	/** On the button itself, for a moment. */
	private void news(Button button, String name, @Nullable Component why) {
		oldNews();
		button.setMessage(Component.translatable(KEY + name));
		if (why != null) {
			button.setTooltip(Tooltip.create(why));
		}
		newsTicks = why == null ? NEWS_TICKS : 3 * NEWS_TICKS;
	}

	private void oldNews() {
		newsTicks = 0;
		exports.setMessage(Component.translatable(KEY + "export"));
		imports.setMessage(Component.translatable(KEY + "import"));
		imports.setTooltip(Tooltip.create(Component.translatable(KEY + "import.tip")));
	}

	@Override
	public void tick() {
		if (newsTicks > 0 && --newsTicks == 0) {
			oldNews();
		}
	}

	@Override
	//? if >=26.4 {
	/*public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
	*///?} else if >=26 {
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
	//?} else {
	/*public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
	*///?}
		if (tab == Tab.STYLE && !searches()) {
			styles.forEach((part, button) -> {
				if (button.isHovered()) {
					example = part;
				}
			});
			if (timerLook != null && timerLook.isHovered() || timerWood != null && Shown.is(timerWood) && timerWood.isHovered()) {
				example = null;
			}
			int x = left() + HALF + GAP;
			int rows = Part.values().length + (timerWood != null && Shown.is(timerWood) ? 0 : 1);
			int height = rows * ROW - (ROW - HEIGHT);
			if (example == null) {
				StyleExample.timer(graphics, now(), x, BELOW_BIG, HALF, height);
			} else {
				StyleExample.extract(graphics, example, now().style(example), x, BELOW_BIG, HALF, height);
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	/** However the screen went, also by leaving the world. */
	@Override
	public void removed() {
		if (!now().equals(saved)) {
			saved = now();
			SettingsFile.get().save();
		}
	}

	private static final class Slider extends AbstractSliderButton {
		private final String key;
		private final double min;
		private final double max;
		private final double step;
		private final DoubleFunction<Component> text;
		private final BiFunction<ClientSettings, Double, ClientSettings> change;
		/** The setting, which need not be a whole step if the file was edited. */
		private double setting;

		Slider(int x, int y, int width, int height, String name, double min, double max, double step, double setting, DoubleFunction<Component> text,
				BiFunction<ClientSettings, Double, ClientSettings> change) {
			super(x, y, width, height, Component.empty(), (setting - min) / (max - min));
			this.key = KEY + name;
			this.min = min;
			this.max = max;
			this.step = step;
			this.setting = setting;
			this.text = text;
			this.change = change;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable(key, text.apply(setting)));
		}

		@Override
		protected void applyValue() {
			// Divided and not multiplied, as 3 * 0.1 is not 0.3.
			double perUnit = Math.round(1 / step);
			setting = Math.round((min + value * (max - min)) * perUnit) / perUnit;
			change(change.apply(now(), setting));
		}
	}
}
