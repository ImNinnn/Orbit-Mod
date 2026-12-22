package dev.orbit.settings.ui;

import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A text over several lines. Up to {@link #WHOLE} characters, its element makes room for all of it; a longer one gets
 * the room its first {@link #WHOLE} characters need (at least three lines), and what does not fit scrolls by: a pause,
 * slowly down to the end, a pause, and quickly back to the top.
 */
public final class ScrollText {
	/** How long a text can be and still always show whole. */
	private static final int WHOLE = 100;
	private static final int LEAST_LINES = 3;
	private static final double PAUSE = 3;
	/** Pixels a second, going down. */
	private static final double SPEED = 9;
	/** Seconds the way back to the top takes. */
	private static final double BACK = 0.35;
	/** Not drawn for this long (seconds), it starts over from the top. */
	private static final double GONE = 0.5;

	private final int lineHeight;
	private @Nullable Component text;
	private int width = -1;
	private List<FormattedCharSequence> lines = List.of();
	private long startedAt;
	private long drawnAt;

	public ScrollText(int lineHeight) {
		this.lineHeight = lineHeight;
	}

	/** Its lines at this width (split again only when something changed). */
	private void wrap(Font font, Component text, int width) {
		if (width != this.width || !text.equals(this.text)) {
			this.text = text;
			this.width = width;
			lines = font.split(text, Math.max(20, width));
			startedAt = System.nanoTime();
		}
	}

	/** How many lines its element should make room for. */
	public int lines(Font font, Component text, int width) {
		wrap(font, text, width);
		if (text.getString().length() <= WHOLE) {
			return lines.size();
		}
		int needed = 0;
		int[] characters = {0};
		while (needed < lines.size() && characters[0] < WHOLE) {
			lines.get(needed++).accept((index, style, codePoint) -> {
				characters[0]++;
				return true;
			});
			// (The space the line broke at.)
			characters[0]++;
		}
		return Math.min(lines.size(), Math.max(LEAST_LINES, needed));
	}

	/** Draws it in room for {@code shown} lines, scrolling when it has more. */
	public void draw(OrbitGraphics graphics, Font font, Component text, int x, int y, int width, int shown, int color) {
		wrap(font, text, width);
		if (shown <= 0) {
			return;
		}
		long now = System.nanoTime();
		if (now - drawnAt > GONE * 1e9) {
			startedAt = now;
		}
		drawnAt = now;
		if (lines.size() <= shown) {
			for (int i = 0; i < lines.size(); i++) {
				graphics.text(font, lines.get(i), x, y + i * lineHeight, color, false);
			}
			return;
		}
		// In whole pixels of the screen, finer than the GUI's own: smooth, and the letters stay sharp.
		double scale = Minecraft.getInstance().getWindow().getGuiScale();
		double down = Math.round(offset((now - startedAt) / 1e9, (lines.size() - shown) * lineHeight) * scale) / scale;
		graphics.enableScissor(x, y - 1, x + width + 1, y + shown * lineHeight);
		graphics.push();
		graphics.translate(0, (float) -down);
		for (int i = 0; i < lines.size(); i++) {
			if ((i + 1) * lineHeight > down && i * lineHeight < down + shown * lineHeight) {
				graphics.text(font, lines.get(i), x, y + i * lineHeight, color, false);
			}
		}
		graphics.pop();
		graphics.disableScissor();
	}

	/** How far down it is, this many seconds in, with {@code most} pixels to go. */
	static double offset(double seconds, double most) {
		double reading = most / SPEED;
		double t = seconds % (PAUSE + reading + PAUSE + BACK);
		if (t < PAUSE) {
			return 0;
		}
		t -= PAUSE;
		if (t < reading) {
			return t * SPEED;
		}
		t -= reading;
		if (t < PAUSE) {
			return most;
		}
		double back = (t - PAUSE) / BACK;
		return most * (1 - back * back * (3 - 2 * back));
	}
}
