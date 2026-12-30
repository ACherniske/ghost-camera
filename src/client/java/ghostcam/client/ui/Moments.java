package ghostcam.client.ui;

import ghostcam.client.camera.SettingsFile;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.net.TargetDeathPayload;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** What happens to the followed player and is soon over: a find, a tool that breaks, a totem, a fight, the end. */
public final class Moments {
	private static final int TICKS = 20;
	private static final int FADE = 8;
	private static final int PICKUP_TICKS = 3 * TICKS;
	private static final int MOST_PICKUPS = 5;
	private static final int PICKUP_ROW = 18;
	private static final int MARGIN = 8;
	private static final int FIGHT_TICKS = 5 * TICKS;
	/** What is left of a tool that is about to break, in uses and as a part. */
	private static final int FEW_USES = 5;
	private static final double WORN = 0.05;
	private static final int CARD_TICKS = 7 * TICKS;
	/** The end itself comes first. */
	private static final int CARD_AFTER = TICKS;
	private static final int CARD_EDGE = 10;
	private static final int CARD_TEXT = 300;
	private static final int CARD_MARGIN = 12;
	private static final int CARD_TOP = 20;
	private static final int COLUMNS = 9;
	private static final int PITCH = 18;
	private static final int BAR_WIDTH = 102;
	private static final int WHITE = 0xFFFFFF;

	private static final class Pickup {
		private final ItemStack item;
		private int count;
		private int ticks = PICKUP_TICKS;
		private int in;

		private Pickup(ItemStack item, int count) {
			this.item = item.copyWithCount(1);
			this.count = count;
		}
	}

	private final List<Pickup> pickups = new ArrayList<>();
	private final Map<EquipmentSlot, ItemStack> worn = new EnumMap<>(EquipmentSlot.class);
	private @Nullable Player player;
	private @Nullable LivingEntity opponent;
	private int fightTicks;
	private int fightIn;
	private @Nullable TargetDeathPayload death;
	private int deathTicks;
	private final TotemShow totem = new TotemShow();

	Moments() {
	}

	private static boolean wanted(Toggle toggle) {
		return SettingsFile.get().settings().shows(toggle);
	}

	private boolean follows(int entity) {
		return SettingsFile.get().settings().on(Toggle.PLAYER_INFO) && PlayerInfo.player().filter(p -> p.getId() == entity).isPresent();
	}

	/** Before Minecraft takes it out of the world. */
	public void pickedUp(int by, @Nullable Entity what, int count) {
		if (!(what instanceof ItemEntity item) || !follows(by)) {
			return;
		}
		ItemStack stack = item.getItem();
		if (PlayerInfo.rare(stack) && wanted(Toggle.RARE_FINDS)) {
			PlayerInfo.get().toasts().add(Toggle.RARE_FINDS, "found", stack.getHoverName(), stack, Toasts.Kind.GREAT);
			return;
		}
		if (!wanted(Toggle.PICKUPS)) {
			return;
		}
		for (Pickup pickup : pickups) {
			if (ItemStack.isSameItemSameComponents(pickup.item, stack)) {
				pickup.count += count;
				pickup.ticks = PICKUP_TICKS;
				return;
			}
		}
		pickups.add(new Pickup(stack, count));
		if (pickups.size() > MOST_PICKUPS) {
			pickups.removeFirst();
		}
	}

	/** An event as Minecraft numbers them. */
	public void event(@Nullable Entity entity, byte event) {
		if (entity == null || !follows(entity.getId()) || !(entity instanceof Player who)) {
			return;
		}
		if (event == EntityEvent.PROTECTED_FROM_DEATH) {
			if (wanted(Toggle.TOTEM)) {
				totem.start();
			}
			return;
		}
		EquipmentSlot slot = switch (event) {
			case EntityEvent.MAINHAND_BREAK -> EquipmentSlot.MAINHAND;
			case EntityEvent.OFFHAND_BREAK -> EquipmentSlot.OFFHAND;
			case EntityEvent.HEAD_BREAK -> EquipmentSlot.HEAD;
			case EntityEvent.CHEST_BREAK -> EquipmentSlot.CHEST;
			case EntityEvent.LEGS_BREAK -> EquipmentSlot.LEGS;
			case EntityEvent.FEET_BREAK -> EquipmentSlot.FEET;
			default -> null;
		};
		if (slot == null) {
			return;
		}
		ItemStack broken = who.getItemBySlot(slot).isEmpty() ? worn.getOrDefault(slot, ItemStack.EMPTY) : who.getItemBySlot(slot);
		if (!broken.isEmpty()) {
			PlayerInfo.get().toasts().add(Toggle.TOOLS, "broke", broken.getHoverName(), broken, Toasts.Kind.BAD);
		}
	}

