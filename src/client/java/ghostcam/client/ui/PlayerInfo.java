package ghostcam.client.ui;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.director.Finish;
import ghostcam.client.target.TargetHands;
import ghostcam.client.target.Targets;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Part;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.camera.KeptSide;
import ghostcam.core.camera.Projection;
import ghostcam.core.director.Alarm;
import ghostcam.core.geom.Pos;
import ghostcam.net.TargetAdvancementPayload;
import ghostcam.net.TargetDeathPayload;
import ghostcam.net.TargetInfoPayload;
import ghostcam.net.TargetRunPayload;
import ghostcam.net.TargetWinPayload;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the audience should know about the followed player, shown only while it matters: hearts when hurt, effects, an open
 * chest, workstation or inventory, and in first person the hotbar. Hearts come from Minecraft; the rest only from a server with this mod.
 */
public final class PlayerInfo {
	/** A new one for each world. */
	private static PlayerInfo instance = new PlayerInfo();
	private static final int TICKS = 20;
	private static final int CAPTION_TICKS = 3 * TICKS;
	/** For so long the name is over the head before one has read it. */
	private static final int NAME_SEEN = TICKS / 2;
	private static final int CAPTION_TOP = 40;
	/** How far a caption goes aside for a panel, of the picture's width. */
	private static final double ASIDE = 0.22;
	/** In how many ticks something fades or slides in and out. */
	private static final int FADE = 8;
	/** Whose head is further right than this would be behind a panel at the right. */
	private static final double RIGHT = 0.1;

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
	private final Vitals vitals = new Vitals();
	private final Moments moments = new Moments();
	private final Toasts toasts = new Toasts();
	private final RunDisplay run = new RunDisplay();
	/** The last open container, kept while it slides out. */
	private TargetInfoPayload.@Nullable OpenContainer container;
	private int containerIn;
	/** Whether it is at the left, for as long as it is open and the shot lasts; null until it is drawn. */
	private @Nullable Boolean containerLeft;
	/** Of the hearts and what is below them. */
	private final KeptSide side = new KeptSide();
	private int mapIn;
	private ClientSettings.HeldMap mapPlace = ClientSettings.HeldMap.UPPER_LEFT;
	/** Where the texts of the camera end. */
	private double texts = MAP_MARGIN;
	private double textsBefore = MAP_MARGIN;
	private final MapRenderState map = new MapRenderState();
	private @Nullable Component caption;
	private int captionTicks;
	/** Whose name Minecraft itself shows, and for how many ticks. */
	private @Nullable UUID seenOf;
	private int nameSeen;
	/** Who the director has said it films. */
	private @Nullable UUID named;
	private double tint;
	private int tintColor;
	private final Alarm alarm = new Alarm();
	private double red;

	private PlayerInfo() {
	}

	public static PlayerInfo get() {
		return instance;
	}

