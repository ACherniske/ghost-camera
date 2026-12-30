package ghostcam.client.ui;

import java.util.Random;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

/**
 * A totem saves the followed player. Minecraft shows it spinning to nobody but them; here it jumps out of them, spins in rays
 * of light until it faces the audience, takes a hop, and is used up: it bursts into its pixels.
 */
final class TotemShow {
	private static final Identifier TOTEM = Identifier.withDefaultNamespace("textures/item/totem_of_undying.png");
	/** Of its texture, in pixels. */
	private static final int SIZE = 16;
	private static final int PIECE = 2;
	/** When each part begins, in ticks. */
	private static final double OUT = 9;
	private static final double FACES = 28;
	private static final double HOPS = 29;
	private static final double BURSTS = 38;
	private static final int END = 54;
	private static final double TURNS = 4;
	/** Of the picture's height. */
	private static final double LARGE = 0.36;
	private static final double SMALL = 0.24;
	private static final int RAYS = 10;
	private static final int SPARKS = 30;
	private static final int[] COLORS = {0xFFF6D94A, 0xFF7BD13E, 0xFFFFF6B0, 0xFF3F9E3A, 0xFFE9A93A};

	private int ticks = END;

	void start() {
		ticks = 0;
	}

	void stop() {
		ticks = END;
	}

	void tick() {
		ticks = Math.min(ticks + 1, END);
	}

	void extract(GuiGraphicsExtractor graphics, Player player, float partialTick) {
		double t = ticks + partialTick;
		if (ticks >= END) {
			return;
		}
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		boolean own = PlayerInfo.own(player);
		var head = own ? null : PlayerInfo.onScreen(graphics, player, partialTick).filter(p -> Math.abs(p.x()) < 1 && Math.abs(p.y()) < 1).orElse(null);
		double size = height * (own ? LARGE : SMALL);
		// Out of the hand in first person, else out of the player and over their head.
		double fromX = head == null ? width * 0.3 : at(head.x(), width);
		double fromY = head == null ? height : at(-head.y(), height) + size * 0.3;
		double toX = head == null ? width / 2.0 : Math.clamp(fromX, size * 0.7, width - size * 0.7);
		double toY = head == null ? height * 0.4 : Math.clamp(fromY - size * 1.2, size * 0.75, height - size * 0.75);
		double way = PlayerInfo.smooth(t / OUT);
		double x = fromX + (toX - fromX) * way;
		double y = fromY + (toY - fromY) * way;
		float pixel = (float) (size / SIZE * grown(t / OUT));
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate((float) x, (float) y);
		pose.scale(pixel);
		if (t < BURSTS + 6) {
			rays(graphics, t);
		}
		if (t < BURSTS) {
			totem(graphics, t);
		} else {
			pieces(graphics, t - BURSTS);
		}
		sparks(graphics, t - OUT * 0.6, 1);
		sparks(graphics, t - BURSTS, 2);
		pose.popMatrix();
	}

	private static double at(double point, int length) {
		return (point + 1) / 2 * length;
	}

	/** A little too large before it has its size. */
	private static double grown(double part) {
		double p = Math.clamp(part, 0, 1) - 1;
		return Math.max(0.01, 1 + 2.7 * p * p * p + 1.7 * p * p);
	}

	private static void totem(GuiGraphicsExtractor graphics, double t) {
		double left = 1 - Math.clamp(t / FACES, 0, 1);
		// Fast at first, and it ends with its face to the front.
		double angle = 2 * Math.PI * TURNS * left * left;
		double hop = Math.clamp((t - HOPS) / (BURSTS - HOPS), 0, 1);
		double up = Math.sin(Math.PI * Math.min(1, hop * 1.4)) * 3;
		// Wide as it lands and swells, tall in the air.
		double stretch = up / 3 * 0.12 - (hop > 0.7 ? (hop - 0.7) * 0.5 : 0);
		double swell = hop > 0.7 ? 1 + (hop - 0.7) : 1;
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(0, (float) -up);
		pose.scale((float) (swell * (1 - stretch)), (float) (swell * (1 + stretch)));
		double side = Math.sin(angle);
		// Several thin ones behind each other look as thick as an item in the hand.
		int layers = Math.abs(side) < 0.05 ? 0 : 6;
		for (int i = 0; i < layers; i++) {
			layer(graphics, Math.cos(angle), side * (0.75 - i * 1.5 / layers), 0xFF8E8A6A);
		}
		int light = 255 - (int) (70 * Math.abs(side));
		layer(graphics, Math.cos(angle), -side * 0.75, 0xFF000000 | light << 16 | light << 8 | light);
		pose.popMatrix();
	}

