package ghostcam.test.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.KeyEvent;

/** What Minecraft's versions do in different ways with the widgets of a screen. */
final class Widgets {
	private Widgets() {
	}

	static boolean visible(AbstractWidget widget) {
		//? if >=26.4 {
		/*return widget.isVisible();
		*///?} else {
		return widget.visible;
		//?}
	}

	/** The Enter key. */
	static KeyEvent enter() {
		//? if >=26.4 {
		/*return new KeyEvent(InputConstants.KEY_RETURN, 0, 0, false);
		*///?} else {
		return new KeyEvent(InputConstants.KEY_RETURN, 0, 0);
		//?}
	}
}
