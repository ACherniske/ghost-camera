package ghostcam.client.ui;

import ghostcam.core.camera.ClientSettings.SignWood;
import ghostcam.core.run.RunClock;
import ghostcam.core.run.RunText;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** How the clock of a run is drawn; named like the settings. Everything is measured from the middle of its upper edge. */
enum TimerFace {
	/** A sign on two chains, which swings when something happens. */
	SIGN(24, 0) {
		private static final int CHAIN = 9;
		private static final int EDGE = 8;
		private static final int BOARD = 15;
		private static final int PLANKS = 16;
		/** They have dark ink, as on Minecraft's signs. */
		private static final Set<SignWood> LIGHT = EnumSet.of(SignWood.BIRCH, SignWood.CHERRY, SignWood.PALE_OAK);
		/** Neither dark nor light ink is easy to read on these as they are. */
		private static final Map<SignWood, Integer> DARKENED = Map.of(SignWood.OAK, 0xFFB89973, SignWood.SPRUCE, 0xFFD1B899, SignWood.JUNGLE, 0xFFB39E80);
		/** It makes the lines between the planks of cherry faint. */
		private static final int PALE = 0x6EFFF0F0;

		@Override
		void draw(GuiGraphicsExtractor graphics, Now now) {
			int width = now.width() + 2 * EDGE;
			int left = -width / 2;
			graphics.pose().rotate((float) (0.16 * Math.exp(-now.since / 14) * Math.sin(now.since * 0.45)));
			for (int x : new int[] {left + 5, left + width - 8}) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, PanelLook.sprite("chain"), x, 0, 3, CHAIN);
			}
			var planks = Identifier.withDefaultNamespace("textures/block/" + now.wood.name().toLowerCase(Locale.ROOT) + "_planks.png");
			// The planks stay where they are when the board gets longer.
			for (int x = left, part; x < left + width; x += part) {
				int from = Math.floorMod(x, PLANKS);
				part = Math.min(PLANKS - from, left + width - x);
				graphics.blit(RenderPipelines.GUI_TEXTURED, planks, x, CHAIN, from, 0, part, BOARD, PLANKS, PLANKS, DARKENED.getOrDefault(now.wood, -1));
			}
			if (now.wood == SignWood.CHERRY) {
				graphics.fill(left, CHAIN, left + width, CHAIN + BOARD, PALE);
			}
			graphics.outline(left, CHAIN, width, BOARD, 0x90000000);
			boolean light = LIGHT.contains(now.wood);
			graphics.text(Minecraft.getInstance().font, now.text(), -now.textWidth() / 2, CHAIN + 4, light ? now.pick(0xFF1C1410, 0xFF5A3000, 0xFF9A0E0E) : now.pick(0xFFFFFFFF, 0xFFFFD84A, 0xFFFFA698), !light);
		}
	},
	/** Big, with a dark line around. */
	NUMBERS(18, 4) {
		private static final int LINE = 0xFF101014;

		@Override
		void draw(GuiGraphicsExtractor graphics, Now now) {
			var pose = graphics.pose();
			now.jump(graphics, 9);
			pose.pushMatrix();
			pose.translate(-now.width(), 1);
			pose.scale(2);
			var font = Minecraft.getInstance().font;
			for (int x = -1; x <= 1; x++) {
				for (int y = -1; y <= 1; y++) {
					if (x != 0 || y != 0) {
						pose.pushMatrix();
						pose.translate(x / 2f, y / 2f);
						graphics.text(font, now.text(), 0, 0, LINE, false);
						pose.popMatrix();
					}
				}
			}
			graphics.text(font, now.text(), 0, 0, now.color(), false);
			pose.popMatrix();
		}
	},
	/** Minecraft's own, which goes around once a minute. */
	CLOCK(16, 4) {
		private static final int PICTURES = 64;

		@Override
		void draw(GuiGraphicsExtractor graphics, Now now) {
			now.jump(graphics, 8);
			int left = -(now.width() + 19) / 2;
			var picture = Identifier.withDefaultNamespace("textures/item/clock_%02d.png".formatted((int) (now.minute() * PICTURES)));
			graphics.blit(RenderPipelines.GUI_TEXTURED, picture, left, 0, 0, 0, 16, 16, 16, 16);
			graphics.text(Minecraft.getInstance().font, now.text(), left + 19, 4, now.color(), true);
		}
	},
	/** Like Minecraft's, but shorter. */
	BOSS_BAR(15, 3) {
		private static final int WIDTH = 100;
		private static final int WHOLE = 182;

		@Override
		void draw(GuiGraphicsExtractor graphics, Now now) {
			now.jump(graphics, 7);
			graphics.text(Minecraft.getInstance().font, now.text(), -now.width() / 2, 0, now.color(), true);
			String kind = now.running() ? "white" : now.state == RunClock.State.FINISHED ? "yellow" : "red";
			bar(graphics, "boss_bar/" + kind + "_background", WIDTH);
			bar(graphics, "boss_bar/" + kind + "_progress", now.running() ? (int) (now.minute() * WIDTH) : WIDTH);
		}

		/** Its left half and then its right half, as both have an end. */
		private static void bar(GuiGraphicsExtractor graphics, String name, int length) {
			var sprite = Identifier.withDefaultNamespace(name);
			int first = Math.min(length, WIDTH / 2);
			if (first > 0) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, WHOLE, 5, 0, 0, -WIDTH / 2, 10, first, 5);
			}
			if (length > first) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, WHOLE, 5, WHOLE - WIDTH / 2, 0, 0, 10, length - first, 5);
			}
		}
	},
	/** Every digit is on a plate that turns over. */
	COUNTER(20, 3) {
		private static final int PLATE = 14;
		private static final int DOT = 4;
		private static final int TURNS = 5;

		@Override
		void draw(GuiGraphicsExtractor graphics, Now now) {
			now.jump(graphics, 10);
			String text = now.text();
			String shorter = RunText.shorter(now.state, now.ticks);
			int more = text.length() - shorter.length();
			// What was there before this second.
			String before = now.running() && now.ticks >= 20 ? " ".repeat(text.length()) + RunText.time(now.ticks - 20) : text;
			before = before.substring(before.length() - text.length());
			double turned = now.running() ? (now.ticks % 20 + now.partialTick) / TURNS : 1;
			// A run gets longer in front, and its result at the end.
			double[] open = new double[text.length()];
			double width = 1;
			for (int i = 0; i < open.length; i++) {
				boolean added = now.running() ? i < more : i >= shorter.length();
				open[i] = added ? now.grown() : 1;
				width += open[i] * ((Character.isDigit(text.charAt(i)) ? PLATE : DOT) + 1);
			}
			int left = (int) -Math.round(width / 2);
			graphics.fill(left, 0, left + (int) Math.round(width), 20, 0xC8000000);
			double x = left + 1;
			for (int i = 0; i < open.length; i++) {
				String digit = text.substring(i, i + 1);
				boolean plate = Character.isDigit(text.charAt(i));
				if (open[i] > 0) {
					boolean turns = open[i] == 1 && turned < 1 && before.charAt(i) != text.charAt(i);
					var pose = graphics.pose();
					pose.pushMatrix();
					pose.translate(Math.round(x), 10);
					pose.scale((float) open[i], (float) Math.max(0.05, turns ? Math.abs(1 - 2 * turned) : open[i]));
					if (plate) {
						plate(graphics, turns && turned < 0.5 ? before.substring(i, i + 1) : digit, now.color());
					} else {
						graphics.text(Minecraft.getInstance().font, digit, 1, -4, now.color(), true);
					}
					pose.popMatrix();
				}
				x += open[i] * ((plate ? PLATE : DOT) + 1);
			}
		}

		private static void plate(GuiGraphicsExtractor graphics, String digit, int color) {
			graphics.fill(0, -9, PLATE, 9, 0xFF8C8C92);
			graphics.fill(1, -8, PLATE, 9, 0xFF242428);
			graphics.fill(1, -8, PLATE - 1, 8, 0xFF46464A);
			graphics.fill(1, 0, PLATE - 1, 1, 0xFF2C2C30);
			graphics.text(Minecraft.getInstance().font, digit, 4, -4, color, true);
		}
	},
	/** Numbers that glow on a ragged patch of it. */
	SCULK(17, 4) {
		private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/block/sculk.png");
		private static final int EDGE = 10;
		private static final int PICTURES = 4;
		private static final int PICTURE_TICKS = 20;
		/** How far each two columns are from the upper and the lower edge. */
		private static final int[] ABOVE = {1, 0, 0, 1, 0, 2, 0, 1, 1, 0, 0};
		private static final int[] BELOW = {0, 1, 0, 0, 2, 0, 1, 0, 1, 0, 1, 0, 0};
		private static final int[] ENDS = {5, 3};

		@Override
		void draw(GuiGraphicsExtractor graphics, Now now) {
			now.jump(graphics, 8);
			int width = now.width() + 2 * EDGE;
			int left = -width / 2;
			int text = -now.textWidth() / 2;
			int picture = now.ticks / PICTURE_TICKS % PICTURES * 16;
			for (int i = 0; i < width; i++) {
				int x = left + i;
				int fromEnd = Math.min(i, width - 1 - i) / 2;
				int off = fromEnd < ENDS.length ? ENDS[fromEnd] : 0;
				int top = Math.max(off, ABOVE[Math.floorMod(x >> 1, ABOVE.length)]);
				int bottom = 16 - Math.max(off, BELOW[Math.floorMod(x >> 1, BELOW.length)]);
				graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x, top, Math.floorMod(x, 16), picture + top, 1, bottom - top, 16, 64);
			}
			graphics.fill(left + 6, 3, left + width - 6, 13, 0xD7051014);
			int color = now.running() ? 0xFF40E8E2 : now.color();
			int glow = 0x50000000 | color & 0xFFFFFF;
			for (int[] side : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
				graphics.text(Minecraft.getInstance().font, now.text(), text + side[0], 4 + side[1], glow, false);
			}
			graphics.text(Minecraft.getInstance().font, now.text(), text, 4, color, false);
		}
	};

	private static final int JUMP = 10;

	final int height;
	/** From what is above it. */
	final int margin;

	TimerFace(int height, int margin) {
		this.height = height;
		this.margin = margin;
	}

	/** @param since ticks since it started or stopped */
	record Now(RunClock.State state, int ticks, double since, float partialTick, SignWood wood) {
		boolean running() {
			return state == RunClock.State.RUNNING;
		}

		String text() {
			return RunText.of(state, ticks);
		}

		double grown() {
			return RunText.grown(state, running() ? ticks + partialTick : ticks, since);
		}

		/** What there is room for: it gets longer little by little, and does not change with every second. */
		int width() {
			int before = width(RunText.shorter(state, ticks));
			return (int) Math.round(before + (textWidth() - before) * grown());
		}

		int textWidth() {
			return width(text());
		}

		private static int width(String text) {
			return Minecraft.getInstance().font.width(text.replaceAll("\\d", "0"));
		}

		int color() {
			return pick(0xFFFFFFFF, 0xFFFFD84A, 0xFFFF6A5A);
		}

		int pick(int running, int finished, int died) {
			return running() ? running : state == RunClock.State.FINISHED ? finished : died;
		}

		/** How much of this minute is over. */
		double minute() {
			return ticks % 1200 / 1200.0;
		}

		/** It is bigger for a moment when it stops. */
		void jump(GuiGraphicsExtractor graphics, int middle) {
			double left = running() ? 0 : Math.max(0, 1 - since / JUMP);
			graphics.pose().translate(0, middle);
			graphics.pose().scale((float) (1 + 0.35 * left * left));
			graphics.pose().translate(0, -middle);
		}
	}

	/** Changes the pose. */
	abstract void draw(GuiGraphicsExtractor graphics, Now now);
}
