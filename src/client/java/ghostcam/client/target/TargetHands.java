package ghostcam.client.target;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.MapRenderState;
//? if >=26.3
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
//? if >=26.3
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState.HandRenderSelection;
//? if >=26.3
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import org.jspecify.annotations.Nullable;

/**
 * The hands of a followed player, for Minecraft to draw as it draws the own ones. It follows Minecraft's
 * {@code FirstPersonHandsAndItems} ({@code ItemInHandRenderer} before 26.3), which only takes the own player: compare the two after a Minecraft update.
 */
public final class TargetHands {
	/** How far a hand moves up or down in a tick. */
	private static final float STEP = 0.4F;

	/** One hand with the item it shows, which stays the old one until the hand is down. */
	private static final class Hand {
		private ItemStack item = ItemStack.EMPTY;
		private float height;
		private float oldHeight;

		private void show(ItemStack held) {
			item = held;
			height = 1;
			oldHeight = 1;
		}

		private void tick(ItemStack held, float raised) {
			oldHeight = height;
			if (ItemStack.matchesIgnoringComponents(item, held, DataComponentType::ignoreSwapAnimation)
					|| !Minecraft.getInstance().getItemModelResolver().shouldPlaySwapAnimation(held)) {
				item = held;
			}
			height += Math.clamp((item == held ? raised : 0) - height, -STEP, STEP);
			if (height < 0.1F) {
				item = held;
			}
		}
	}

	private final Hand main = new Hand();
	private final Hand off = new Hand();
	private @Nullable Player owner;

	/** Once per game tick, in every follow mode, so that first person starts with the hands as they are. */
	public void tick(Player player) {
		if (!own(player)) {
			float swap = player.getItemSwapScale(1);
			main.tick(player.getMainHandItem(), swap * swap * swap);
			off.tick(player.getOffhandItem(), 1);
		}
	}

	/** Shows a new owner's items at once. */
	private boolean own(Player player) {
		if (owner == player) {
			return false;
		}
		owner = player;
		main.show(player.getMainHandItem());
		off.show(player.getOffhandItem());
		return true;
	}

	/** The next player is a new owner, even if it is the same one. */
	public void forget() {
		owner = null;
	}

	//? if >=26.3 {
	/** Fills in what is drawn of this player in the next frame. */
	public void extract(AbstractClientPlayer player, float partialTick, PlayerRenderState out) {
		own(player);
		if (!(Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(player, partialTick) instanceof AvatarRenderState avatar)) {
			return;
		}
		out.avatarRenderState = avatar;
		var state = out.firstPersonHandsAndItems;
		var swing = player.getCurrentSwing();
		state.attackHand = swing == null ? InteractionHand.MAIN_HAND : swing.hand();
		// Equal, so the hands do not trail behind a turn.
		state.viewXRot = state.xBob = player.getViewXRot(partialTick);
		state.viewYRot = state.yBob = player.getViewYRot(partialTick);
		state.isScoping = player.isScoping();
		state.useItemRemainingTicks = player.getUseItemRemainingTicks();
		state.handRenderSelection = selection(player);

		boolean rightHanded = player.getMainArm() == HumanoidArm.RIGHT;
		state.mainHandItem = main.item;
		state.mainHandHeight = main.height;
		state.oldMainHandHeight = main.oldHeight;
		state.mainHandUseDuration = main.item.getUseDuration(player);
		state.mainHandChargeDuration = CrossbowItem.getChargeDuration(main.item, player);
		state.mainHandSwapScale = Minecraft.getInstance().getItemModelResolver().swapAnimationScale(main.item);
		model(player, main.item, rightHanded, state.mainHandRenderState);
		state.hasMainHandMapData = map(player, main.item, state.mainHandMapRenderState);

		state.offHandItem = off.item;
		state.offHandHeight = off.height;
		state.oldOffHandHeight = off.oldHeight;
		state.offHandUseDuration = off.item.getUseDuration(player);
		state.offHandChargeDuration = CrossbowItem.getChargeDuration(off.item, player);
		state.offHandSwapScale = Minecraft.getInstance().getItemModelResolver().swapAnimationScale(off.item);
		model(player, off.item, !rightHanded, state.offHandRenderState);
		state.hasOffHandMapData = map(player, off.item, state.offHandMapRenderState);
	}

	private static void model(Player player, ItemStack item, boolean right, ItemStackRenderState out) {
		var context = right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
		Minecraft.getInstance().getItemModelResolver().updateForTopItem(out, item, context, player.level(), player, player.getId() + context.ordinal());
	}

	/** A bow or crossbow in use, and a loaded crossbow, take both hands. */
	private static HandRenderSelection selection(Player player) {
		if (player.isUsingItem()) {
			if (player.getUseItem().is(Items.BOW) || player.getUseItem().is(Items.CROSSBOW)) {
				return HandRenderSelection.onlyForHand(player.getUsedItemHand());
			}
			return player.getUsedItemHand() == InteractionHand.MAIN_HAND && loaded(player.getOffhandItem())
					? HandRenderSelection.RENDER_MAIN_HAND_ONLY : HandRenderSelection.RENDER_BOTH_HANDS;
		}
		return loaded(player.getMainHandItem()) ? HandRenderSelection.RENDER_MAIN_HAND_ONLY : HandRenderSelection.RENDER_BOTH_HANDS;
	}
	//?} else {
	/*/^* One hand as it is drawn: how far down it is and how far into a swing. ^/
	public record Drawn(ItemStack item, float lowered, float swing) {
	}

	/^* What a hand of this player looks like now, or null if it is not seen. ^/
	public @Nullable Drawn drawn(AbstractClientPlayer player, InteractionHand which, float partialTick) {
		own(player);
		if (!shows(player, which)) {
			return null;
		}
		Hand hand = which == InteractionHand.MAIN_HAND ? main : off;
		float lowered = Minecraft.getInstance().getItemModelResolver().swapAnimationScale(hand.item) * (1 - Mth.lerp(partialTick, hand.oldHeight, hand.height));
		InteractionHand swings = player.swingingArm == null ? InteractionHand.MAIN_HAND : player.swingingArm;
		return new Drawn(hand.item, lowered, swings == which ? player.getAttackAnim(partialTick) : 0);
	}

	/^* The item in this hand, as it is shown. ^/
	public ItemStack item(InteractionHand which) {
		return which == InteractionHand.MAIN_HAND ? main.item : off.item;
	}

	/^* A bow or crossbow in use, and a loaded crossbow, take both hands. ^/
	private static boolean shows(Player player, InteractionHand which) {
		if (player.isUsingItem() && (player.getUseItem().is(Items.BOW) || player.getUseItem().is(Items.CROSSBOW))) {
			return player.getUsedItemHand() == which;
		}
		if (which == InteractionHand.MAIN_HAND) {
			return true;
		}
		return player.isUsingItem() ? player.getUsedItemHand() != InteractionHand.MAIN_HAND || !loaded(player.getOffhandItem()) : !loaded(player.getMainHandItem());
	}
	*///?}

	/** Whether the client knows what is on a map in this hand. */
	public static boolean map(Player player, ItemStack item, MapRenderState out) {
		var id = item.get(DataComponents.MAP_ID);
		var data = id == null ? null : MapItem.getSavedData(id, player.level());
		if (data == null) {
			return false;
		}
		Minecraft.getInstance().getMapRenderer().extractRenderState(id, data, out);
		return true;
	}

	private static boolean loaded(ItemStack item) {
		return item.is(Items.CROSSBOW) && CrossbowItem.isCharged(item);
	}
}
