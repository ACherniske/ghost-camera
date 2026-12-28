package ghostcam.client.ui;

import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.Finish;
import ghostcam.client.mixin.BossBarsAccess;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.run.RunClock;
import ghostcam.net.TargetRunPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/** The clock of a timed run, at the top in the middle. It stops with a jump, and then tells the hundredths. */
final class RunDisplay {
	private static final int TICKS = 20;
	private static final int FADE = 8;
	private static final int JUMP = 10;
	private static final int HEIGHT = 15;
	private static final int EDGE = 7;
	private static final int MARGIN = 4;
	/** A boss bar with its name, and what is above the first. */
	private static final int BOSS_BAR = 19;
	private static final int ABOVE_BARS = 3;

	private RunClock.State state = RunClock.State.NONE;
	private int entity;
	private int ticks;
	private int in;
	/** Ticks since it stopped. */
	private int since;
	private double bottom;

	void receive(TargetRunPayload run) {
		if (run.state() == RunClock.State.NONE) {
			// It fades with what it says.
			entity = -1;
			return;
		}
		if (run.state() != state) {
			since = 0;
		}
		// The clock never goes back a second only because the server is a little behind.
		boolean same = run.entityId() == entity && run.state() == RunClock.State.RUNNING && state == run.state() && run.ticks() < ticks && ticks - run.ticks() < TICKS;
		ticks = same ? ticks : run.ticks();
		state = run.state();
		entity = run.entityId();
	}

	/** Once per game tick; -1 if nobody is followed. */
	void tick(int followed) {
		boolean running = state == RunClock.State.RUNNING;
		if (running && entity == followed) {
			ticks++;
		}
		since++;
		// The result is still told of somebody who has gone.
		boolean wanted = entity != -1 && (running ? entity == followed : state != RunClock.State.NONE && since < RunClock.SHOWN);
		in = Math.clamp(in + (wanted ? 1 : -1), 0, FADE);
		if (followed == -1 && running && in == 0) {
			forget();
		}
	}

	private void forget() {
		state = RunClock.State.NONE;
		entity = -1;
	}

	/** Where it ends, or 0. */
	double bottom() {
		return bottom;
	}

	void extract(GuiGraphicsExtractor graphics, float partialTick) {
		bottom = 0;
		var settings = SettingsFile.get().settings();
		if (in == 0 || state == RunClock.State.NONE || !settings.shows(Toggle.RUN_TIMER)) {
			return;
		}
		var look = PanelLook.valueOf(settings.style(ClientSettings.Part.RUN_TIMER).name());
		boolean running = state == RunClock.State.RUNNING;
		int bars = ((BossBarsAccess) Minecraft.getInstance().gui.hud.getBossOverlay()).ghostcam$events().size();
		double top = Math.max(Finish.get().bar(graphics), bars == 0 ? 0 : ABOVE_BARS + bars * BOSS_BAR) + MARGIN + look.border / 2.0;
		double shown = PlayerInfo.smooth(in / (double) FADE);
		double y = top - (1 - shown) * (top + HEIGHT + look.border);
		double jump = running ? 0 : Math.max(0, 1 - (since + partialTick) / JUMP);
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(graphics.guiWidth() / 2f, (float) y + HEIGHT / 2f);
		pose.scale((float) (1 + 0.35 * jump * jump));
		draw(graphics, look, state, ticks);
		pose.popMatrix();
		bottom = Math.max(0, y + HEIGHT + look.border / 2.0);
	}

	/** Around the middle. */
	static void draw(GuiGraphicsExtractor graphics, PanelLook look, RunClock.State state, int ticks) {
		var font = Minecraft.getInstance().font;
		boolean running = state == RunClock.State.RUNNING;
		String text = running ? time(ticks) : exact(ticks);
		// Its edges do not move with every second.
		int width = font.width(text.replaceAll("\\d", "0")) + 2 * EDGE;
		graphics.pose().translate(-width / 2f, -HEIGHT / 2f);
		look.panel(graphics, width, HEIGHT, 0, running ? 0x8A6A40 : state == RunClock.State.FINISHED ? Toasts.GOLD : Toasts.RED);
		int color = running ? look.ink : state == RunClock.State.FINISHED ? Toasts.gold(look) : Toasts.red(look);
		graphics.text(font, text, EDGE, 4, color, look.shadow);
	}

	/** Hours only if there are any. */
	static String time(int ticks) {
		int seconds = ticks / TICKS;
		return seconds < 3600 ? "%d:%02d".formatted(seconds / 60, seconds % 60) : "%d:%02d:%02d".formatted(seconds / 3600, seconds / 60 % 60, seconds % 60);
	}

	private static String exact(int ticks) {
		return "%s.%02d".formatted(time(ticks), ticks % TICKS * 100 / TICKS);
	}
}
