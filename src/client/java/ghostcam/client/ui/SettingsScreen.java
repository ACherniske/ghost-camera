package ghostcam.client.ui;

import ghostcam.client.camera.SettingsFile;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.Flight;
import ghostcam.core.camera.Follow;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.DoubleFunction;
import java.util.function.UnaryOperator;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The camera settings. Changes count at once and are saved when the screen goes. */
public class SettingsScreen extends Screen {
	private static final int WIDTH = 200;
	/** Two beside each other. */
	private static final int HALF = 98;
	/** On the page with two columns. */
	private static final int COLUMN = 150;
	private static final int GAP = 8;
	private static final int HEIGHT = 20;
	private static final int ROW = 24;
	private static final int TITLE_Y = 12;
	private static final int TOP = 32;

	private enum Page {
		CAMERA("title"), PICTURE("picture"), INFO("info");

		private final String title;

		Page(String title) {
			this.title = title;
		}
	}

	private final @Nullable Screen parent;
	private final Page page;
	/** What is in the file. */
	private ClientSettings saved = SettingsFile.get().settings();

	/** {@code parent} is shown afterwards; null for the game. */
	public SettingsScreen(@Nullable Screen parent) {
		this(parent, Page.CAMERA);
	}

	private SettingsScreen(@Nullable Screen parent, Page page) {
		super(Component.translatable("ghostcam.settings." + page.title));
		this.parent = parent;
		this.page = page;
	}

