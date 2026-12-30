package ghostcam.client.mixin;

//? if <26 {
/*import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
*///?}
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.Finish;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	//? if >=26.3 {
	@Shadow
	@Final
	private List<Identifier> requestedPostEffects;

	/** The look of the director's picture, below all texts. */
	@Inject(method = "update", at = @At("TAIL"))
	private void ghostcam$look(DeltaTracker deltaTracker, CallbackInfo ci) {
		Finish.get().effect().ifPresent(requestedPostEffects::add);
	}
	//?} else {
	/*/^* The look of the director's picture, below all texts. ^/
	@ModifyExpressionValue(method = "render", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/GameRenderer;postEffectId:Lnet/minecraft/resources/Identifier;"))
	private @Nullable Identifier ghostcam$look(@Nullable Identifier look) {
		return Finish.get().effect().orElse(look);
	}

	@ModifyExpressionValue(method = "render", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/GameRenderer;effectActive:Z"))
	private boolean ghostcam$looksOn(boolean on) {
		return on || Finish.get().effect().isPresent();
	}
	*///?}

	/** The body's third-person setting says nothing about the hands of a target. Without a target there are none to draw. */
	@ModifyExpressionValue(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
	private boolean ghostcam$drawTargetHands(boolean firstPerson) {
		return firstPerson || CameraRig.get().active();
	}

	/** Nor does the body's game mode: Minecraft draws no hands for a spectator. */
	@ModifyExpressionValue(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;getPlayerMode()Lnet/minecraft/world/level/GameType;"))
	private GameType ghostcam$drawForSpectators(GameType mode) {
		return CameraRig.get().active() ? GameType.SURVIVAL : mode;
	}

	//? if <26.3 {
	/*@WrapOperation(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I"))
	private int ghostcam$lightOfTheTarget(EntityRenderDispatcher dispatcher, Entity body, float partialTicks, Operation<Integer> original) {
		Entity target = CameraRig.get().handsOf();
		return original.call(dispatcher, target == null ? body : target, partialTicks);
	}

	/^* The picture does not swirl with the nausea or the portal of the body. ^/
	@ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F"))
	private float ghostcam$noSwirl(float strength) {
		return CameraRig.get().active() ? 0 : strength;
	}
	*///?}

	//? if <26 {
	/*/^* Water still narrows it, as it does the player's own. ^/
	@ModifyVariable(method = "getFov", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getFluidInCamera()Lnet/minecraft/world/level/material/FogType;"), ordinal = 1)
	private float ghostcam$fovOfTheShot(float fov, @Local(argsOnly = true) boolean world) {
		CameraRig rig = CameraRig.get();
		return world && rig.hasOwnFov() ? (float) rig.pictureFov() : fov;
	}

	/^* Else blocks near the camera are outlined as if they could be mined, and the own body can be hit. ^/
	@ModifyExpressionValue(method = "pick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;raycastHitResult(FLnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/HitResult;"))
	private HitResult ghostcam$targetNothing(HitResult hit) {
		if (!CameraRig.get().active()) {
			return hit;
		}
		var at = hit.getLocation();
		return BlockHitResult.miss(at, Direction.UP, BlockPos.containing(at));
	}
	*///?}
}
