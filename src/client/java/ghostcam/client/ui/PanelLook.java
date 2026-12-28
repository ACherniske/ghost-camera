package ghostcam.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** How the panel of an open menu is drawn; named like the settings. Everything is measured from its top left corner. */
enum PanelLook {
	/** Torn paper with lines in ink. */
	PARCHMENT(true, 0xFF3A2618, 0xFF6B4A2E, false, 0x503A2618, 0xFF3A2618, 0xFF2E681C, 0xFFA02A18, 0x78FFFFFF, 0xFFAA3424, 8) {
		private static final int FILL = 0x32785832;
		private static final int LINE = 0xC83A2618;

		@Override
		void panel(GuiGraphicsExtractor graphics, int width, int height, int titleWidth, int accent) {
			// The paper is 8 wider on every side, and its shadow 4 more.
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite("parchment"), -8, -8, width + 20, height + 20);
			int color = 0xFF000000 | (accent >> 16 & 0xFF) * 3 / 4 << 16 | (accent >> 8 & 0xFF) * 3 / 4 << 8 | (accent & 0xFF) * 3 / 4;
			// As long as the title, whose last pixel is a gap.
			for (int x = 0; x < titleWidth - 1; x += 3) {
				int y = 16 + x / 3 % 2;
				graphics.fill(8 + x, y, 8 + Math.min(x + 3, titleWidth - 1), y + 1, color);
			}
		}

