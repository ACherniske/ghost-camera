package ghostcam.client.ui;

import net.minecraft.client.gui.components.AbstractWidget;

/** Whether a widget is there. */
final class Shown {
	private Shown() {
	}

	static void set(AbstractWidget widget, boolean shown) {
		//? if >=26.4 {
		/*widget.setVisible(shown);
		*///?} else {
		widget.visible = shown;
		//?}
	}

	static boolean is(AbstractWidget widget) {
		//? if >=26.4 {
		/*return widget.isVisible();
		*///?} else {
		return widget.visible;
		//?}
	}
}
