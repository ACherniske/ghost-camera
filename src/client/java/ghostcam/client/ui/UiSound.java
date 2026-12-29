package ghostcam.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;

/** A sound that only this player hears, as loud wherever the camera is. */
final class UiSound {
	private UiSound() {
	}

	static void play(SoundEvent sound) {
		play(Holder.direct(sound));
	}

	static void play(Holder<SoundEvent> sound) {
		//? if >=26.4 {
		/*var instance = SimpleSoundInstance.forUI(sound);
		*///?} else {
		var instance = SimpleSoundInstance.forUI(sound, 1);
		//?}
		Minecraft.getInstance().getSoundManager().play(instance);
	}
}