		@Override
		void slot(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
			// Without the corners, as if drawn by hand.
			graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, FILL);
			graphics.fill(x + 1, y, x + width - 1, y + 1, LINE);
			graphics.fill(x + 1, y + height - 1, x + width - 1, y + height, LINE);
			graphics.fill(x, y + 1, x + 1, y + height - 1, LINE);
			graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, LINE);
		}

		@Override
		void book(GuiGraphicsExtractor graphics) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite("book"), 0, 0, BOOK_WIDTH, BOOK_HEIGHT);
		}
	},
	/** Like Minecraft's own windows. */
	INVENTORY(false, 0xFF404040, 0xFF5A5A5A, false, 0xFF8B8B8B, 0xFFFFFFFF, 0xFF80FF20, 0xFFFF6060, 0xFFFFFFFF, 0xFFFFFFFF, 4) {
		@Override
		void panel(GuiGraphicsExtractor graphics, int width, int height, int titleWidth, int accent) {
			int left = -4;
			int top = -4;
			int right = width + 4;
			int bottom = height + 4;
			graphics.fill(left + 2, top, right - 2, bottom, BLACK);
			graphics.fill(left + 1, top + 1, right - 1, bottom - 1, BLACK);
			graphics.fill(left, top + 2, right, bottom - 2, BLACK);
			graphics.fill(left + 1, top + 2, right - 1, bottom - 2, 0xFFC6C6C6);
			graphics.fill(left + 2, top + 1, right - 2, bottom - 1, 0xFFC6C6C6);
			graphics.fill(left + 2, top + 1, right - 3, top + 3, 0xFFFFFFFF);
			graphics.fill(left + 1, top + 2, left + 3, bottom - 3, 0xFFFFFFFF);
			graphics.fill(left + 3, bottom - 3, right - 2, bottom - 1, 0xFF555555);
			graphics.fill(right - 3, top + 3, right - 1, bottom - 2, 0xFF555555);
		}

		@Override
		void slot(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
			graphics.fill(x, y, x + width, y + height, 0xFF8B8B8B);
			graphics.fill(x, y, x + width - 1, y + 1, 0xFF373737);
			graphics.fill(x, y, x + 1, y + height - 1, 0xFF373737);
			graphics.fill(x + 1, y + height - 1, x + width, y + height, 0xFFFFFFFF);
			graphics.fill(x + width - 1, y + 1, x + width, y + height, 0xFFFFFFFF);
		}

		@Override
		void book(GuiGraphicsExtractor graphics) {
			graphics.blit(RenderPipelines.GUI_TEXTURED, BOOK, 0, 0, 20, 1, BOOK_WIDTH, BOOK_HEIGHT, 256, 256);
		}

		@Override
		int dark() {
			return PARCHMENT.bad;
		}
	},
	/** Dark glass. */
	SIMPLE(false, 0xFFFFFFFF, 0xFFB8BCC4, true, 0x46FFFFFF, 0xFFFFFFFF, 0xFF80FF20, 0xFFFF6060, 0xFFFFFFFF, 0xFFFFFFFF, 2) {
		@Override
		void panel(GuiGraphicsExtractor graphics, int width, int height, int titleWidth, int accent) {
			graphics.fill(-2, -2, width + 2, height + 2, 0xCD101014);
			graphics.fill(-2, -2, width + 2, 0, 0xFF000000 | accent);
		}

		@Override
		void slot(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
			graphics.fill(x, y, x + width - 1, y + height - 1, 0x26FFFFFF);
		}

		/** Its cover, the pages beneath the open one, and the fold. */
		@Override
		void book(GuiGraphicsExtractor graphics) {
			graphics.fill(0, 0, BOOK_WIDTH, BOOK_HEIGHT, 0xFFD6B270);
			graphics.fill(1, 1, BOOK_WIDTH - 1, BOOK_HEIGHT - 1, 0xF0101014);
			for (int i = 0; i < 3; i++) {
				int edge = BOOK_WIDTH - 4 - 2 * i;
				graphics.fill(edge, 4 + i, edge + 1, BOOK_HEIGHT - 4 - i, 0x60FFFFFF);
				graphics.fill(8, BOOK_HEIGHT - 4 - 2 * i, edge, BOOK_HEIGHT - 3 - 2 * i, 0x60FFFFFF);
			}
			graphics.fill(1, 1, 7, BOOK_HEIGHT - 1, 0xFF7A5C30);
			graphics.fillGradient(7, 1, 12, BOOK_HEIGHT - 1, 0x50000000, 0x50000000);
			for (int y = 8; y < BOOK_HEIGHT - 10; y += 12) {
				graphics.fill(3, y, 5, y + 6, 0xFFD6B270);
			}
		}

		@Override
		int inset(int size) {
			return (size - 17) / 2;
		}
	};

	private static final int BLACK = 0xFF000000;
	/** Every open book is as big as Minecraft's, with the page in the same place. */
	static final int BOOK_WIDTH = 146;
	static final int BOOK_HEIGHT = 180;
	private static final Identifier BOOK = Identifier.withDefaultNamespace("textures/gui/book.png");

	/** Whether the slots have air around the items. */
	final boolean roomy;
	final int ink;
	/** For what is less important. */
	final int soft;
	/** Whether texts have a shadow. */
	final boolean shadow;
	/** An arrow before anything is done, and after. */
	final int pale;
	final int full;
	final int good;
	final int bad;
	/** With which color the outlines of missing armor are tinted. */
	final int hint;
	/** Around the slot in hand. */
	private final int hand;
	/** How far it reaches over its edges. */
	final int border;

	PanelLook(boolean roomy, int ink, int soft, boolean shadow, int pale, int full, int good, int bad, int hint, int hand, int border) {
		this.roomy = roomy;
		this.ink = ink;
		this.soft = soft;
		this.shadow = shadow;
		this.pale = pale;
		this.full = full;
		this.good = good;
		this.bad = bad;
		this.hint = hint;
		this.hand = hand;
		this.border = border;
	}

	abstract void panel(GuiGraphicsExtractor graphics, int width, int height, int titleWidth, int accent);

	/** An open book without words. */
	abstract void book(GuiGraphicsExtractor graphics);

	/** Red that can be read on the panel itself, not only in a dark box. */
	int dark() {
		return bad;
	}

	/** Also for what is wider than a slot. */
	abstract void slot(GuiGraphicsExtractor graphics, int x, int y, int width, int height);

	/** Around a slot, over its line and its neighbors. */
	void selected(GuiGraphicsExtractor graphics, int x, int y, int size) {
		int end = size + 1 - (this == SIMPLE ? 1 : 0);
		graphics.fill(x - 1, y - 1, x + end, y + 1, hand);
		graphics.fill(x - 1, y + end - 2, x + end, y + end, hand);
		graphics.fill(x - 1, y + 1, x + 1, y + end - 2, hand);
		graphics.fill(x + end - 2, y + 1, x + end, y + end - 2, hand);
	}

	/** Where the item begins in a slot of this size. */
	int inset(int size) {
		return (size - 16) / 2;
	}

	static Identifier sprite(String name) {
		return Identifier.fromNamespaceAndPath("ghostcam", "panel/" + name);
	}
}
