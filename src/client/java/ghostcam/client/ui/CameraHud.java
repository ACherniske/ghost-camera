package ghostcam.client.ui;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.target.Targets;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.FollowMode;
import ghostcam.net.BodyDamagedPayload;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** What the camera shows, why a view ended, and an alert when the body is hurt. */
public final class CameraHud {
	private static final CameraHud INSTANCE = new CameraHud();

	private static final int SPEED_TICKS = 40;
	private static final int NOTICE_TICKS = 100;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int YELLOW = 0xFFFFFF55;
	private static final int RED = 0xFFFF5555;
	private static final int MARGIN = 6;
	private static final int LINE_HEIGHT = 13;
	/** Where the hidden hotbar is, just below the chat. */
	private static final int ALERT_ABOVE_BOTTOM = 32;

	private boolean cleanView;
	private int bottom = MARGIN;
	private double speed;
	private int speedTicks;
	private @Nullable Component reason;
	private int reasonTicks;
	private @Nullable Component alert;
	private int alertTicks;
	/** The body's health at the last tick. */
	private float health;

	private CameraHud() {
	}

	public static CameraHud get() {
		return INSTANCE;
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(BodyDamagedPayload.TYPE, (payload, context) -> INSTANCE.hurt(payload.amount(), payload.healthAfter()));
	}

	/** Below the last of the texts at the upper left. */
	int bottom() {
		return bottom;
	}

	/** Whether only the picture is wanted. */
	public boolean cleanView() {
		return cleanView;
	}

	/** Shows or hides all of this and what stands in the world, until the game is closed. */
	public void toggleCleanView() {
		cleanView = !cleanView;
	}

	/** Once per game tick, after the camera and the view. */
	public void tick() {
		CameraRig rig = CameraRig.get();
		speedTicks--;
		reasonTicks--;
		alertTicks--;
		if (rig.speed() != speed) {
			speed = rig.speed();
			speedTicks = SPEED_TICKS;
		}
		GhostView.get().state().takeNews().ifPresent(news -> {
			reason = sentence(news);
			reasonTicks = NOTICE_TICKS;
		});
		LocalPlayer body = Minecraft.getInstance().player;
		if (body != null) {
			// Without a view the server says nothing about hits.
			if (body.getHealth() < health && !GhostView.get().isOpen()) {
				hurt(health - body.getHealth(), body.getHealth());
			}
			health = body.getHealth();
		}
		if (!rig.active()) {
			speedTicks = 0;
			reasonTicks = 0;
			alertTicks = 0;
		}
	}

	private void hurt(float lost, float left) {
		alert = Component.translatable("ghostcam.hud.hurt", number(lost), number(left));
		alertTicks = NOTICE_TICKS;
	}

	/** The server sends a few words, which may be newer than this client. */
	private static Component sentence(String reason) {
		String key = "ghostcam.hud.reason." + reason.toLowerCase(Locale.ROOT).replace(' ', '_');
		return Language.getInstance().has(key) ? Component.translatable(key) : Component.literal(reason);
	}

	private static String number(double value) {
		return new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(value);
	}

	/** Draws it all, at the top left except for the alert. */
	public void extract(GuiGraphicsExtractor graphics) {
		bottom = MARGIN;
		if (cleanView) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		if (SettingsFile.get().settings().on(Toggle.CAMERA_TEXTS)) {
			bottom = lines(graphics, font);
		}
		if (alertTicks > 0 && SettingsFile.get().settings().on(Toggle.BODY_HURT)) {
			int width = font.width(alert);
			graphics.textWithBackdrop(font, alert, (graphics.guiWidth() - width) / 2, graphics.guiHeight() - ALERT_ABOVE_BOTTOM, width, RED);
		}
	}

	/** Draws those at the upper left, and tells where the next one would go. */
	private int lines(GuiGraphicsExtractor graphics, Font font) {
		CameraRig rig = CameraRig.get();
		Component shot = AutoDirector.get().on() ? Component.translatable("ghostcam.hud.director", shot(rig)) : shot(rig);
		int y = line(graphics, font, shot, MARGIN, rig.targetLost() ? YELLOW : WHITE);
		if (AutoDirector.get().holds()) {
			y = line(graphics, font, Component.translatable("ghostcam.hud.held"), y, YELLOW);
		}
		if (AutoDirector.get().on() && SettingsFile.get().settings().on(Toggle.FOLLOW_ACTION)) {
			y = line(graphics, font, Component.translatable("ghostcam.hud.follow_action"), y, WHITE);
		}
		if (AutoDirector.get().avoidsEyes()) {
			y = line(graphics, font, Component.translatable("ghostcam.hud.no_eyes"), y, WHITE);
		}
		var zone = GhostView.get().state().viewing();
		if (zone.isPresent()) {
			y = line(graphics, font, Component.translatable("ghostcam.hud.zone", zone.get().name()), y, WHITE);
		}
		if (speedTicks > 0) {
			y = line(graphics, font, Component.translatable("ghostcam.hud.speed", number(speed)), y, WHITE);
		}
		if (reasonTicks > 0 && GhostView.get().state().endReason().isPresent()) {
			y = line(graphics, font, reason, y, YELLOW);
		}
		return y;
	}

	private static Component shot(CameraRig rig) {
		return rig.target().map(target -> rig.targetLost()
				? Component.translatable("ghostcam.hud.target_lost", Targets.label(target))
				: Component.translatable("ghostcam.hud.target", modeName(rig.mode()), Targets.label(target)))
				.orElseGet(() -> Component.translatable("ghostcam.hud.freecam"));
	}

	private static Component modeName(FollowMode mode) {
		return Component.translatable("ghostcam.mode." + mode.name().toLowerCase(Locale.ROOT));
	}

	/** Draws one line, and tells where the next one goes. */
	private static int line(GuiGraphicsExtractor graphics, Font font, Component text, int y, int color) {
		graphics.textWithBackdrop(font, text, MARGIN, y, font.width(text), color);
		return y + LINE_HEIGHT;
	}
}
