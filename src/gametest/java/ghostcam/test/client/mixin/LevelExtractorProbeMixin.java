package ghostcam.test.client.mixin;

import ghostcam.client.camera.CameraRig;
import ghostcam.test.client.FrameProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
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

	@Inject(method = "extract", at = @At("RETURN"))
	private void copyFrame(CallbackInfo ci) {
		var body = Minecraft.getInstance().player.position();
		FrameProbe.ownBodyDrawn = levelRenderState.entityRenderStates.stream()
				.anyMatch(s -> s instanceof AvatarRenderState && body.distanceToSqr(s.x, s.y, s.z) < 0.01);
		FrameProbe.entities = levelRenderState.entityRenderStates.stream()
				.map(s -> new FrameProbe.Drawn(s.entityType, new Vec3(s.x, s.y, s.z))).toList();
		FrameProbe.hands.clear();
		FrameProbe.fireDrawn = false;
		FrameProbe.useTicksLeft = levelRenderState.playerRenderState.firstPersonHandsAndItems.useItemRemainingTicks;
		FrameProbe.mapKnown = levelRenderState.playerRenderState.firstPersonHandsAndItems.hasMainHandMapData;
		FrameProbe.bodyOverlay = levelRenderState.playerRenderState.isOnFire || levelRenderState.playerRenderState.waterOverlay != null;
		FrameProbe.handsReady = levelRenderState.playerRenderState.avatarRenderState != null;
		FrameProbe.outlinesOn = levelRenderState.shouldShowEntityOutlines;
		FrameProbe.smartCull = levelRenderState.cameraRenderState.smartCull;
		FrameProbe.nausea = levelRenderState.playerRenderState.nauseaEffectIntensity;
		FrameProbe.portal = levelRenderState.playerRenderState.portalEffectIntensity;
		var rig = CameraRig.get();
		if (rig.pose() != null) {
			FrameProbe.mostPitch = Math.max(FrameProbe.mostPitch, Math.abs(rig.pose().pitch() - rig.picture().pitch()));
		}
	}
}
