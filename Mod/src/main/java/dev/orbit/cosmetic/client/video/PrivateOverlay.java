package dev.orbit.cosmetic.client.video;

import dev.orbit.cosmetic.client.gfx.OrbitGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * What Orbit draws for the player only (popups, friends' messages, notifications, the recording's own indicator):
 * drawn at once as usual, but while recording kept until the frame has been taken, and drawn over it then, so it is
 * on the player's screen and never in the video. Render thread.
 */
public final class PrivateOverlay {
	private static final List<Consumer<OrbitGraphics>> WAITING = new ArrayList<>();

	private PrivateOverlay() {
	}

	/** Draws now, or after the frame was taken. */
	public static void draw(OrbitGraphics graphics, Consumer<OrbitGraphics> draw) {
		if (Recorder.get().hidesOverlays()) {
			// Where it would have been drawn (a notification slides in).
			float x = graphics.originX();
			float y = graphics.originY();
			WAITING.add(later -> {
				later.push();
				later.translate(x, y);
				draw.accept(later);
				later.pop();
			});
		} else {
			draw.accept(graphics);
		}
	}

	/** The frame was taken: what waited, taken out of the list. */
	static List<Consumer<OrbitGraphics>> take() {
		List<Consumer<OrbitGraphics>> waiting = List.copyOf(WAITING);
		WAITING.clear();
		return waiting;
	}
}
