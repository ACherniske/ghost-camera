package ghostcam.client.ui;

import ghostcam.client.camera.SettingsFile;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Effects;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.net.TargetInfoPayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** Hearts, food, air and effects of the followed player: each only while it matters. */
final class Vitals {
	private static final int TICKS = 20;
	/** How long food stays after a meal, and the time of an effect after it has begun. */
	private static final int FOOD_TICKS = 3 * TICKS;
	private static final int CLOCK_TICKS = 4 * TICKS;
	/** The time is there again for the last seconds. */
	private static final int LAST_TICKS = 10 * TICKS;
	/** A beacon renews its effects all the time by less than this. */
	private static final int RENEWED = 8 * TICKS;
	private static final int FADE = 8;
	/** Hearts stay below this part of the health. */
	private static final double LOW = 0.35;
	/** With so much food or less nobody can sprint. */
	private static final int HUNGRY = 6;
	/** More hearts than this are shown as one and a number, or they would cover the picture. */
	private static final int MOST_HEARTS = 20;
	/** Ten hearts; an effect with its time is less. */
	static final int ROW_WIDTH = 81;
	private static final int WHITE = 0xFFFFFF;

	private static final class Shown {
		private int age;
		private int clock;
		private int in;
		private int amplifier;
		private int left;
	}

	private final Map<Holder<MobEffect>, Shown> effects = new HashMap<>();
	private @Nullable TargetInfoPayload info;
	private float health;
	private int food = -1;
	private int heartsTicks;
	private int foodTicks;
	private int heartsIn;
	private int foodIn;
	private int airIn;

	/** Somebody else, or nobody. */
	void reset(float health) {
		this.health = health;
		effects.clear();
		info = null;
		food = -1;
		heartsTicks = foodTicks = heartsIn = foodIn = airIn = 0;
	}

	/** Once per game tick. */
	void tick(Player player, @Nullable TargetInfoPayload info) {
		this.info = info;
		var wanted = SettingsFile.get().settings();
		boolean always = wanted.heartsSeconds() == ClientSettings.ALWAYS;
		heartsTicks--;
		foodTicks--;
		if (player.getHealth() != health || low(player)) {
			heartsTicks = (int) (wanted.heartsSeconds() * TICKS);
		}
		health = player.getHealth();
		if (info != null) {
			if (food >= 0 && info.food() > food) {
				foodTicks = FOOD_TICKS;
			}
			food = info.food();
			if (food <= HUNGRY || player.isUsingItem() && player.getUseItem().has(DataComponents.FOOD)) {
				foodTicks = Math.max(foodTicks, FADE);
			}
		}
		heartsIn = step(heartsIn, wanted.on(Toggle.HEARTS) && (always || heartsTicks > 0));
		foodIn = step(foodIn, wanted.on(Toggle.AIR_AND_HUNGER) && (always && info != null || foodTicks > 0));
		airIn = step(airIn, wanted.on(Toggle.AIR_AND_HUNGER) && shortOfAir(player));
		List<MobEffectInstance> now = info == null || wanted.effects() == Effects.OFF ? List.of() : info.effects();
		effects.keySet().removeIf(e -> now.stream().noneMatch(n -> n.is(e)));
		for (MobEffectInstance effect : now) {
			var shown = effects.computeIfAbsent(effect.getEffect(), e -> new Shown());
			if (effect.getAmplifier() != shown.amplifier || effect.getDuration() > shown.left + RENEWED) {
				shown.age = 0;
			}
			shown.amplifier = effect.getAmplifier();
			shown.left = effect.getDuration();
			shown.age++;
			shown.clock = step(shown.clock, !effect.isInfiniteDuration() && (shown.age < CLOCK_TICKS || shown.left < LAST_TICKS));
			boolean matters = shown.age < CLOCK_TICKS || !effect.isInfiniteDuration() && shown.left < LAST_TICKS;
			shown.in = wanted.effects() == Effects.ALWAYS ? FADE : step(shown.in, matters);
		}
	}

	private static int step(int in, boolean wanted) {
		return Math.clamp(in + (wanted ? 1 : -1), 0, FADE);
	}

	static boolean low(Player player) {
		return player.getHealth() < player.getMaxHealth() * LOW;
	}

	private static boolean shortOfAir(Player player) {
		return player.isAlive() && player.getAirSupply() < player.getMaxAirSupply();
	}

	private boolean has(Holder<MobEffect> effect) {
		return info != null && info.effects().stream().anyMatch(e -> e.is(effect));
	}

	boolean nothing() {
		return heartsIn + foodIn + airIn == 0 && effects.values().stream().allMatch(e -> e.in == 0);
	}

