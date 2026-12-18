package dev.orbit.settings.ui;

/**
 * The one way things move in Orbit's menus (screens sliding in, buttons changing places, lists fading in): quickly at
 * first, then gently coming to rest, without a sudden start or stop.
 */
public final class Motion {
	/** How fast what moves closes in on its place, per second. */
	public static final double SPEED = 9;
	/** After this many seconds it has arrived (within a thousandth of the way). */
	public static final float SECONDS = 0.8f;

	private Motion() {
	}

	/** How far along something is, 0 to 1, this many seconds after it started. */
	public static float at(float seconds) {
		return seconds <= 0 ? 0 : seconds >= SECONDS ? 1 : 1 - (float) Math.exp(-SPEED * seconds);
	}

	/** A position that follows where it should be, for things whose place changes at any moment. */
	public static final class Follow {
		/** Not asked for this long (its screen was closed): it starts at its place again. */
		private static final long FORGET_NANOS = 500_000_000L;

		private double value = Double.NaN;
		private long last;
		/** The window's size (in GUI pixels) when last asked: a resized window moves things to their places at once. */
		private long size;

		/** Where it is this frame, given where it belongs now. */
		public double towards(double target) {
			long now = System.nanoTime();
			var window = net.minecraft.client.Minecraft.getInstance().getWindow();
			long size = (long) window.getGuiScaledWidth() << 32 | window.getGuiScaledHeight();
			boolean resized = size != this.size;
			this.size = size;
			if (Double.isNaN(value) || resized || now - last > FORGET_NANOS || !dev.orbit.settings.impl.UiPreferences.get().menuAnimations()) {
				value = target;
			} else {
				value = target + (value - target) * Math.exp(-SPEED * (now - last) / 1e9);
				if (Math.abs(value - target) < 0.25) {
					value = target;
				}
			}
			last = now;
			return value;
		}
	}
}
