package ghostcam.test.client.mixin;

import ghostcam.client.camera.CameraRig;
import ghostcam.test.client.FrameProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
abstract class LevelExtractorProbeMixin {
	@Shadow
	@Final
	private LevelRenderState levelRenderState;
	//? if <26.2 {
	/*@Shadow
	protected abstract boolean shouldShowEntityOutlines();

	@org.spongepowered.asm.mixin.injection.ModifyArg(method = "cullTerrain", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SectionOcclusionGraph;update(ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Ljava/util/List;Lit/unimi/dsi/fastutil/longs/LongOpenHashSet;)V"))
	private boolean readSmartCull(boolean on) {
		FrameProbe.smartCull = on;
		return on;
	}
	*///?}

	//? if >=26.2 {
	@Inject(method = "extract", at = @At("RETURN"))
	//?} else if >=26 {
	/*@Inject(method = "extractLevel", at = @At("RETURN"))
	*///?} else {
	/*@Inject(method = "extractVisibleEntities", at = @At("RETURN"))
	*///?}
	private void copyFrame(CallbackInfo ci) {
		var body = Minecraft.getInstance().player.position();
		FrameProbe.ownBodyDrawn = levelRenderState.entityRenderStates.stream()
				.anyMatch(s -> s instanceof AvatarRenderState && body.distanceToSqr(s.x, s.y, s.z) < 0.01);
		FrameProbe.seeThrough = levelRenderState.entityRenderStates.stream().anyMatch(e -> e instanceof AvatarRenderState a && a.isInvisible && !a.isInvisibleToPlayer);
		FrameProbe.entities = levelRenderState.entityRenderStates.stream()
				.map(s -> new FrameProbe.Drawn(s.entityType, new Vec3(s.x, s.y, s.z))).toList();
		FrameProbe.hands.clear();
		FrameProbe.fireDrawn = false;
		//? if >=26.3 {
		FrameProbe.useTicksLeft = levelRenderState.playerRenderState.firstPersonHandsAndItems.useItemRemainingTicks;
		FrameProbe.mapKnown = levelRenderState.playerRenderState.firstPersonHandsAndItems.hasMainHandMapData;
		FrameProbe.bodyOverlay = levelRenderState.playerRenderState.isOnFire || levelRenderState.playerRenderState.waterOverlay != null;
		FrameProbe.handsReady = levelRenderState.playerRenderState.avatarRenderState != null;
		FrameProbe.nausea = levelRenderState.playerRenderState.nauseaEffectIntensity;
		FrameProbe.portal = levelRenderState.playerRenderState.portalEffectIntensity;
		//?} else {
		/*FrameProbe.useTicksLeft = 0;
		FrameProbe.mapKnown = false;
		FrameProbe.bodyOverlay = false;
		FrameProbe.handsReady = false;
		*///?}
		//? if >=26.2 {
		FrameProbe.outlinesOn = levelRenderState.shouldShowEntityOutlines;
		FrameProbe.smartCull = levelRenderState.cameraRenderState.smartCull;
		//?} else {
		/*FrameProbe.outlinesOn = shouldShowEntityOutlines();
		*///?}
		var rig = CameraRig.get();
		if (rig.pose() != null) {
			FrameProbe.mostPitch = Math.max(FrameProbe.mostPitch, Math.abs(rig.pose().pitch() - rig.picture().pitch()));
		}
	}
}
