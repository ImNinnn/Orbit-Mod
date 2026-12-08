package dev.orbit.cosmetic.client.gui.ui;

import net.minecraft.client.gui.components.AbstractWidget;

/** A widget's visibility, read or set from outside it: a public field until 26.4, methods since. */
public final class Widgets {
	private Widgets() {
	}

	public static boolean visible(AbstractWidget widget) {
		//? if >=26.4 {
		/*return widget.isVisible();
		*///?} else {
		return widget.visible;
		//?}
	}

	public static void setVisible(AbstractWidget widget, boolean visible) {
		//? if >=26.4 {
		/*widget.setVisible(visible);
		*///?} else {
		widget.visible = visible;
		//?}
	}
}
