package ghostcam.client.ui;

import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.Finish;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/** What the followed player has done, as Minecraft tells of advancements, but in the style of the panels. */
final class Toasts {
	private static final int TICKS = 5 * 20;
	private static final int SLIDE = 9;
	private static final int MOST = 3;
	private static final int HEIGHT = 28;
	private static final int TEXT_X = 30;
	private static final int TEXT = 150;
	private static final int EDGE = 8;
	private static final int MARGIN = 5;
	static final int GOLD = 0xD9A520;
	private static final int PURPLE = 0x9A3FC0;
	static final int RED = 0xB04038;

	/** What a toast is about, which decides its colour. */
	enum Kind {
		GOOD, GREAT, BAD
	}

	private static final class Toast {
		private final Component head;
		private final String title;
		private final ItemStack icon;
		private final Kind kind;
		private final boolean challenge;
		private int ticks;
		/** What a panel or the map has of the right side; the same for as long as it is there. */
		private double taken;

		private Toast(Component head, Component title, ItemStack icon, Kind kind, boolean challenge) {
			this.head = head;
			this.title = title.getString();
			this.icon = icon;
			this.kind = kind;
			this.challenge = challenge;
		}
	}

	private final List<Toast> toasts = new ArrayList<>();
	private double bottom;
	private double side;

	/** Where those near the middle end, or 0. */
	double bottom() {
		return bottom;
	}

	/** The same for those on the right side, in the last picture. */
	double side() {
		return side;
	}

	void add(DisplayInfo display) {
		var settings = SettingsFile.get().settings();
		if (settings.shows(Toggle.ADVANCEMENTS)) {
			boolean challenge = display.type() == AdvancementType.CHALLENGE;
			toasts.add(new Toast(display.type().getDisplayName(), display.title(), display.icon().create(), challenge ? Kind.GREAT : Kind.GOOD, challenge));
		}
	}

	/** Not twice at the same time: a find is seen on the ground and in the hotbar. */
	void add(Toggle wanted, String head, Component title, ItemStack icon, Kind kind) {
		String key = "ghostcam.info." + head;
		if (SettingsFile.get().settings().shows(wanted) && toasts.stream().noneMatch(t -> t.title.equals(title.getString()) && t.head.getContents() instanceof TranslatableContents c && c.getKey().equals(key))) {
			toasts.add(new Toast(Component.translatable(key), title, icon.copyWithCount(1), kind, false));
		}
	}

	/** More than fit wait for their turn. */
	void tick() {
		for (Toast toast : toasts.subList(0, Math.min(MOST, toasts.size()))) {
			if (toast.ticks++ == 0) {
				var sounds = Minecraft.getInstance().getSoundManager();
				sounds.play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_IN, 1));
				if (toast.challenge) {
					sounds.play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1));
				}
			}
		}
		toasts.removeIf(t -> t.ticks > TICKS);
	}

	/** {@code taken} is what a panel or the map has of the right side, {@code above} where the clock in the middle ends. */
	void extract(GuiGraphicsExtractor graphics, double taken, double above, float partialTick) {
		bottom = side = 0;
		var settings = SettingsFile.get().settings();
		var look = PanelLook.valueOf(settings.style(ClientSettings.Part.POPUPS).name());
		double right = Finish.get().bar(graphics) + MARGIN + look.border;
		double middle = Math.max(right, above + look.border + 2);
		for (Toast toast : toasts.subList(0, Math.min(MOST, toasts.size()))) {
			if (toast.ticks == 0) {
				continue;
			}
			if (toast.ticks == 1) {
				toast.taken = taken;
			}
			double y = toast.taken > 0 ? middle : right;
			double t = toast.ticks - 1 + partialTick;
			double in = t < SLIDE ? over(t / SLIDE) : PlayerInfo.smooth((TICKS - t) / SLIDE);
			toast(graphics, look, toast, y, in, t);
			if (toast.taken > 0) {
				bottom = (y + HEIGHT + look.border) * Math.clamp(in, 0, 1);
			} else {
				side = Math.max(side, (y + HEIGHT + look.border) * Math.clamp(in, 0, 1));
			}
			double next = (HEIGHT + 2 * look.border + 2) * Math.clamp(in, 0, 1);
			right += next;
			middle += next;
		}
	}

	/** A little too far, and back. */
	private static double over(double part) {
		double p = Math.clamp(part, 0, 1) - 1;
		return 1 + 2.2 * p * p * p + 1.2 * p * p;
	}

	private static void toast(GuiGraphicsExtractor graphics, PanelLook look, Toast toast, double y, double in, double t) {
		int width = width(toast);
		double reach = width + look.border + MARGIN;
		var pose = graphics.pose();
		pose.pushMatrix();
		if (toast.taken > 0) {
			// From above, near the middle.
			double x = Math.min((graphics.guiWidth() - width) / 2.0, graphics.guiWidth() - toast.taken - 2 * look.border - MARGIN - width);
			pose.translate((float) Math.max(look.border, x), (float) (y - (1 - in) * (y + HEIGHT + look.border)));
		} else {
			pose.translate((float) (graphics.guiWidth() - reach * in), (float) y);
		}
		// The icon comes last, with a jump.
		draw(graphics, look, toast, width, over((t - SLIDE * 0.7) / 7));
		pose.popMatrix();
	}

	/** Around the middle. */
	static void example(GuiGraphicsExtractor graphics, PanelLook look, Component head, ItemStack icon) {
		var toast = new Toast(head, icon.getHoverName(), icon, Kind.GREAT, false);
		int width = width(toast);
		graphics.pose().translate(-width / 2, -HEIGHT / 2);
		draw(graphics, look, toast, width, 1);
	}

	private static String title(Toast toast) {
		var font = Minecraft.getInstance().font;
		return font.width(toast.title) > TEXT ? font.plainSubstrByWidth(toast.title, TEXT - font.width("...")) + "..." : toast.title;
	}

	private static int width(Toast toast) {
		var font = Minecraft.getInstance().font;
		return TEXT_X + Math.max(font.width(toast.head), font.width(title(toast))) + EDGE;
	}

	private static void draw(GuiGraphicsExtractor graphics, PanelLook look, Toast toast, int width, double icon) {
		var font = Minecraft.getInstance().font;
		int accent = switch (toast.kind) {
			case GOOD -> GOLD;
			case GREAT -> PURPLE;
			case BAD -> RED;
		};
		// Without a line below the title, which is not at the left here.
		look.panel(graphics, width, HEIGHT, 0, accent);
		look.slot(graphics, 5, 5, 18, 18);
		Moments.icon(graphics, toast.icon, 6, 6, icon);
		graphics.text(font, toast.head, TEXT_X, 5, switch (toast.kind) {
			case GOOD -> gold(look);
			case GREAT -> look.shadow ? 0xFFFF88FF : 0xFF7A2A9A;
			case BAD -> red(look);
		}, look.shadow);
		graphics.text(font, title(toast), TEXT_X, 16, look.ink, look.shadow);
	}

	/** Gold that can be read on the panel. */
	static int gold(PanelLook look) {
		return look.shadow ? 0xFFFFD84A : 0xFF8A5A08;
	}

	static int red(PanelLook look) {
		return look.shadow ? 0xFFFF7A6A : 0xFF962A1C;
	}
}
