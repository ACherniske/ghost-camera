package ghostcam.client.mixin;

//? if <26.3 {
/*import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import ghostcam.client.camera.CameraRig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/^* With the camera on, the hands of the target are drawn instead of the own ones, or none. Since 26.3 Minecraft first gathers what it draws, and LevelExtractorMixin does this. ^/
@Mixin(ItemInHandRenderer.class)
abstract class HandsBefore263Mixin {
	/^* Which of them are seen is decided below. ^/
	@ModifyExpressionValue(method = "submitHandsWithItems", at = {
			@At(value = "FIELD", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer$HandRenderSelection;renderMainHand:Z"),
			@At(value = "FIELD", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer$HandRenderSelection;renderOffHand:Z")})
	private boolean ghostcam$askForBoth(boolean shown) {
		return shown || CameraRig.get().active();
	}

	@WrapOperation(method = "submitHandsWithItems", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;submitArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
	private void ghostcam$handOfTheTarget(ItemInHandRenderer renderer, AbstractClientPlayer body, float partialTick, float xRot, InteractionHand hand, float swing,
			ItemStack item, float lowered, PoseStack pose, SubmitNodeCollector collector, int light, Operation<Void> draw) {
		CameraRig rig = CameraRig.get();
		if (!rig.active()) {
			draw.call(renderer, body, partialTick, xRot, hand, swing, item, lowered, pose, collector, light);
			return;
		}
		AbstractClientPlayer target = rig.handsOf();
		if (target != null) {
			float now = CameraRig.partialTick(target, Minecraft.getInstance().getDeltaTracker());
			var drawn = rig.hands().drawn(target, hand, now);
			if (drawn != null) {
				draw.call(renderer, target, now, target.getViewXRot(now), hand, drawn.swing(), drawn.item(), drawn.lowered(), pose, collector, light);
			}
		}
	}

	/^* A map is held with both hands if the other one is empty. ^/
	@ModifyExpressionValue(method = "submitArmWithItem", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;offHandItem:Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack ghostcam$otherHand(ItemStack item) {
		return ghostcam$item(item, InteractionHand.OFF_HAND);
	}

	@ModifyExpressionValue(method = "renderTwoHandedMap", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;mainHandItem:Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack ghostcam$mapInBothHands(ItemStack item) {
		return ghostcam$item(item, InteractionHand.MAIN_HAND);
	}

	@Unique
	private static ItemStack ghostcam$item(ItemStack own, InteractionHand hand) {
		CameraRig rig = CameraRig.get();
		return rig.handsOf() == null ? own : rig.hands().item(hand);
	}

	@Unique
	private static AbstractClientPlayer ghostcam$whose(AbstractClientPlayer body) {
		AbstractClientPlayer target = CameraRig.get().handsOf();
		return target == null ? body : target;
	}

	@WrapOperation(method = {"renderMapHand", "renderPlayerArm"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;getPlayerRenderer(Lnet/minecraft/client/player/AbstractClientPlayer;)Lnet/minecraft/client/renderer/entity/player/AvatarRenderer;"))
	private AvatarRenderer<AbstractClientPlayer> ghostcam$arms(EntityRenderDispatcher dispatcher, AbstractClientPlayer body, Operation<AvatarRenderer<AbstractClientPlayer>> original) {
		return original.call(dispatcher, ghostcam$whose(body));
	}

	@ModifyExpressionValue(method = "renderMapHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getSkin()Lnet/minecraft/world/entity/player/PlayerSkin;"))
	private PlayerSkin ghostcam$skinAtTheMap(PlayerSkin skin) {
		AbstractClientPlayer target = CameraRig.get().handsOf();
		return target == null ? skin : target.getSkin();
	}

	@ModifyExpressionValue(method = "renderPlayerArm", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/AbstractClientPlayer;getSkin()Lnet/minecraft/world/entity/player/PlayerSkin;"))
	private PlayerSkin ghostcam$skin(PlayerSkin skin) {
		AbstractClientPlayer target = CameraRig.get().handsOf();
		return target == null ? skin : target.getSkin();
	}

	@WrapOperation(method = "renderMapHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isModelPartShown(Lnet/minecraft/world/entity/player/PlayerModelPart;)Z"))
	private boolean ghostcam$sleeveAtTheMap(LocalPlayer body, PlayerModelPart part, Operation<Boolean> original) {
		AbstractClientPlayer target = CameraRig.get().handsOf();
		return target == null ? original.call(body, part) : target.isModelPartShown(part);
	}

	@WrapOperation(method = "renderPlayerArm", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/AbstractClientPlayer;isModelPartShown(Lnet/minecraft/world/entity/player/PlayerModelPart;)Z"))
	private boolean ghostcam$sleeve(AbstractClientPlayer body, PlayerModelPart part, Operation<Boolean> original) {
		return original.call(ghostcam$whose(body), part);
	}

	@ModifyExpressionValue(method = {"renderTwoHandedMap", "renderOneHandedMap"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isInvisible()Z"))
	private boolean ghostcam$invisible(boolean invisible) {
		AbstractClientPlayer target = CameraRig.get().handsOf();
		return target == null ? invisible : target.isInvisible();
	}
}
*///?}
