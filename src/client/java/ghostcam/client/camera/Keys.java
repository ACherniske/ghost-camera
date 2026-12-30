package ghostcam.client.camera;

import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.target.Targets;
import ghostcam.client.ui.CameraHud;
import ghostcam.client.ui.NameScreen;
import ghostcam.client.ui.PickerScreen;
import ghostcam.client.ui.SettingsScreen;
import ghostcam.client.zone.ZoneEditor;
import ghostcam.core.camera.ClientSettings.Toggle;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;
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

	public static final KeyMapping DIRECTOR = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.director", InputConstants.KEY_G, CATEGORY));

	public static final KeyMapping HOLD_SHOT = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.hold_shot", InputConstants.KEY_COMMA, CATEGORY));

	public static final KeyMapping NEXT_SHOT = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.next_shot", InputConstants.KEY_PERIOD, CATEGORY));

	public static final KeyMapping NO_EYES = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.no_eyes", InputConstants.KEY_I, CATEGORY));

	public static final KeyMapping FOLLOW_ACTION = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.follow_action", InputConstants.KEY_Y, CATEGORY));

	public static final KeyMapping SAVE_CAMERA = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.save_camera", InputConstants.KEY_K, CATEGORY));

	public static final KeyMapping ZONE_CORNER = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.zone_corner", InputConstants.KEY_U, CATEGORY));

	public static final KeyMapping CLEAN_VIEW = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.clean_view", InputConstants.UNKNOWN.getValue(), CATEGORY));

	public static final KeyMapping SETTINGS = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.ghostcam.settings", InputConstants.UNKNOWN.getValue(), CATEGORY));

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
		if (pressed(DIRECTOR)) {
			AutoDirector.get().toggle();
		}
		if (pressed(HOLD_SHOT)) {
			AutoDirector.get().toggleHold();
		}
		if (pressed(NEXT_SHOT)) {
			AutoDirector.get().skip();
		}
		if (pressed(NO_EYES)) {
			AutoDirector.get().toggleEyes();
		}
		if (pressed(FOLLOW_ACTION)) {
			var settings = SettingsFile.get().settings();
			SettingsFile.get().set(settings.with(Toggle.FOLLOW_ACTION, !settings.on(Toggle.FOLLOW_ACTION)));
			SettingsFile.get().save();
			CameraFile.tell(Component.translatable(settings.on(Toggle.FOLLOW_ACTION) ? "ghostcam.director.one_player" : "ghostcam.director.follows_action"));
		}
		if (pressed(ZONE_CORNER)) {
			ZoneEditor.get().markCorner();
		}
		if (pressed(CLEAN_VIEW)) {
			CameraHud.get().toggleCleanView();
		}
		if (pressed(SETTINGS)) {
			Minecraft.getInstance().gui.setScreen(new SettingsScreen(null));
		}
		if (pressed(SAVE_CAMERA)) {
			saveCamera(rig);
		}
		if (!rig.active()) {
			// Else a slot key that is still held when the camera comes on looks like a new press.
			for (KeyMapping slot : Minecraft.getInstance().options.keyHotbarSlots) {
				wasDown(slot);
			}
		}
	}

	/** While the camera is on, the hotbar's keys show the saved cameras. */
	static void goToCameras(Options options) {
		for (int i = 0; i < options.keyHotbarSlots.length; i++) {
			if (pressed(options.keyHotbarSlots[i])) {
				CameraFile.get().goTo(i + 1);
			}
		}
	}

	private static void saveCamera(CameraRig rig) {
		if (!rig.active()) {
			CameraFile.tell(Component.translatable("ghostcam.cameras.camera_off"));
			return;
		}
		var number = CameraFile.get().cameras().freeNumber();
		if (number.isEmpty()) {
			CameraFile.tell(Component.translatable("ghostcam.cameras.full"));
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		// Taken now, as the camera may go on while the name is typed.
		var shot = CameraFile.shot(minecraft);
		minecraft.gui.setScreen(new NameScreen(Component.translatable("ghostcam.name.save"),
				Component.translatable("ghostcam.name.default", number.get()).getString(), null, name -> CameraFile.get().add(name, shot)));
	}

	/** Whether the key went down since the last tick. A held key repeats, and every repeat counts as a press. */
	private static boolean pressed(KeyMapping key) {
		boolean clicked = false;
		while (key.consumeClick()) {
			clicked = true;
		}
		return !wasDown(key) && clicked;
	}

	/** Whether the key was down at the last tick; notes whether it is now. */
	private static boolean wasDown(KeyMapping key) {
		return key.isDown() ? !HELD.add(key) : HELD.remove(key);
	}
}