	/** Somebody was hurt; {@code by} is null if nobody did it. */
	public void hurt(@Nullable Entity victim, @Nullable Entity by) {
		if (victim == null || by == null || victim == by) {
			return;
		}
		Entity other = follows(victim.getId()) ? by : follows(by.getId()) ? victim : null;
		if (other instanceof LivingEntity living) {
			opponent = living;
			fightTicks = FIGHT_TICKS;
		}
	}

	void died(TargetDeathPayload payload) {
		if (wanted(Toggle.DEATH_CARD)) {
			death = payload;
			deathTicks = 0;
		}
	}

	/** Once per game tick; null if nobody is followed. */
	void tick(@Nullable Player now) {
		if (death != null && ++deathTicks > CARD_AFTER + CARD_TICKS) {
			death = null;
		}
		if (now == null || player != null && !now.getUUID().equals(player.getUUID())) {
			pickups.clear();
			worn.clear();
			opponent = null;
			fightIn = fightTicks = 0;
			totem.stop();
		}
		totem.tick();
		player = now;
		if (now == null) {
			return;
		}
		for (Pickup pickup : pickups) {
			pickup.ticks--;
			pickup.in = Math.clamp(pickup.in + (pickup.ticks > 0 ? 1 : -1), 0, FADE);
		}
		pickups.removeIf(p -> p.ticks <= 0 && p.in == 0);
		fightTicks--;
		if (opponent != null && opponent.isRemoved()) {
			fightTicks = 0;
		}
		fightIn = Math.clamp(fightIn + (fightTicks > 0 && wanted(Toggle.OPPONENT) ? 1 : -1), 0, FADE);
		watchTools(now);
	}

