package dev.orbit.cosmetic.client.gui;

import dev.orbit.settings.ui.Motion;

/**
 * Where the Orbit team's message box stands on the main menu. Minecraft's menu and the lobby put it in different
 * places; when the menus switch it glides from one to the other instead of jumping. Main thread only.
 */
public final class AnnouncementGlide {
	private static final Motion.Follow X = new Motion.Follow();
	private static final Motion.Follow Y = new Motion.Follow();

	private AnnouncementGlide() {
	}

	/** Where to draw the box this frame, {x, y}, given where it belongs now. */
	public static int[] at(int targetX, int targetY) {
		return new int[] {(int) Math.round(X.towards(targetX)), (int) Math.round(Y.towards(targetY))};
	}
}