	public static void register() {
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> instance = new PlayerInfo());
		ClientPlayNetworking.registerGlobalReceiver(TargetInfoPayload.TYPE, (payload, context) -> instance.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(TargetWinPayload.TYPE, (payload, context) -> instance.toasts.add(Toggle.BIG_KILLS, "defeated", payload.defeated(), payload.weapon().isEmpty() ? new ItemStack(Items.IRON_SWORD) : payload.weapon(), Toasts.Kind.GOOD));
		ClientPlayNetworking.registerGlobalReceiver(TargetRunPayload.TYPE, (payload, context) -> instance.run.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(TargetAdvancementPayload.TYPE, (payload, context) -> instance.toasts.add(payload.display()));
		ClientPlayNetworking.registerGlobalReceiver(TargetDeathPayload.TYPE, (payload, context) -> instance.moments.died(payload));
	}

	private void receive(TargetInfoPayload next) {
		if (info != null && info.entityId() == next.entityId() && !makes(info) && !makes(next)) {
			for (ItemStack stack : next.hotbar()) {
				if (rare(stack) && info.hotbar().stream().noneMatch(s -> ItemStack.isSameItem(s, stack))) {
					toasts.add(Toggle.RARE_FINDS, "found", stack.getHoverName(), stack, Toasts.Kind.GREAT);
				}
			}
		}
		var settings = SettingsFile.get().settings();
		if (settings.shows(Toggle.CLICKS) && info != null && info.entityId() == next.entityId() && info.container().isPresent() && next.container().isPresent()) {
			PanelSounds.changed(info.container().get(), next.container().get());
		}
		info = next;
	}

	/** Whether they stand at something that makes or sells things: what they get there is no find. */
	private static boolean makes(TargetInfoPayload info) {
		return info.container().flatMap(TargetInfoPayload.OpenContainer::kind).map(Identifier::getPath).filter(k -> !k.startsWith("generic_") && !k.equals("shulker_box") && !k.equals("hopper") && !k.equals("mount")).isPresent();
	}

	static boolean rare(ItemStack stack) {
		return !stack.isEmpty() && stack.getRarity().compareTo(Rarity.RARE) >= 0;
	}

	/** The director cuts: the name belongs to the shot before, and the player may be elsewhere in the picture. */
	public void cut() {
		side.cut();
		containerLeft = null;
		captionTicks = 0;
	}

	/** What Minecraft itself tells of whom it shows. */
	public Moments moments() {
		return moments;
	}

	/** What the caption says now. */
	public Optional<Component> caption() {
		return captionTicks > 0 ? Optional.ofNullable(caption) : Optional.empty();
	}

	Toasts toasts() {
		return toasts;
	}

	/** The followed player, if any. */
	static Optional<Player> player() {
		CameraRig rig = CameraRig.get();
		Entity entity = rig.active() && !rig.targetLost() ? AutoDirector.get().subject().or(rig::target).orElse(null) : null;
		return entity instanceof Player player && Targets.canFollow(player) ? Optional.of(player) : Optional.empty();
	}

	/** Once per game tick. */
	public void tick() {
		captionTicks--;
		toasts.tick();
		moments.tick(player().orElse(null));
		Player player = player().orElse(null);
		run.tick(player == null ? -1 : player.getId());
		if (player == null) {
			info = null;
			shownFor = null;
			vitals.reset(0);
			captionTicks = 0;
			nameSeen = 0;
			if (!AutoDirector.get().on()) {
				named = null;
			}
			containerIn = mapIn = 0;
			tint = red = 0;
			alarm.reset();
			return;
		}
		if (!player.getUUID().equals(shownFor)) {
			shownFor = player.getUUID();
			health = player.getHealth();
			alarm.reset();
			vitals.reset(health);
			containerIn = mapIn = 0;
		}
		if (!AutoDirector.get().on()) {
			// By hand, their name is over their head. Said again by the director, it would look left behind.
			nameSeen = CameraRig.get().mode() == FollowMode.FIRST_PERSON ? 0 : player.getUUID().equals(seenOf) ? nameSeen + 1 : 1;
			seenOf = player.getUUID();
			if (nameSeen >= NAME_SEEN) {
				named = seenOf;
			} else if (!seenOf.equals(named)) {
				named = null;
			}
			captionTicks = 0;
		} else if (!player.getUUID().equals(named)) {
			// Once, and not again when they come back from the dead.
			named = player.getUUID();
			caption = player.getDisplayName();
			captionTicks = SettingsFile.get().settings().on(Toggle.PLAYER_NAME) ? CAPTION_TICKS : 0;
		}
		if (CameraRig.get().mode() == FollowMode.FIRST_PERSON) {
			// Nobody has their own name before their eyes.
			captionTicks = 0;
		}
		if (info != null && info.entityId() != player.getId()) {
			info = null;
		}
		if (player.getHealth() < health) {
			alarm.hit();
		}
		health = player.getHealth();
		red = alarm.step(Vitals.low(player), 1.0 / TICKS);
		if (info != null) {
			info.effects().forEach(e -> e.tickClient());
			info.container().ifPresent(c -> container = c);
		}
		vitals.tick(player, info);
		if (vitals.nothing()) {
			side.cut();
		} else {
			side.tick();
		}
		boolean open = info != null && info.container().isPresent() && SettingsFile.get().settings().on(Toggle.CHESTS);
		containerIn = Math.clamp(containerIn + (open ? 1 : -1), 0, FADE);
		if (containerIn == 0) {
			containerLeft = null;
		}
		var place = SettingsFile.get().settings().heldMap();
		if (place != ClientSettings.HeldMap.OFF) {
			mapPlace = place;
		}
		// Softly, as the texts above it come and go.
		textsBefore = texts;
		texts += (CameraHud.get().bottom() - texts) * 0.3;
		mapIn = Math.clamp(mapIn + (place != ClientSettings.HeldMap.OFF && !open && !own(player) && holdsMap(player) ? 1 : -1), 0, FADE);
		int color = edge(player);
		if (color != 0) {
			tintColor = color;
		}
		tint += ((color == 0 ? 0 : 1) - tint) * 0.15;
	}

	/** The colour at the edge of the picture for what the player suffers from, or 0. */
	private int edge(Player player) {
		if (!SettingsFile.get().settings().on(Toggle.EFFECT_EDGE)) {
			return 0;
		}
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

	private boolean has(Holder<MobEffect> effect) {
		return info != null && info.effects().stream().anyMatch(e -> e.is(effect));
	}

	/** Draws it all, below the texts of the camera. */
	public void extract(GuiGraphicsExtractor graphics, DeltaTracker time) {
		var settings = SettingsFile.get().settings();
		if (!settings.on(Toggle.PLAYER_INFO)) {
			return;
		}
		float partialTick = time.getGameTimeDeltaPartialTick(false);
		player().ifPresent(player -> {
			if (tint > 0.01) {
				edges(graphics, tintColor, tint);
			}
			// What is worse has the edge for itself.
			if (red * (1 - tint) > 0.01 && settings.on(Toggle.LOW_HEALTH_EDGE)) {
				edges(graphics, RED, red * (1 - tint));
			}
			if (containerIn > 0 && containerLeft == null) {
				containerLeft = !own(player) && onScreen(graphics, player, partialTick).filter(at -> at.x() > RIGHT).isPresent();
			}
			if (own(player)) {
				if (settings.on(Toggle.HOTBAR)) {
					hotbar(graphics, player);
				}
			} else {
				besidePlayer(graphics, player, partialTick);
			}
			if (mapIn > 0 && !own(player)) {
				heldMap(graphics, player, partialTick);
			}
			if (containerIn > 0 && container != null) {
				ContainerPanel.extract(graphics, container, containerLeft, SettingsFile.get().settings().style(Part.CHESTS), smooth((containerIn + (info != null && info.container().isPresent() && settings.on(Toggle.CHESTS) ? partialTick : -partialTick)) / FADE));
			}
		});
		moments.extract(graphics, partialTick);
		double taken = 0;
		if (containerIn > 0 && container != null && Boolean.FALSE.equals(containerLeft)) {
			taken = ContainerPanel.reach(graphics, container, SettingsFile.get().settings().style(Part.CHESTS));
		} else if (SettingsFile.get().settings().heldMap() == ClientSettings.HeldMap.UPPER_RIGHT) {
			taken = mapRoom(graphics);
		}
		run.extract(graphics, partialTick);
		toasts.extract(graphics, taken, run.bottom(), partialTick);
		if (captionTicks > 0 && caption != null) {
			var font = Minecraft.getInstance().font;
			double alpha = Math.min(1, Math.min(captionTicks, CAPTION_TICKS - captionTicks + 1) / (double) FADE);
			// Above the player, as the chat and the hotbar are below; under cinema bars and boss bars.
			int y = Math.max(Math.max(CAPTION_TOP, graphics.guiHeight() / 6), (int) Math.max(toasts.bottom(), run.bottom()) + 6);
			int wide = font.width(caption);
			// An open panel leaves one side free.
			double aside = containerLeft == null ? 0 : smooth(containerIn / (double) FADE) * (containerLeft ? ASIDE : -ASIDE);
			int x = Math.clamp((int) (graphics.guiWidth() * (0.5 + aside)) - wide / 2, MAP_MARGIN, Math.max(MAP_MARGIN, graphics.guiWidth() - wide - MAP_MARGIN));
			graphics.text(font, caption, x, y, argb(alpha, WHITE));
		}
	}

	private static double mapRoom(GuiGraphicsExtractor graphics) {
		return graphics.guiHeight() * MAP_HEIGHT + 2 * MAP_MARGIN;
	}

	private boolean holdsMap(Player player) {
		return Stream.of(player.getMainHandItem(), player.getOffhandItem()).anyMatch(s -> TargetHands.map(player, s, map));
	}

	/** In a corner, always the same: it may be there for a whole run. */
	private void heldMap(GuiGraphicsExtractor graphics, Player player, float partialTick) {
		if (!holdsMap(player)) {
			return;
		}
		float scale = graphics.guiHeight() * MAP_HEIGHT / MAP_PAPER;
		var pose = graphics.pose();
		pose.pushMatrix();
		boolean atLeft = mapPlace == ClientSettings.HeldMap.UPPER_LEFT || mapPlace == ClientSettings.HeldMap.LOWER_LEFT;
		double size = MAP_PAPER * scale;
		double shown = (size + MAP_MARGIN) * smooth(mapIn / (double) FADE);
		int bar = Finish.get().bar(graphics);
		double y = switch (mapPlace) {
			case UPPER_LEFT -> Math.max(bar + MAP_MARGIN, textsBefore + (texts - textsBefore) * partialTick);
			case UPPER_RIGHT -> bar + MAP_MARGIN;
			default -> graphics.guiHeight() - bar - MAP_MARGIN - size;
		};
		pose.translate((float) (atLeft ? shown - size : graphics.guiWidth() - shown), (float) y);
		pose.scale(scale);
		mapPaper(graphics, SettingsFile.get().settings().style(Part.MAP));
		pose.translate(MAP_EDGE, MAP_EDGE);
		graphics.map(map);
		pose.popMatrix();
	}

	private static void mapPaper(GuiGraphicsExtractor graphics, ClientSettings.Panel style) {
		switch (style) {
			case PARCHMENT -> graphics.blit(RenderPipelines.GUI_TEXTURED, MAP_BACKGROUND, 0, 0, 0, 0, MAP_PAPER, MAP_PAPER, 64, 64, 64, 64);
			case INVENTORY -> {
				int border = PanelLook.INVENTORY.border;
				graphics.pose().translate(border, border);
				PanelLook.INVENTORY.panel(graphics, MAP_PAPER - 2 * border, MAP_PAPER - 2 * border, 0, 0);
				graphics.pose().translate(-border, -border);
			}
			case SIMPLE -> graphics.fill(0, 0, MAP_PAPER, MAP_PAPER, 0xCD101014);
		}
	}

	/** Around the middle: some land with a river. */
	static void exampleMap(GuiGraphicsExtractor graphics, ClientSettings.Panel style, int size) {
		graphics.pose().scale(size / (float) MAP_PAPER);
		graphics.pose().translate(-MAP_PAPER / 2f, -MAP_PAPER / 2f);
		mapPaper(graphics, style);
		int cell = 8;
		int cells = (MAP_PAPER - 2 * MAP_EDGE) / cell;
		for (int x = 0; x < cells; x++) {
			for (int y = 0; y < cells; y++) {
				double river = x - 8 - 3 * Math.sin(y * 0.5);
				int color = Math.abs(river) < 1.2 ? 0xFF4040FF : Math.abs(river) < 2.2 ? 0xFFF7E9A3 : (x * 7 + y * 13) % 5 == 0 ? 0xFF5B8A26 : 0xFF7FB238;
				graphics.fill(MAP_EDGE + x * cell, MAP_EDGE + y * cell, MAP_EDGE + (x + 1) * cell, MAP_EDGE + (y + 1) * cell, color);
			}
		}
	}

	/** Whether the picture is what this player sees. */
	static boolean own(Player player) {
		CameraRig rig = CameraRig.get();
		return rig.mode() == FollowMode.FIRST_PERSON && rig.target().filter(t -> t == player).isPresent();
	}

	/** Where the head is in the picture, from -1 to 1, if it is before the camera. */
	static Optional<Projection.Point> onScreen(GuiGraphicsExtractor graphics, Player player, float partialTick) {
		CameraRig rig = CameraRig.get();
		var eyes = player.getEyePosition(partialTick);
		return Projection.of(new Pos(eyes.x, eyes.y, eyes.z), rig.picture(), rig.pictureFov(), graphics.guiWidth() / (double) graphics.guiHeight());
	}

	static double smooth(double part) {
		double p = Math.clamp(part, 0, 1);
		return p * p * (3 - 2 * p);
	}

	static int argb(double alpha, int color) {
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

	/** At one side of the head. */
	private void besidePlayer(GuiGraphicsExtractor graphics, Player player, float partialTick) {
		if (vitals.nothing()) {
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
		int y = Math.clamp((int) ((1 - at.get().y()) / 2 * height) - 4, 30, height - 60);
		// Not where a panel or the map is.
		double fromLeft = 4;
		double fromRight = 4;
		if (containerIn > 0 && container != null) {
			double reach = ContainerPanel.reach(graphics, container, SettingsFile.get().settings().style(Part.CHESTS));
			if (containerLeft) {
				fromLeft = reach;
			} else {
				fromRight = reach;
			}
		}
		double map = mapRoom(graphics);
		boolean upper = mapPlace == ClientSettings.HeldMap.UPPER_LEFT || mapPlace == ClientSettings.HeldMap.UPPER_RIGHT;
		if (mapIn > 0 && (upper ? y < map + texts : y + 40 > height - map)) {
			if (mapPlace == ClientSettings.HeldMap.UPPER_LEFT || mapPlace == ClientSettings.HeldMap.LOWER_LEFT) {
				fromLeft = Math.max(fromLeft, map);
			} else {
				fromRight = Math.max(fromRight, map);
			}
		}
		int beside = shoulder + 8;
		side.room(middle - beside - Vitals.ROW_WIDTH - fromLeft, width - fromRight - Vitals.ROW_WIDTH - middle - beside);
		int edge = side.right() ? Math.clamp(middle + beside, 4, width - 4 - Vitals.ROW_WIDTH) : Math.clamp(middle - beside, 4 + Vitals.ROW_WIDTH, width - 4);
		vitals.extract(graphics, player, edge, y, side.right(), side.shown());
	}

	private static Identifier hud(String name) {
		return Identifier.withDefaultNamespace("hud/" + name);
	}

	/** As the player sees it, for first person. */
	private void hotbar(GuiGraphicsExtractor graphics, Player player) {
		int left = graphics.guiWidth() / 2 - 91;
		int bottom = graphics.guiHeight();
		if (info == null) {
			vitals.hearts(graphics, player, left, bottom - 14, -1, 1);
			return;
		}
		vitals.hearts(graphics, player, left, bottom - 39, -1, 1);
		vitals.food(graphics, left + 173, bottom - 39, -1, 1);
		vitals.ownAir(graphics, player, left + 173, bottom - 49);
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
