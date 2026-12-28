package ghostcam.client.ui;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.target.TargetHands;
import ghostcam.client.target.Targets;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.camera.Projection;
import ghostcam.core.director.Alarm;
import ghostcam.core.geom.Pos;
import ghostcam.net.TargetInfoPayload;
import ghostcam.net.TargetNewsPayload;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the audience should know about the followed player, shown only while it matters: hearts when hurt, effects, an open
 * chest, workstation or inventory, and in first person the hotbar. Hearts come from Minecraft; the rest only from a server with this mod.
 */
public final class PlayerInfo {
	private static final PlayerInfo INSTANCE = new PlayerInfo();
	private static final int TICKS = 20;
	/** How long hearts stay after the last change, and a caption. */
	private static final int HEARTS_TICKS = 4 * TICKS;
	private static final int CAPTION_TICKS = 3 * TICKS;
	private static final int CAPTION_TOP = 40;
	/** In how many ticks something fades or slides in and out. */
	private static final int FADE = 8;
	/** Hearts stay below this part of the health. */
	private static final double LOW = 0.35;

	/** More hearts than this are shown as one and a number, or they would cover the picture. */
	private static final int MOST_HEARTS = 20;

	/** Whose head is further right than this would be behind a panel at the right. */
	private static final double RIGHT = 0.1;

	/** Ten hearts, and an effect with its time. */
	private static final int HEARTS_WIDTH = 81;
	private static final int EFFECT_WIDTH = 40;
	private static final Identifier MAP_BACKGROUND = Identifier.withDefaultNamespace("textures/map/map_background.png");
	/** A map with the paper around it. */
	private static final int MAP_PAPER = 142;
	private static final int MAP_EDGE = 7;
	private static final int MAP_MARGIN = 6;
	/** Of the picture. */
	private static final float MAP_HEIGHT = 0.36f;

	private static final int WHITE = 0xFFFFFF;
	private static final int RED = 0xB01010;

	private @Nullable TargetInfoPayload info;
	private @Nullable UUID shownFor;
	private float health;
	private int heartsTicks;
	/** The last open container, kept while it slides out. */
	private TargetInfoPayload.@Nullable OpenContainer container;
	private int containerIn;
	/** Whether it is at the left, for as long as it is open and the shot lasts; null until it is drawn. */
	private @Nullable Boolean containerLeft;
	private int mapIn;
	private final MapRenderState map = new MapRenderState();
	private @Nullable Component caption;
	private int captionTicks;
	private boolean saysName;
	/** Who the director has said it films. */
	private @Nullable UUID named;
	private double tint;
	private int tintColor;
	private final Alarm alarm = new Alarm();
	private double red;

	private PlayerInfo() {
	}

