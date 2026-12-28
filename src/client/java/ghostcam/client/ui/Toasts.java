package ghostcam.client.ui;

import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.Finish;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/** Advancements of the followed player, as Minecraft tells the player themself, but in the style of the panels. */
final class Toasts {
	private static final int TICKS = 5 * 20;
	private static final int SLIDE = 9;
	private static final int MOST = 3;
	private static final int HEIGHT = 28;
	private static final int TEXT_X = 30;
	private static final int TEXT = 150;
	private static final int EDGE = 8;
	private static final int MARGIN = 5;
	private static final int GOLD = 0xD9A520;
	private static final int PURPLE = 0x9A3FC0;

	private static final class Toast {
		private final DisplayInfo display;
		private final ItemStack icon;
		private int ticks;
		/** What a panel or the map has of the right side; the same for as long as it is there. */
		private double taken;

		private Toast(DisplayInfo display) {
			this.display = display;
			this.icon = display.icon().create();
		}

		private boolean challenge() {
			return display.type() == AdvancementType.CHALLENGE;
		}
	}

	private final List<Toast> toasts = new ArrayList<>();
	private double bottom;

	/** Where those near the middle end, or 0. */
	double bottom() {
		return bottom;
	}

	void add(DisplayInfo display) {
		var settings = SettingsFile.get().settings();
		if (settings.playerInfo() && settings.info().advancements()) {
			toasts.add(new Toast(display));
		}
	}

	/** More than fit wait for their turn. */
	void tick() {
		for (Toast toast : toasts.subList(0, Math.min(MOST, toasts.size()))) {
			if (toast.ticks++ == 0) {
				var sounds = Minecraft.getInstance().getSoundManager();
				sounds.play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_IN, 1));
				if (toast.challenge()) {
					sounds.play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1));
				}
			}
		}
		toasts.removeIf(t -> t.ticks > TICKS);
	}

	/** {@code taken} is what a panel or the map has of the right side. */
	void extract(GuiGraphicsExtractor graphics, double taken, float partialTick) {
		bottom = 0;
		var settings = SettingsFile.get().settings();
		var look = PanelLook.valueOf(settings.panel().name());
		double y = Finish.get().bar(graphics) + MARGIN + look.border;
		for (Toast toast : toasts.subList(0, Math.min(MOST, toasts.size()))) {
			if (toast.ticks == 0) {
				continue;
			}
			if (toast.ticks == 1) {
				toast.taken = taken;
			}
			double t = toast.ticks - 1 + partialTick;
			double in = t < SLIDE ? over(t / SLIDE) : PlayerInfo.smooth((TICKS - t) / SLIDE);
			toast(graphics, look, toast, y, in, t);
			if (toast.taken > 0) {
				bottom = (y + HEIGHT + look.border) * Math.clamp(in, 0, 1);
			}
			y += (HEIGHT + 2 * look.border + 2) * Math.clamp(in, 0, 1);
		}
	}

	/** A little too far, and back. */
	private static double over(double part) {
		double p = Math.clamp(part, 0, 1) - 1;
		return 1 + 2.2 * p * p * p + 1.2 * p * p;
	}

	private static void toast(GuiGraphicsExtractor graphics, PanelLook look, Toast toast, double y, double in, double t) {
		var font = Minecraft.getInstance().font;
		var kind = toast.display.type().getDisplayName();
		String title = toast.display.title().getString();
		if (font.width(title) > TEXT) {
			title = font.plainSubstrByWidth(title, TEXT - font.width("...")) + "...";
		}
		int width = TEXT_X + Math.max(font.width(kind), font.width(title)) + EDGE;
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
		int accent = toast.challenge() ? PURPLE : GOLD;
		// Without a line below the title, which is not at the left here.
		look.panel(graphics, width, HEIGHT, 0, accent);
		look.slot(graphics, 5, 5, 18, 18);
		// The icon comes last, with a jump.
		Moments.icon(graphics, toast.icon, 6, 6, over((t - SLIDE * 0.7) / 7));
		graphics.text(font, kind, TEXT_X, 5, head(look, toast.challenge()), look.shadow);
		graphics.text(font, title, TEXT_X, 16, look.ink, look.shadow);
		pose.popMatrix();
	}

	/** Gold and purple that can be read on the panel. */
	private static int head(PanelLook look, boolean challenge) {
		if (look.shadow) {
			return challenge ? 0xFFFF88FF : 0xFFFFD84A;
		}
		return challenge ? 0xFF7A2A9A : 0xFF8A5A08;
	}
}