	@Override
	protected void init() {
		ClientSettings now = SettingsFile.get().settings();
		int left = (width - WIDTH) / 2;
		addRenderableWidget(new StringWidget((width - font.width(title)) / 2, TITLE_Y, font.width(title), font.lineHeight, title, font));
		if (page == Page.INFO) {
			infoPage(now);
			return;
		}
		if (page == Page.PICTURE) {
			addRenderableWidget(new Slider(0, "camera_motion", 0, ClientSettings.MAX_CAMERA_MOTION, 0.1, now.cameraMotion(), SettingsScreen::percent, ClientSettings::withCameraMotion));
			addRenderableWidget(CycleButton.onOffBuilder(now.cinemaBars()).create(left, TOP + ROW, WIDTH, HEIGHT, Component.translatable("ghostcam.settings.cinema_bars"),
					(button, on) -> change(SettingsFile.get().settings().withCinemaBars(on))));
			addRenderableWidget(CycleButton.builder(SettingsScreen::name, now.look()).withValues(ClientSettings.Look.values()).create(left, TOP + 2 * ROW, WIDTH, HEIGHT,
					Component.translatable("ghostcam.settings.look"), (button, look) -> change(SettingsFile.get().settings().withLook(look))));
			addRenderableWidget(new Slider(3, "brighten_dark", 0, 1, 0.1, now.brightenDark(), SettingsScreen::percent, ClientSettings::withBrightenDark));
			addRenderableWidget(CycleButton.onOffBuilder(now.followAction()).create(left, TOP + 4 * ROW, WIDTH, HEIGHT, Component.translatable("ghostcam.settings.follow_action"),
					(button, on) -> change(SettingsFile.get().settings().withFollowAction(on))));
			addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(left, TOP + 5 * ROW + 8, WIDTH, HEIGHT).build());
			return;
		}
		addRenderableWidget(new Slider(0, "start_speed", Flight.MIN_SPEED, Flight.MAX_SPEED, 1, now.startSpeed(), SettingsScreen::plain, ClientSettings::withStartSpeed));
		addRenderableWidget(CycleButton.onOffBuilder(now.glide()).create(left, TOP + ROW, WIDTH, HEIGHT, Component.translatable("ghostcam.settings.glide"),
				(button, on) -> change(SettingsFile.get().settings().withGlide(on))));
		addRenderableWidget(new Slider(2, "glide_seconds", ClientSettings.MIN_GLIDE_SECONDS, ClientSettings.MAX_GLIDE_SECONDS, 0.5, now.glideSeconds(),
				SettingsScreen::plain, ClientSettings::withGlideSeconds));
		addRenderableWidget(new Slider(3, "follow_distance", Follow.MIN_DISTANCE, Follow.MAX_DISTANCE, 0.5, now.followDistance(),
				SettingsScreen::plain, ClientSettings::withFollowDistance));
		addRenderableWidget(new Slider(4, "smoothing", 0, ClientSettings.MAX_SMOOTHING, 0.1, now.smoothing(),
				SettingsScreen::percent, ClientSettings::withSmoothing));
		addRenderableWidget(CycleButton.onOffBuilder(now.hearTarget()).create(left, TOP + 5 * ROW, WIDTH, HEIGHT, Component.translatable("ghostcam.settings.hear_target"),
				(button, on) -> change(SettingsFile.get().settings().withHearTarget(on))));
		addRenderableWidget(open("picture_open", Page.PICTURE, left));
		addRenderableWidget(open("info_open", Page.INFO, left + WIDTH - HALF));
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(left, TOP + 7 * ROW + 8, WIDTH, HEIGHT).build());
	}

	private Button open(String text, Page page, int x) {
		return Button.builder(Component.translatable("ghostcam.settings." + text), b -> minecraft.gui.setScreen(new SettingsScreen(this, page))).bounds(x, TOP + 6 * ROW, HALF, HEIGHT).build();
	}

	/** Two columns, or it would be too many rows for a small window. */
	private void infoPage(ClientSettings now) {
		var info = now.info();
		int left = (width - GAP) / 2 - COLUMN;
		int right = (width + GAP) / 2;
		addRenderableWidget(CycleButton.onOffBuilder(now.playerInfo()).create(left, TOP, COLUMN, HEIGHT, Component.translatable("ghostcam.settings.player_info"),
				(button, on) -> change(SettingsFile.get().settings().withPlayerInfo(on))));
		addRenderableWidget(CycleButton.builder(SettingsScreen::name, now.panel()).withValues(ClientSettings.Panel.values()).create(right, TOP, COLUMN, HEIGHT,
				Component.translatable("ghostcam.settings.panel"), (button, panel) -> change(SettingsFile.get().settings().withPanel(panel))));
		toggle("hearts", left, 1, info.hearts(), ClientSettings.Info::withHearts);
		toggle("effects", right, 1, info.effects(), ClientSettings.Info::withEffects);
		toggle("air_and_hunger", left, 2, info.airAndHunger(), ClientSettings.Info::withAirAndHunger);
		toggle("moments", right, 2, info.moments(), ClientSettings.Info::withMoments);
		toggle("pickups", left, 3, info.pickups(), ClientSettings.Info::withPickups);
		toggle("advancements", right, 3, info.advancements(), ClientSettings.Info::withAdvancements);
		toggle("death_card", left, 4, info.deathCard(), ClientSettings.Info::withDeathCard);
		toggle("opponent", right, 4, info.opponent(), ClientSettings.Info::withOpponent);
		toggle("clicks", left, 5, info.clicks(), ClientSettings.Info::withClicks);
		toggle("run_timer", left, 6, info.runTimer(), ClientSettings.Info::withRunTimer);
		addRenderableWidget(CycleButton.builder(SettingsScreen::name, info.heldMap()).withValues(ClientSettings.HeldMap.values()).create(right, TOP + 5 * ROW, COLUMN, HEIGHT,
				Component.translatable("ghostcam.settings.held_map"), (button, place) -> changeInfo(i -> i.withHeldMap(place))));
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds((width - WIDTH) / 2, TOP + 7 * ROW + 4, WIDTH, HEIGHT).build());
	}

	private void toggle(String name, int x, int row, boolean now, BiFunction<ClientSettings.Info, Boolean, ClientSettings.Info> change) {
		addRenderableWidget(CycleButton.onOffBuilder(now).create(x, TOP + row * ROW, COLUMN, HEIGHT, Component.translatable("ghostcam.settings." + name),
				(button, on) -> changeInfo(i -> change.apply(i, on))));
	}

	private static void changeInfo(UnaryOperator<ClientSettings.Info> change) {
		var now = SettingsFile.get().settings();
		change(now.withInfo(change.apply(now.info())));
	}

	private static Component name(ClientSettings.HeldMap place) {
		return place == ClientSettings.HeldMap.OFF ? CommonComponents.OPTION_OFF : Component.translatable("ghostcam.held_map." + place.name().toLowerCase(Locale.ROOT));
	}

	private static void change(ClientSettings settings) {
		SettingsFile.get().set(settings);
	}

	private static Component name(ClientSettings.Look look) {
		return Component.translatable("ghostcam.look." + look.name().toLowerCase(Locale.ROOT));
	}

	private static Component name(ClientSettings.Panel panel) {
		return Component.translatable("ghostcam.panel." + panel.name().toLowerCase(Locale.ROOT));
	}

	private static Component percent(double value) {
		return value == 0 ? CommonComponents.OPTION_OFF : Component.literal(Math.round(value * 100) + "%");
	}

	/** With one decimal, if it needs one. */
	private static Component plain(double value) {
		double rounded = Math.round(value * 10) / 10.0;
		return Component.literal(rounded == Math.rint(rounded) ? String.valueOf((long) rounded) : String.valueOf(rounded));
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
		ClientSettings now = SettingsFile.get().settings();
		if (!now.equals(saved)) {
			saved = now;
			SettingsFile.get().save();
		}
	}

	private final class Slider extends AbstractSliderButton {
		private final String key;
		private final double min;
		private final double max;
		private final double step;
		private final DoubleFunction<Component> text;
		private final BiFunction<ClientSettings, Double, ClientSettings> change;
		/** The setting, which need not be a whole step if the file was edited. */
		private double setting;

		Slider(int row, String name, double min, double max, double step, double setting, DoubleFunction<Component> text,
				BiFunction<ClientSettings, Double, ClientSettings> change) {
			super((SettingsScreen.this.width - WIDTH) / 2, TOP + row * ROW, WIDTH, HEIGHT, Component.empty(), (setting - min) / (max - min));
			this.key = "ghostcam.settings." + name;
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
			change(change.apply(SettingsFile.get().settings(), setting));
		}
	}
}