	public static PlayerInfo get() {
		return INSTANCE;
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(TargetInfoPayload.TYPE, (payload, context) -> INSTANCE.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(TargetNewsPayload.TYPE, (payload, context) -> INSTANCE.say(payload.text()));
	}

	private void receive(TargetInfoPayload next) {
		if (info != null && info.entityId() == next.entityId()) {
			for (ItemStack stack : next.hotbar()) {
				if (rare(stack) && info.hotbar().stream().noneMatch(s -> ItemStack.isSameItem(s, stack))) {
					player().ifPresent(p -> say(Component.translatable("ghostcam.info.found", p.getDisplayName(), stack.getHoverName())));
				}
			}
		}
		info = next;
	}

	private static boolean rare(ItemStack stack) {
		return !stack.isEmpty() && stack.getRarity().compareTo(Rarity.RARE) >= 0;
	}

	/** The director cuts: the name belongs to the shot before, and the player may be elsewhere in the picture. */
	public void cut() {
		containerLeft = null;
		if (saysName) {
			captionTicks = 0;
		}
	}

	/** What the caption says now. */
	public Optional<Component> caption() {
		return captionTicks > 0 ? Optional.ofNullable(caption) : Optional.empty();
	}

	private void say(Component text) {
		caption = text;
		saysName = false;
		captionTicks = CAPTION_TICKS;
	}

	/** The followed player, if any. */
	private static Optional<Player> player() {
		CameraRig rig = CameraRig.get();
		Entity entity = rig.active() && !rig.targetLost() ? AutoDirector.get().subject().or(rig::target).orElse(null) : null;
		return entity instanceof Player player && Targets.canFollow(player) ? Optional.of(player) : Optional.empty();
	}

	/** Once per game tick. */
	public void tick() {
		heartsTicks--;
		captionTicks--;
		Player player = player().orElse(null);
		if (player == null) {
			info = null;
			shownFor = null;
			heartsTicks = 0;
			captionTicks = 0;
			containerIn = mapIn = 0;
			tint = red = 0;
			alarm.reset();
			return;
		}
		if (!player.getUUID().equals(shownFor)) {
			shownFor = player.getUUID();
			health = player.getHealth();
			alarm.reset();
			heartsTicks = 0;
			containerIn = mapIn = 0;
		}
		if (!AutoDirector.get().on()) {
			named = null;
		} else if (!player.getUUID().equals(named)) {
			// Once, and not again when they come back from the dead.
			named = player.getUUID();
			say(player.getDisplayName());
			saysName = true;
		}
		if (saysName && CameraRig.get().mode() == FollowMode.FIRST_PERSON) {
			// Nobody has their own name before their eyes.
			captionTicks = 0;
		}
		if (info != null && info.entityId() != player.getId()) {
			info = null;
		}
		if (player.getHealth() != health || low(player)) {
			heartsTicks = HEARTS_TICKS;
		}
		if (player.getHealth() < health) {
			alarm.hit();
		}
		health = player.getHealth();
		red = alarm.step(low(player), 1.0 / TICKS);
		if (info != null) {
			info.effects().forEach(e -> e.tickClient());
			info.container().ifPresent(c -> container = c);
		}
		boolean open = info != null && info.container().isPresent();
		containerIn = Math.clamp(containerIn + (open ? 1 : -1), 0, FADE);
		if (containerIn == 0) {
			containerLeft = null;
		}
		mapIn = Math.clamp(mapIn + (SettingsFile.get().settings().heldMap() && !open && !own(player) && holdsMap(player) ? 1 : -1), 0, FADE);
		int color = edge(player);
		if (color != 0) {
			tintColor = color;
		}
		tint += ((color == 0 ? 0 : 1) - tint) * 0.15;
	}

	/** The colour at the edge of the picture for what the player suffers from, or 0. */
	private int edge(Player player) {
		if (has(MobEffects.WITHER)) {
			return 0x201018;
		}
		if (has(MobEffects.POISON)) {
			return 0x4E9A1E;
		}
		if (player.getTicksFrozen() > 0) {
			return 0xBFE4FF;
		}
		return 0;
	}

	private static boolean low(Player player) {
		return player.getHealth() < player.getMaxHealth() * LOW;
	}

	private boolean has(Holder<MobEffect> effect) {
		return info != null && info.effects().stream().anyMatch(e -> e.is(effect));
	}

	/** Draws it all, below the texts of the camera. */
	public void extract(GuiGraphicsExtractor graphics, DeltaTracker time) {
		if (!SettingsFile.get().settings().playerInfo()) {
			return;
		}
		float partialTick = time.getGameTimeDeltaPartialTick(false);
		player().ifPresent(player -> {
			if (tint > 0.01) {
				edges(graphics, tintColor, tint);
			}
			// What is worse has the edge for itself.
			if (red * (1 - tint) > 0.01) {
				edges(graphics, RED, red * (1 - tint));
			}
			if (containerIn > 0 && containerLeft == null) {
				containerLeft = !own(player) && onScreen(graphics, player, partialTick).filter(at -> at.x() > RIGHT).isPresent();
			}
			if (own(player)) {
				hotbar(graphics, player);
			} else {
				besidePlayer(graphics, player, partialTick);
			}
			if (mapIn > 0 && !own(player)) {
				heldMap(graphics, player);
			}
			if (containerIn > 0 && container != null) {
				ContainerPanel.extract(graphics, container, containerLeft, SettingsFile.get().settings().panel(), smooth((containerIn + (info != null && info.container().isPresent() ? partialTick : -partialTick)) / FADE));
			}
		});
		if (captionTicks > 0 && caption != null) {
			var font = Minecraft.getInstance().font;
			double alpha = Math.min(1, Math.min(captionTicks, CAPTION_TICKS - captionTicks + 1) / (double) FADE);
			// Above the player, as the chat and the hotbar are below; under cinema bars and boss bars.
			graphics.centeredText(font, caption, graphics.guiWidth() / 2, Math.max(CAPTION_TOP, graphics.guiHeight() / 6), argb(alpha, WHITE));
		}
	}

	private boolean holdsMap(Player player) {
		return Stream.of(player.getMainHandItem(), player.getOffhandItem()).anyMatch(s -> TargetHands.map(player, s, map));
	}

	/** In the corner, always the same: it may be there for a whole run. */
	private void heldMap(GuiGraphicsExtractor graphics, Player player) {
		if (!holdsMap(player)) {
			return;
		}
		float scale = graphics.guiHeight() * MAP_HEIGHT / MAP_PAPER;
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate((float) (graphics.guiWidth() - (MAP_PAPER * scale + MAP_MARGIN) * smooth(mapIn / (double) FADE)), graphics.guiHeight() - MAP_MARGIN - MAP_PAPER * scale);
		pose.scale(scale);
		if (SettingsFile.get().settings().panel() == ClientSettings.Panel.SIMPLE) {
			graphics.fill(0, 0, MAP_PAPER, MAP_PAPER, 0xCD101014);
		} else {
			graphics.blit(RenderPipelines.GUI_TEXTURED, MAP_BACKGROUND, 0, 0, 0, 0, MAP_PAPER, MAP_PAPER, 64, 64, 64, 64);
		}
		pose.translate(MAP_EDGE, MAP_EDGE);
		graphics.map(map);
		pose.popMatrix();
	}

	/** Whether the picture is what this player sees. */
	private static boolean own(Player player) {
		CameraRig rig = CameraRig.get();
		return rig.mode() == FollowMode.FIRST_PERSON && rig.target().filter(t -> t == player).isPresent();
	}

	/** Where the head is in the picture, from -1 to 1, if it is before the camera. */
	private static Optional<Projection.Point> onScreen(GuiGraphicsExtractor graphics, Player player, float partialTick) {
		CameraRig rig = CameraRig.get();
		var eyes = player.getEyePosition(partialTick);
		return Projection.of(new Pos(eyes.x, eyes.y, eyes.z), rig.picture(), rig.pictureFov(), graphics.guiWidth() / (double) graphics.guiHeight());
	}

	private static double smooth(double part) {
		double p = Math.clamp(part, 0, 1);
		return p * p * (3 - 2 * p);
	}

	private static int argb(double alpha, int color) {
		return (int) Math.round(Math.clamp(alpha, 0, 1) * 255) << 24 | color;
	}

	private static void edges(GuiGraphicsExtractor graphics, int color, double strength) {
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		int deep = height / 5;
		int full = argb(strength * 0.28, color);
		graphics.fillGradient(0, 0, width, deep, full, argb(0, color));
		graphics.fillGradient(0, height - deep, width, height, argb(0, color), full);
		// Minecraft has no gradient from side to side.
		for (int x = 0; x < deep; x += 2) {
			int side = argb(strength * 0.28 * (1 - x / (double) deep), color);
			graphics.fill(x, 0, x + 2, height, side);
			graphics.fill(width - x - 2, 0, width - x, height, side);
		}
	}

	/** Hearts and effects to the right of the head. */
	private void besidePlayer(GuiGraphicsExtractor graphics, Player player, float partialTick) {
		List<MobEffectInstance> effects = info == null ? List.of() : info.effects();
		if (heartsTicks <= 0 && effects.isEmpty()) {
			return;
		}
		CameraRig rig = CameraRig.get();
		var eyes = player.getEyePosition(partialTick);
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		var at = onScreen(graphics, player, partialTick);
		if (at.isEmpty() || Math.abs(at.get().x()) > 1 || Math.abs(at.get().y()) > 1) {
			return;
		}
		double away = Math.max(1, eyes.distanceTo(new Vec3(rig.pose().pos().x(), rig.pose().pos().y(), rig.pose().pos().z())));
		int shoulder = (int) (0.6 / (away * Math.tan(Math.toRadians(rig.pictureFov()) / 2)) * height / 2);
		int middle = (int) ((at.get().x() + 1) / 2 * width);
		// Not where a panel is.
		boolean left = containerIn > 0 && Boolean.FALSE.equals(containerLeft);
		int x = Math.clamp(left ? middle - shoulder - 8 - (heartsTicks > 0 ? HEARTS_WIDTH : EFFECT_WIDTH) : middle + shoulder + 8, 4, width - 90);
		int y = Math.clamp((int) ((1 - at.get().y()) / 2 * height) - 4, 30, height - 60);
		if (heartsTicks > 0) {
			int rows = hearts(graphics, player, x, y, 1);
			y += 3 + 10 * rows;
		}
		var font = Minecraft.getInstance().font;
		for (MobEffectInstance effect : effects) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, Hud.getMobEffectSprite(effect.getEffect()), x, y, 12, 12);
			graphics.text(font, time(effect), x + 15, y + 2, argb(1, WHITE));
			y += 14;
		}
	}

	private static String time(MobEffectInstance effect) {
		if (effect.isInfiniteDuration()) {
			return "";
		}
		int seconds = effect.getDuration() / TICKS;
		return "%d:%02d".formatted(seconds / 60, seconds % 60);
	}

	private static Identifier hud(String name) {
		return Identifier.withDefaultNamespace("hud/" + name);
	}

	/** The first row is at {@code y}, the next one below it, or above it if {@code down} is -1. Returns the number of rows. */
	private int hearts(GuiGraphicsExtractor graphics, Player player, int x, int y, int down) {
		int now = (int) Math.ceil(player.getHealth());
		int most = (int) Math.ceil(player.getMaxHealth());
		int golden = (int) Math.ceil(player.getAbsorptionAmount());
		String kind = has(MobEffects.POISON) ? "poisoned_" : has(MobEffects.WITHER) ? "withered_" : player.isFullyFrozen() ? "frozen_" : "";
		boolean blink = player.hurtTime > 0 && player.hurtTime / 3 % 2 == 1;
		int normal = (most + 1) / 2;
		int all = normal + (golden + 1) / 2;
		if (all > MOST_HEARTS) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hud(blink ? "heart/container_blinking" : "heart/container"), x, y, 9, 9);
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hud("heart/" + kind + "full"), x, y, 9, 9);
			graphics.text(Minecraft.getInstance().font, String.valueOf((now + golden + 1) / 2), x + 12, y + 1, argb(1, WHITE));
			return 1;
		}
		for (int i = 0; i < all; i++) {
			int left = x + i % 10 * 8;
			int top = y + down * (i / 10) * 10;
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hud(blink ? "heart/container_blinking" : "heart/container"), left, top, 9, 9);
			int points = i < normal ? now - 2 * i : golden - 2 * (i - normal);
			if (points > 0) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hud("heart/" + (i < normal ? kind : "absorbing_") + (points == 1 ? "half" : "full")), left, top, 9, 9);
			}
		}
		return (all + 9) / 10;
	}

	/** As the player sees it, for first person. */
	private void hotbar(GuiGraphicsExtractor graphics, Player player) {
		int left = graphics.guiWidth() / 2 - 91;
		int bottom = graphics.guiHeight();
		if (info == null) {
			hearts(graphics, player, left, bottom - 14, -1);
			return;
		}
		hearts(graphics, player, left, bottom - 39, -1);
		String hungry = has(MobEffects.HUNGER) ? "_hunger" : "";
		for (int i = 0; i < 10; i++) {
			int x = left + 182 - i * 8 - 9;
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hud("food_empty" + hungry), x, bottom - 39, 9, 9);
			if (info.food() > 2 * i) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hud((info.food() == 2 * i + 1 ? "food_half" : "food_full") + hungry), x, bottom - 39, 9, 9);
			}
		}
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hud("hotbar"), left, bottom - 22, 182, 22);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hud("hotbar_selection"), left - 1 + info.selected() * 20, bottom - 23, 24, 23);
		for (int i = 0; i < info.hotbar().size(); i++) {
			item(graphics, info.hotbar().get(i), left + 3 + i * 20, bottom - 19);
		}
	}

	private static void item(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y) {
		if (!stack.isEmpty()) {
			graphics.fakeItem(stack, x, y);
			graphics.itemDecorations(Minecraft.getInstance().font, stack, x, y);
		}
	}
}
