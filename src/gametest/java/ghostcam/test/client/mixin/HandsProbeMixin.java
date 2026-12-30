package ghostcam.test.client.mixin;

//? if >=26.3 {
import com.mojang.blaze3d.vertex.PoseStack;
import ghostcam.test.client.FrameProbe;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class HandsProbeMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"))
	private void noteHand(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, float partialTicks, float xRot, InteractionHand hand,
			float attack, ItemStack item, float lowered, PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		FrameProbe.hands.add(new FrameProbe.Hand(hand, item.getItem(), lowered, attack));
	}
}
//?} else {
/*import com.mojang.blaze3d.vertex.PoseStack;
import ghostcam.test.client.FrameProbe;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class HandsProbeMixin {
	@Inject(method = "submitArmWithItem", at = @At("HEAD"))
	private void noteHand(AbstractClientPlayer player, float partialTicks, float xRot, InteractionHand hand, float attack, ItemStack item, float lowered,
			PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		FrameProbe.hands.add(new FrameProbe.Hand(hand, item.getItem(), lowered, attack));
		FrameProbe.handsReady = true;
		FrameProbe.useTicksLeft = player.getUseItemRemainingTicks();
		if (hand == InteractionHand.MAIN_HAND) {
			var map = item.get(DataComponents.MAP_ID);
			FrameProbe.mapKnown = map != null && MapItem.getSavedData(map, player.level()) != null;
		}
	}
}
*///?}
