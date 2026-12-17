package dev.orbit.settings.ui;

import dev.orbit.settings.impl.UiPreferences;
import dev.orbit.settings.gfx.OrbitGraphics;

/**
 * Items of a list fading in one after another (settings entries, screenshots, cosmetics), from the top: when the
 * screen opens, and again each time it shows another part ({@link #restart}). Each frame the list calls
 * {@link #begin}, then wraps each item it draws in {@link #item} and {@link #done}.
 */
public final class Reveal {
	/** How long after the one before it an item starts, in seconds (it then comes as Motion says). */
	private static final float STEP_SECONDS = 0.03f;
	/** Past this many items, the rest start together (a long list does not keep the eye waiting). */
	private static final int MOST_STEPS = 12;

	private long start = System.nanoTime();
	private int index;
	private boolean over;

	/** Starts again: the list shows something else (another tab or section). */
	public void restart() {
		start = System.nanoTime();
		over = false;
	}

	/** Before the list draws its items, each frame. */
	public void begin() {
		index = 0;
	}

	/** How far the next item has come in, 0 to 1 (for lists that fade it themselves). */
	public float next() {
		int at = Math.min(index++, MOST_STEPS);
		if (over || !UiPreferences.get().menuAnimations()) {
			return 1;
		}
		float seconds = (System.nanoTime() - start) / 1e9f;
		if (seconds > MOST_STEPS * STEP_SECONDS + Motion.SECONDS) {
			over = true;
			return 1;
		}
		return Motion.at(seconds - at * STEP_SECONDS);
	}

	/** Starts drawing the next item, faded as far as it has come: what to give {@link #done} once it is drawn. */
	public float item() {
		return OrbitGraphics.fade(next());
	}

	/** An item is drawn. */
	public void done(float was) {
		OrbitGraphics.endFade(was);
	}
}
