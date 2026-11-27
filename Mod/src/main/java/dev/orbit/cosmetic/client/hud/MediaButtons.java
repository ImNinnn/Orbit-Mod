package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.client.media.SystemMedia;

/**
 * The media component's buttons where they were last drawn (in screen pixels): clicked while a screen is open (the
 * chat, the inventory), they play, pause or skip. In game the HUD takes no clicks: the key bindings do that.
 */
final class MediaButtons {
	private static final SystemMedia.Action[] ACTIONS = {SystemMedia.Action.PREVIOUS, SystemMedia.Action.PLAY_PAUSE, SystemMedia.Action.NEXT};
	private static final int[][] SPOTS = new int[3][4];
	private static long placedAt;

	private MediaButtons() {
	}

	/** Records the buttons of a component drawn at screenX/screenY and this scale, the first at (x, y) in its pixels. */
	static void place(HudComponent component, int screenX, int screenY, float scale, int x, int y) {
		for (int i = 0; i < 3; i++) {
			int left = x - 2 + i * 13;
			SPOTS[i][0] = screenX + Math.round(left * scale);
			SPOTS[i][1] = screenY + Math.round((y - 2) * scale);
			SPOTS[i][2] = Math.round(13 * scale);
			SPOTS[i][3] = Math.round(13 * scale);
		}
		placedAt = System.currentTimeMillis();
	}

	/** A click on a screen: true when it hit a button shown just now (the click goes no further). */
	static boolean click(double mouseX, double mouseY) {
		if (System.currentTimeMillis() - placedAt > 250) {
			return false;
		}
		for (int i = 0; i < 3; i++) {
			int[] spot = SPOTS[i];
			if (mouseX >= spot[0] && mouseX < spot[0] + spot[2] && mouseY >= spot[1] && mouseY < spot[1] + spot[3]) {
				SystemMedia.control(ACTIONS[i]);
				return true;
			}
		}
		return false;
	}
}
