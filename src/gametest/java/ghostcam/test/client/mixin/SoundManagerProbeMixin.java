package ghostcam.test.client.mixin;

import ghostcam.test.client.FrameProbe;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundManager.class)
abstract class SoundManagerProbeMixin {
	@Inject(method = "play", at = @At("HEAD"))
	private void countSong(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
		FrameProbe.sounds.add(instance.getIdentifier().getPath());
		if (instance.getSource() == SoundSource.RECORDS) {
			FrameProbe.songs++;
		}
	}
}