	private static void layer(GuiGraphicsExtractor graphics, double turned, double x, int color) {
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate((float) x, 0);
		pose.scale((float) Math.max(0.04, Math.abs(turned)), 1);
		graphics.blit(RenderPipelines.GUI_TEXTURED, TOTEM, -SIZE / 2, -SIZE / 2, 0, 0, SIZE, SIZE, SIZE, SIZE, color);
		pose.popMatrix();
	}

	/** Of light, slowly turning, one gold and one green. */
	private static void rays(GuiGraphicsExtractor graphics, double t) {
		double shown = PlayerInfo.smooth((t - OUT * 0.7) / 8) * PlayerInfo.smooth((BURSTS + 6 - t) / 6);
		if (shown <= 0) {
			return;
		}
		var pose = graphics.pose();
		for (int i = 0; i < RAYS; i++) {
			pose.pushMatrix();
			pose.rotate((float) (2 * Math.PI * i / RAYS + t * 0.035));
			int color = i % 2 == 0 ? 0xF6D94A : 0x7BD13E;
			// In steps, wider and fainter to the outside.
			for (int step = 0; step < 6; step++) {
				int far = 3 + step * 2;
				int half = 1 + step / 3;
				graphics.fill(far, -half, far + 2, half, PlayerInfo.argb(shown * 0.42 * (1 - step / 6.0), color));
			}
			pose.popMatrix();
		}
	}

	/** All that is left of it. */
	private static void pieces(GuiGraphicsExtractor graphics, double t) {
		double alpha = 1 - PlayerInfo.smooth((t - 6) / (END - BURSTS - 6));
		if (alpha < 0.02) {
			return;
		}
		var random = new Random(7);
		var pose = graphics.pose();
		for (int v = 0; v < SIZE; v += PIECE) {
			for (int u = 0; u < SIZE; u += PIECE) {
				double x = u + PIECE / 2.0 - SIZE / 2.0;
				double y = v + PIECE / 2.0 - SIZE / 2.0;
				double speed = 0.10 + random.nextDouble() * 0.12;
				pose.pushMatrix();
				pose.translate((float) (x * (1.3 + speed * t)), (float) (y * (1.3 + speed * t) - 0.25 * t + 0.035 * t * t));
				pose.rotate((float) ((random.nextDouble() - 0.5) * 0.4 * t));
				graphics.blit(RenderPipelines.GUI_TEXTURED, TOTEM, -PIECE / 2, -PIECE / 2, u, v, PIECE, PIECE, SIZE, SIZE, PlayerInfo.argb(alpha, 0xFFFFFF));
				pose.popMatrix();
			}
		}
	}

	/** In the colours of the particles around the player. */
	private static void sparks(GuiGraphicsExtractor graphics, double t, int seed) {
		if (t <= 0) {
			return;
		}
		var random = new Random(seed);
		var pose = graphics.pose();
		for (int i = 0; i < SPARKS; i++) {
			double way = random.nextDouble() * 2 * Math.PI;
			double speed = 0.5 + random.nextDouble() * 0.8;
			double life = 10 + random.nextDouble() * 10;
			int color = COLORS[random.nextInt(COLORS.length)];
			if (t >= life) {
				continue;
			}
			// Slower and slower, and falling.
			double far = 4 + speed * 9 * (1 - Math.exp(-t / 5));
			pose.pushMatrix();
			pose.translate((float) (Math.cos(way) * far), (float) (Math.sin(way) * far + 0.02 * t * t));
			pose.scale((float) (0.5 * (1 - t / life) + 0.15));
			graphics.fill(-1, -1, 1, 1, color);
			pose.popMatrix();
		}
	}
}
