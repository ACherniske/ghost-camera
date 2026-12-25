package ghostcam.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import ghostcam.client.camera.CameraRig;
import ghostcam.core.geom.Pos;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.renderer.LevelEventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.JukeboxSong;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** A viewed zone sends every jukebox in it, so the camera can cut to one. Far ones play, but do not show their name. */
@Mixin(LevelEventHandler.class)
abstract class LevelEventHandlerMixin {
	/** How far Minecraft tells players about a jukebox. */
	@Unique
	private static final double GHOSTCAM$NAME_RANGE = 64;

	@WrapOperation(method = "playJukeboxSong", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;setNowPlaying(Lnet/minecraft/network/chat/Component;)V"))
	private void ghostcam$onlyNearNames(Hud hud, Component song, Operation<Void> show, Holder<JukeboxSong> holder, BlockPos jukebox) {
		Pos camera = CameraRig.get().pose().pos();
		if (!CameraRig.get().active() || jukebox.distToCenterSqr(camera.x(), camera.y(), camera.z()) <= GHOSTCAM$NAME_RANGE * GHOSTCAM$NAME_RANGE) {
			show.call(hud, song);
		}
	}
}
