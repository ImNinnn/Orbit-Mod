package dev.orbit.cosmetic.client.gui;

/**
 * Where the Orbit team's message box stands on the main menu. Minecraft's menu and the lobby put it in different
 * places; when the menus switch it glides from one to the other instead of jumping. Main thread only.
 */
public final class AnnouncementGlide {
	/** How fast it closes in on its place, per second (about a third of a second to arrive). */
	private static final double SPEED = 9;
	/** Not drawn for this long (the menu was closed): it starts where it belongs. */
	private static final long FORGET_NANOS = 500_000_000L;

	private static double x = Double.NaN;
	private static double y;
	private static long last;

	private AnnouncementGlide() {
	}

	/** Where to draw the box this frame, {x, y}, given where it belongs now. */
	public static int[] at(int targetX, int targetY) {
		long now = System.nanoTime();
		if (Double.isNaN(x) || now - last > FORGET_NANOS) {
			x = targetX;
			y = targetY;
		} else {
			double keep = Math.exp(-SPEED * (now - last) / 1.0e9);
			x = targetX + (x - targetX) * keep;
			y = targetY + (y - targetY) * keep;
			if (Math.abs(x - targetX) < 0.5 && Math.abs(y - targetY) < 0.5) {
				x = targetX;
				y = targetY;
			}
		}
		last = now;
		return new int[] {(int) Math.round(x), (int) Math.round(y)};
	}
}