	private void watchTools(Player now) {
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack stack = now.getItemBySlot(slot);
			ItemStack before = worn.getOrDefault(slot, ItemStack.EMPTY);
			// Only by using it: who takes up an old tool knows that it is old.
			if (wornOut(stack) && ItemStack.isSameItem(stack, before) && !wornOut(before) && before.getDamageValue() < stack.getDamageValue()) {
				PlayerInfo.get().toasts().add(Toggle.TOOLS, "breaking", stack.getHoverName(), stack, Toasts.Kind.BAD);
			}
			if (stack.isEmpty()) {
				worn.remove(slot);
			} else if (!ItemStack.matches(stack, before)) {
				worn.put(slot, stack.copy());
			}
		}
	}

	private static boolean wornOut(ItemStack stack) {
		return stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() <= Math.max(FEW_USES, stack.getMaxDamage() * WORN);
	}

	/** Items cannot be half transparent, so they grow. */
	static void icon(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, double part) {
		if (stack.isEmpty() || part <= 0) {
			return;
		}
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(x + 8, y + 8);
		pose.scale((float) part);
		pose.translate(-8, -8);
		graphics.fakeItem(stack, 0, 0);
		pose.popMatrix();
	}

	void extract(GuiGraphicsExtractor graphics, float partialTick) {
		if (player != null) {
			pickups(graphics);
			if (fightIn > 0 && opponent != null) {
				fight(graphics, opponent, PlayerInfo.own(player));
			}
			totem.extract(graphics, player, partialTick);
		}
		if (death != null && deathTicks > CARD_AFTER) {
			double at = deathTicks - CARD_AFTER + partialTick;
			card(graphics, death, PlayerInfo.smooth(Math.min(at, CARD_TICKS + 1 - at) / FADE));
		}
	}

	/** The newest at the bottom, in a corner without the map. */
	private void pickups(GuiGraphicsExtractor graphics) {
		var font = Minecraft.getInstance().font;
		boolean left = SettingsFile.get().settings().heldMap() == ClientSettings.HeldMap.LOWER_RIGHT;
		double y = graphics.guiHeight() - MARGIN - 16;
		for (Pickup pickup : pickups.reversed()) {
			double part = PlayerInfo.smooth(pickup.in / (double) FADE);
			var text = Component.literal("+" + pickup.count + " ").append(pickup.item.getHoverName().getString());
			int x = left ? MARGIN : graphics.guiWidth() - MARGIN - font.width(text) - 20;
			icon(graphics, pickup.item, x, (int) y, part);
			if (part > 0.05) {
				graphics.text(font, text, x + 20, (int) y + 4, PlayerInfo.argb(part, WHITE));
			}
			y -= PICKUP_ROW * part;
		}
	}

	private void fight(GuiGraphicsExtractor graphics, LivingEntity other, boolean own) {
		var font = Minecraft.getInstance().font;
		double alpha = fightIn / (double) FADE;
		int x = (graphics.guiWidth() - BAR_WIDTH) / 2;
		// Above the hotbar, where there is one.
		int y = graphics.guiHeight() - (own ? 72 : 24);
		graphics.centeredText(font, other.getDisplayName(), graphics.guiWidth() / 2, y - 11, PlayerInfo.argb(alpha, WHITE));
		graphics.fill(x, y, x + BAR_WIDTH, y + 6, PlayerInfo.argb(alpha * 0.7, 0));
		int full = (int) Math.ceil((BAR_WIDTH - 2) * Math.clamp(other.getHealth() / other.getMaxHealth(), 0, 1));
		graphics.fill(x + 1, y + 1, x + 1 + full, y + 5, PlayerInfo.argb(alpha, 0xC03028));
	}

	/** How it ended, how long it lasted and what was lost, in the style of the panels. */
	private static void card(GuiGraphicsExtractor graphics, TargetDeathPayload death, double shown) {
		var look = PanelLook.valueOf(SettingsFile.get().settings().style(ClientSettings.Part.DEATH_CARD).name());
		int width = cardWidth(death);
		int height = cardHeight(death);
		var pose = graphics.pose();
		pose.pushMatrix();
		// Beside the body, and above the chat, which says it too.
		double wide = width + look.border + CARD_MARGIN;
		pose.translate((float) (graphics.guiWidth() - wide * shown), (float) Math.max(Math.max(CARD_TOP, (graphics.guiHeight() - height) / 3), PlayerInfo.get().toasts().side() + look.border + 2));
		draw(graphics, look, death);
		pose.popMatrix();
	}

	/** Around the middle. */
	static void example(GuiGraphicsExtractor graphics, PanelLook look, TargetDeathPayload death) {
		graphics.pose().translate(-cardWidth(death) / 2, -cardHeight(death) / 2);
		draw(graphics, look, death);
	}

	private static String message(TargetDeathPayload death) {
		return Minecraft.getInstance().font.plainSubstrByWidth(death.message().getString(), CARD_TEXT);
	}

	private static Component survived(TargetDeathPayload death) {
		return Component.translatable("ghostcam.info.survived", Vitals.time(death.lived()));
	}

	private static int rows(TargetDeathPayload death) {
		return (death.carried().size() + COLUMNS - 1) / COLUMNS;
	}

	private static int cardWidth(TargetDeathPayload death) {
		var font = Minecraft.getInstance().font;
		return Math.max(font.width(message(death)), Math.max(font.width(survived(death)), Math.min(COLUMNS, death.carried().size()) * PITCH)) + 2 * CARD_EDGE;
	}

	private static int cardHeight(TargetDeathPayload death) {
		return 36 + rows(death) * PITCH + (death.more() > 0 ? 12 : 0) + (rows(death) > 0 ? 6 : 0);
	}

	private static void draw(GuiGraphicsExtractor graphics, PanelLook look, TargetDeathPayload death) {
		var font = Minecraft.getInstance().font;
		String message = message(death);
		look.panel(graphics, cardWidth(death), cardHeight(death), font.width(message), 0xB04038);
		graphics.text(font, message, 8, 7, look.ink, look.shadow);
		graphics.text(font, survived(death), CARD_EDGE, 21, look.soft, look.shadow);
		for (int i = 0; i < death.carried().size(); i++) {
			int x = CARD_EDGE + i % COLUMNS * PITCH;
			int y = 34 + i / COLUMNS * PITCH;
			look.slot(graphics, x, y, PITCH, PITCH);
			graphics.fakeItem(death.carried().get(i), x + 1, y + 1);
			graphics.itemDecorations(font, death.carried().get(i), x + 1, y + 1);
		}
		if (death.more() > 0) {
			graphics.text(font, Component.translatable("ghostcam.info.more", death.more()), CARD_EDGE, 38 + rows(death) * PITCH, look.soft, look.shadow);
		}
	}
}
