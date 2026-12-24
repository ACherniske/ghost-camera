package ghostcam.client.camera;

import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.ui.PickerScreen;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** The mod's own keys, as listed under "Ghost Camera" in Controls. */
public final class Keys {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("ghostcam", "camera"));

	public static final KeyMapping TOGGLE = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.toggle", InputConstants.KEY_F6, CATEGORY));

	public static final KeyMapping PICKER = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.picker", InputConstants.KEY_J, CATEGORY));

	private static boolean toggleWasDown;

	private Keys() {
	}

	/** Loads this class, which registers the keys. */
	public static void register() {
	}

	/** Once per client tick, after Minecraft handled its own keys. */
	public static void tick() {
		boolean pressed = false;
		while (TOGGLE.consumeClick()) {
			pressed = true;
		}
		// A held key repeats, and every repeat counts as a press.
		boolean newPress = pressed && !toggleWasDown;
		toggleWasDown = TOGGLE.isDown();
		if (newPress) {
			CameraRig rig = CameraRig.get();
			if (rig.active()) {
				rig.turnOff();
			} else {
				rig.turnOn();
			}
		}
		boolean picker = false;
		while (PICKER.consumeClick()) {
			picker = true;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (picker) {
			minecraft.gui.setScreen(new PickerScreen());
		}
	}
}