	/** From the top down, beside the player: from {@code edge} to the right, or to the left. */
	void extract(GuiGraphicsExtractor graphics, Player player, int edge, int top, boolean right, double alpha) {
		int x = right ? edge : edge - ROW_WIDTH;
		double y = top;
		if (heartsIn > 0) {
			y += (3 + 10 * hearts(graphics, player, x, top, 1, part(heartsIn) * alpha)) * part(heartsIn);
		}
		if (foodIn > 0) {
			food(graphics, x, (int) y, 1, part(foodIn) * alpha);
			y += 12 * part(foodIn);
		}
		if (airIn > 0) {
			air(graphics, player, x, (int) y, 1, part(airIn) * alpha);
			y += 12 * part(airIn);
		}
		if (info == null) {
			return;
		}
		var font = Minecraft.getInstance().font;
		for (MobEffectInstance effect : info.effects()) {
			var shown = effects.get(effect.getEffect());
			if (shown == null || shown.in == 0) {
				continue;
			}
			// Small as long as there is no more to say than that it lasts.
			double clock = part(shown.clock);
			double there = part(shown.in);
			int size = 9 + (int) Math.round(3 * clock);
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, Hud.getMobEffectSprite(effect.getEffect()), right ? edge : edge - size, (int) y, size, size, white((0.75 + 0.25 * clock) * there * alpha));
			if (clock * there * alpha > 0.05) {
				String time = time(effect.getDuration());
				graphics.text(font, time, right ? edge + 15 : edge - 15 - font.width(time), (int) y + 2, white(clock * there * alpha));
			}
			y += (size + 2) * there;
		}
	}

	private static double part(int in) {
		return in / (double) FADE;
	}

	private static int white(double alpha) {
		return (int) Math.round(alpha * 255) << 24 | WHITE;
	}

	/** Minutes and seconds. */
	static String time(int ticks) {
		int seconds = ticks / TICKS;
		return "%d:%02d".formatted(seconds / 60, seconds % 60);
	}

	private static Identifier hud(String name) {
		return Identifier.withDefaultNamespace("hud/" + name);
	}

	private static void icon(GuiGraphicsExtractor graphics, String name, int x, int y, double alpha) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hud(name), x, y, 9, 9, white(alpha));
	}

	/** To the right from {@code x}, or to the left if {@code way} is -1. */
	void food(GuiGraphicsExtractor graphics, int x, int y, int way, double alpha) {
		String hungry = has(MobEffects.HUNGER) ? "_hunger" : "";
		int points = info == null ? 0 : info.food();
		for (int i = 0; i < 10; i++) {
			icon(graphics, "food_empty" + hungry, x + way * i * 8, y, alpha);
			if (points > 2 * i) {
				icon(graphics, (points == 2 * i + 1 ? "food_half" : "food_full") + hungry, x + way * i * 8, y, alpha);
			}
		}
	}

	private static void air(GuiGraphicsExtractor graphics, Player player, int x, int y, int way, double alpha) {
		// As Minecraft counts: the last bubble is gone a little before the air is.
		int bubbles = (int) Math.ceil((player.getAirSupply() - 2) * 10.0 / player.getMaxAirSupply());
		for (int i = 0; i < 10; i++) {
			icon(graphics, i < bubbles ? "air" : "air_empty", x + way * i * 8, y, alpha);
		}
	}

	/** Above the food in first person, if there is any need. */
	void ownAir(GuiGraphicsExtractor graphics, Player player, int right, int y) {
		if (airIn > 0) {
			air(graphics, player, right, y, -1, part(airIn));
		}
	}

	/** The first row is at {@code y}, the next one below it, or above it if {@code down} is -1. Returns the number of rows. */
	int hearts(GuiGraphicsExtractor graphics, Player player, int x, int y, int down, double alpha) {
		int now = (int) Math.ceil(player.getHealth());
		int most = (int) Math.ceil(player.getMaxHealth());
		int golden = (int) Math.ceil(player.getAbsorptionAmount());
		String kind = has(MobEffects.POISON) ? "poisoned_" : has(MobEffects.WITHER) ? "withered_" : player.isFullyFrozen() ? "frozen_" : "";
		boolean blink = player.hurtTime > 0 && player.hurtTime / 3 % 2 == 1;
		int normal = (most + 1) / 2;
		int all = normal + (golden + 1) / 2;
		if (all > MOST_HEARTS) {
			icon(graphics, blink ? "heart/container_blinking" : "heart/container", x, y, alpha);
			icon(graphics, "heart/" + kind + "full", x, y, alpha);
			graphics.text(Minecraft.getInstance().font, String.valueOf((now + golden + 1) / 2), x + 12, y + 1, white(alpha));
			return 1;
		}
		for (int i = 0; i < all; i++) {
			int left = x + i % 10 * 8;
			int top = y + down * (i / 10) * 10;
			icon(graphics, blink ? "heart/container_blinking" : "heart/container", left, top, alpha);
			int points = i < normal ? now - 2 * i : golden - 2 * (i - normal);
			if (points > 0) {
				icon(graphics, "heart/" + (i < normal ? kind : "absorbing_") + (points == 1 ? "half" : "full"), left, top, alpha);
			}
		}
		return (all + 9) / 10;
	}
}
