package ghostcam.client.director;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.SettingsFile;
import ghostcam.core.camera.ClientSettings.Look;
import ghostcam.core.director.Exposure;
import ghostcam.core.director.Shot;
import ghostcam.core.geom.Pos;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

/** What is laid over the director's picture: a look, cinema bars, a fade when the film goes somewhere else. */
public final class Finish {
	private static final Finish INSTANCE = new Finish();
	/** Width by height between the bars. */
	private static final double CINEMA = 2.39;
	private static final int BAR_TICKS = 12;
	private static final int FADE_TICKS = 10;
	/** A cut over more blocks than this is to another place. */
	private static final double ELSEWHERE = 48;
	/** Nearer than this, everybody sees who it is without a name. */
	private static final double NEAR = 7;

	private int bars;
	private int fade;
	private boolean on;
	private final Exposure exposure = new Exposure();

	private Finish() {
	}

	public static Finish get() {
		return INSTANCE;
	}

	/** Once per game tick. */
	public void tick() {
		on = AutoDirector.get().on() && CameraRig.get().active();
		bars = Math.clamp(bars + (on && SettingsFile.get().settings().cinemaBars() ? 1 : -1), 0, BAR_TICKS);
		if (!CameraRig.get().active()) {
			bars = 0;
		}
		fade = on ? Math.max(0, fade - 1) : 0;
		AutoDirector.get().subject().filter(s -> on).ifPresentOrElse(
				s -> exposure.tick(s.level().getMaxLocalRawBrightness(BlockPos.containing(s.getEyePosition())), SettingsFile.get().settings().brightenDark()),
				exposure::reset);
	}

	/** The camera jumps. */
	void cut(Pos from, Pos to) {
		if (Math.hypot(Math.hypot(from.x() - to.x(), from.y() - to.y()), from.z() - to.z()) > ELSEWHERE) {
			fade = FADE_TICKS;
		}
	}

	/** The screen effect of the chosen look, while the director films. */
	public Optional<Identifier> effect() {
		Look look = SettingsFile.get().settings().look();
		return on && look != Look.OFF ? Optional.of(Identifier.fromNamespaceAndPath("ghostcam", look.name().toLowerCase(Locale.ROOT))) : Optional.empty();
	}

	/** The least light there is in the director's picture, of 1. */
	public float lift() {
		// A silhouette is meant to be dark.
		return AutoDirector.get().shot().filter(s -> on && s.kind() == Shot.Kind.SILHOUETTE).isPresent() ? 0 : (float) exposure.lift();
	}

	/** Whether the name over somebody only covers the picture. */
	public boolean hidesNameOf(Entity entity, double distanceSquared) {
		// From right above, it would hide the player and not only the sky; and through a wall, it would tell who comes.
		boolean covers = distanceSquared < NEAR * NEAR || AutoDirector.get().shot().filter(s -> s.kind() == Shot.Kind.TOP || s.kind() == Shot.Kind.REVEAL || s.kind() == Shot.Kind.DOORWAY).isPresent();
		return on && covers && AutoDirector.get().subject().filter(s -> s.getId() == entity.getId()).isPresent();
	}

	/** Below all texts. */
	public void extract(GuiGraphicsExtractor graphics, float partialTick) {
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		if (fade > 0) {
			graphics.fill(0, 0, width, height, (int) (255 * Math.clamp((fade - partialTick) / FADE_TICKS, 0, 1)) << 24);
		}
		int bar = (int) Math.round(Math.max(0, height - width / CINEMA) / 2 * bars / BAR_TICKS);
		if (bar > 0) {
			graphics.fill(0, 0, width, bar, 0xFF000000);
			graphics.fill(0, height - bar, width, height, 0xFF000000);
		}
	}
}
