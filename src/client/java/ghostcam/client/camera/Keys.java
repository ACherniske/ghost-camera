package ghostcam.client.camera;

import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.target.Targets;
import ghostcam.client.ui.PickerScreen;
import java.util.HashSet;
import java.util.Set;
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

	public static final KeyMapping NEXT_TARGET = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.next_target", InputConstants.KEY_RBRACKET, CATEGORY));

	public static final KeyMapping PREVIOUS_TARGET = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.previous_target", InputConstants.KEY_LBRACKET, CATEGORY));

	public static final KeyMapping FOLLOW_MODE = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.follow_mode", InputConstants.KEY_B, CATEGORY));

	/** The keys that were down at the last tick. */
	private static final Set<KeyMapping> HELD = new HashSet<>();

	private Keys() {
	}

	/** Loads this class, which registers the keys. */
	public static void register() {
	}

	/** Once per client tick, after Minecraft handled its own keys. */
	public static void tick() {
		CameraRig rig = CameraRig.get();
		if (pressed(TOGGLE)) {
			if (rig.active()) {
				rig.turnOff();
			} else {
				rig.turnOn();
			}
		}
		if (pressed(PICKER)) {
			Minecraft.getInstance().gui.setScreen(new PickerScreen());
		}
		if (pressed(NEXT_TARGET)) {
			Targets.next();
		}
		if (pressed(PREVIOUS_TARGET)) {
			Targets.previous();
		}
		if (pressed(FOLLOW_MODE)) {
			rig.nextMode();
		}
	}

	/** Whether the key went down since the last tick. A held key repeats, and every repeat counts as a press. */
	private static boolean pressed(KeyMapping key) {
		boolean clicked = false;
		while (key.consumeClick()) {
			clicked = true;
		}
		boolean wasDown = key.isDown() ? !HELD.add(key) : HELD.remove(key);
		return clicked && !wasDown;
	}
}
