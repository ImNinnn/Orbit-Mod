package dev.orbit.settings.ui;

import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.impl.UiPreferences;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * The look of Orbit's menus, taken from the Orbit website: a dark background with a faint grid, panels with thin
 * borders, and Orbit red for what matters most. Panels, tiles and buttons are shaded like vanilla's: lit along the
 * top, darker along the bottom, so they sit well next to Minecraft's own screens.
 */
public final class Theme {
	public static final int BACKGROUND = 0xFF141416;
	public static final int GRID = 0x0DFFFFFF;
	public static final int PANEL = 0xFF1C1C20;
	public static final int PANEL_2 = 0xFF232328;
	public static final int PANEL_HOVER = 0xFF2B2B31;
	public static final int BORDER = 0xFF2E2E35;
	public static final int BORDER_LIGHT = 0xFF45454F;
	public static final int TEXT = 0xFFECECEF;
	public static final int MUTED = 0xFFA3A3AD;
	public static final int FAINT = 0xFF6F6F7A;
	public static final int RED = 0xFFFF2626;
	public static final int RED_DARK = 0xFFB81B1B;
	public static final int GREEN = 0xFF7CE38B;
	public static final int YELLOW = 0xFFFFCC4D;
	public static final int BLUE = 0xFF4DA6FF;
	public static final int GOLD = 0xFFFFC23D;
	/** The dark edge around buttons, as vanilla draws them. */
	public static final int EDGE = 0xFF0A0A0C;
	/** The light edge of a hovered or focused button. */
	public static final int EDGE_HOT = 0xFFE6E6EA;

	/** Spacing of the background grid, in GUI pixels. */
	public static final int GRID_SIZE = 20;

	/** The moving grid: when it began, its nearer layer's speed (pixels a second), and that layer's crosses. */
	private static final long GRID_START = System.nanoTime();
	private static final double GRID_SPEED_X = 5;
	private static final double GRID_SPEED_Y = 1.6;
	private static final int CROSS_SIZE = 80;
	private static final int CROSS = 0x16FFFFFF;

	private Theme() {
	}

	// ---------------------------------------------------------------- the style being drawn

	/** The style of the screen being drawn (Orbit's outside the library's screens). */
	private static dev.orbit.settings.api.Style current = dev.orbit.settings.api.Style.ORBIT;

	public static dev.orbit.settings.api.Style style() {
		return current;
	}

	/** Draws what follows in a style; returns the one before, to give back here afterwards. */
	public static dev.orbit.settings.api.Style use(dev.orbit.settings.api.Style style) {
		dev.orbit.settings.api.Style was = current;
		current = style;
		return was;
	}

	/** The accent of the screen being drawn (Orbit red in Orbit's). */
	public static int accent() {
		return current.accent();
	}

	public static int accentDark() {
		return current.accentDark();
	}

	public static Identifier icon(String name) {
		return Identifier.fromNamespaceAndPath(UiPreferences.MOD_ID, "icon/" + name);
	}

	/** The full-screen background: dark with a faint grid. */
	public static void background(OrbitGraphics graphics, int width, int height) {
		background(graphics, width, height, 1);
	}

	/** The background, as see-through as {@code alpha} (0 to 1) makes it: fading in. */
	public static void background(OrbitGraphics graphics, int width, int height, float alpha) {
		background(graphics, width, height, alpha, dev.orbit.settings.api.Background.orbit());
	}

	/**
	 * A screen's solid background and its grid (a vanilla background is the screen's to draw). The player's still or
	 * moving grid wins over the one asked for; a background without a grid stays without.
	 */
	public static void background(OrbitGraphics graphics, int width, int height, float alpha, dev.orbit.settings.api.Background background) {
		graphics.fill(0, 0, width, height, faded(background.color(), alpha));
		dev.orbit.settings.api.Background.Grid asked = background.gridAsked();
		if (asked == dev.orbit.settings.api.Background.Grid.NONE) {
			return;
		}
		GridStyle player = UiPreferences.get().gridStyle();
		GridStyle style = player != null ? player : asked == dev.orbit.settings.api.Background.Grid.MOVING ? GridStyle.MOVING : GridStyle.STILL;
		grid(graphics, 0, 0, width, height, style, alpha);
	}

	/** The grid in an area: in place, or (the moving style) drifting in two layers. */
	public static void grid(OrbitGraphics graphics, int x0, int y0, int x1, int y1) {
		GridStyle player = UiPreferences.get().gridStyle();
		grid(graphics, x0, y0, x1, y1, player != null ? player : GridStyle.STILL);
	}

	/** The grid in a style of one's choice. */
	public static void grid(OrbitGraphics graphics, int x0, int y0, int x1, int y1, GridStyle style) {
		grid(graphics, x0, y0, x1, y1, style, 1);
	}

	/** The grid, as see-through as {@code alpha} (0 to 1) makes it: fading in or out. */
	public static void grid(OrbitGraphics graphics, int x0, int y0, int x1, int y1, GridStyle style, float alpha) {
		int line = faded(GRID, alpha);
		if (style == GridStyle.MOVING) {
			movingGrid(graphics, x0, y0, x1, y1, line, faded(CROSS, alpha));
			return;
		}
		for (int x = x0 - Math.floorMod(x0, GRID_SIZE); x < x1; x += GRID_SIZE) {
			if (x >= x0) {
				graphics.fill(x, y0, x + 1, y1, line);
			}
		}
		for (int y = y0 - Math.floorMod(y0, GRID_SIZE); y < y1; y += GRID_SIZE) {
			if (y >= y0) {
				graphics.fill(x0, y, x1, y + 1, line);
			}
		}
	}

	/** A colour with its alpha multiplied by {@code alpha} (0 to 1). */
	public static int faded(int color, float alpha) {
		return Math.round((color >>> 24) * Math.max(0, Math.min(1, alpha))) << 24 | color & 0xFFFFFF;
	}

	/** The moving grid, as in Galaxy's Orbit theme: the grid drifts slowly, crosses nearer than it about twice as fast. */
	private static void movingGrid(OrbitGraphics graphics, int x0, int y0, int x1, int y1, int line, int cross) {
		double seconds = (System.nanoTime() - GRID_START) / 1.0e9;
		int pixels = Math.max(1, (int) Math.round(Minecraft.getInstance().getWindow().getGuiScale()));
		graphics.enableScissor(x0, y0, x1, y1);
		drift(graphics, seconds * GRID_SPEED_X * 0.45, seconds * GRID_SPEED_Y * 0.45, GRID_SIZE, pixels, () -> {
			for (int x = Math.floorDiv(x0, GRID_SIZE) * GRID_SIZE; x <= x1 + GRID_SIZE; x += GRID_SIZE) {
				graphics.fill(x, y0 - 1, x + 1, y1 + GRID_SIZE, line);
			}
			for (int y = Math.floorDiv(y0, GRID_SIZE) * GRID_SIZE; y <= y1 + GRID_SIZE; y += GRID_SIZE) {
				graphics.fill(x0 - 1, y, x1 + GRID_SIZE, y + 1, line);
			}
		});
		drift(graphics, seconds * GRID_SPEED_X, seconds * GRID_SPEED_Y, CROSS_SIZE, pixels, () -> {
			for (int x = Math.floorDiv(x0, CROSS_SIZE) * CROSS_SIZE; x <= x1 + CROSS_SIZE; x += CROSS_SIZE) {
				for (int y = Math.floorDiv(y0, CROSS_SIZE) * CROSS_SIZE; y <= y1 + CROSS_SIZE; y += CROSS_SIZE) {
					graphics.fill(x - 3, y, x + 4, y + 1, cross);
					graphics.fill(x, y - 3, x + 1, y, cross);
					graphics.fill(x, y + 1, x + 1, y + 4, cross);
				}
			}
		});
		graphics.disableScissor();
	}

	/** Draws something that repeats every {@code size}, moved left and up, on whole pixels of the window so it stays crisp. */
	private static void drift(OrbitGraphics graphics, double x, double y, int size, int pixels, Runnable draw) {
		graphics.push();
		graphics.translate(-(float) (Math.floor(x % size * pixels) / pixels), -(float) (Math.floor(y % size * pixels) / pixels));
		draw.run();
		graphics.pop();
	}

	/** A panel with a one-pixel border, lit along its top inner edge and shaded along its bottom one. */
	public static void panel(OrbitGraphics graphics, int x, int y, int width, int height, int fill) {
		graphics.fill(x, y, x + width, y + height, fill);
		graphics.outline(x, y, width, height, BORDER);
		bevel(graphics, x + 1, y + 1, width - 2, height - 2, 1);
	}

	/**
	 * Vanilla-style shading inside a rectangle: a light line along the top and the left, and a dark band of
	 * {@code shadow} pixels along the bottom.
	 */
	public static void bevel(OrbitGraphics graphics, int x, int y, int width, int height, int shadow) {
		if (width <= 2 || height <= shadow + 1) {
			return;
		}
		graphics.fill(x, y, x + width, y + 1, 0x1FFFFFFF);
		graphics.fill(x, y + 1, x + 1, y + height - shadow, 0x12FFFFFF);
		graphics.fill(x, y + height - shadow, x + width, y + height, 0x59000000);
	}

	/** A colour made lighter ({@code factor} above 1) or darker, keeping its alpha. */
	public static int shade(int color, float factor) {
		int r = Math.min(255, Math.round((color >> 16 & 0xFF) * factor));
		int g = Math.min(255, Math.round((color >> 8 & 0xFF) * factor));
		int b = Math.min(255, Math.round((color & 0xFF) * factor));
		return color & 0xFF000000 | r << 16 | g << 8 | b;
	}

	public static void panel(OrbitGraphics graphics, int x, int y, int width, int height) {
		panel(graphics, x, y, width, height, PANEL);
	}

	/** The settings' on/off switch, 20 by 10: in the accent when on. */
	public static void toggleSwitch(OrbitGraphics graphics, int x, int y, boolean on) {
		graphics.fill(x, y, x + 20, y + 10, on ? accentDark() : PANEL_2);
		graphics.outline(x, y, 20, 10, on ? accent() : BORDER_LIGHT);
		graphics.fill(on ? x + 11 : x + 1, y + 1, on ? x + 19 : x + 9, y + 9, on ? TEXT : FAINT);
	}

	/**
	 * A progress bar (downloads): {@code fraction} from 0 to 1 filled in the accent; below 0 (waiting for its turn) a
	 * stripe going back and forth.
	 */
	public static void progressBar(OrbitGraphics graphics, int x, int y, int width, int height, float fraction) {
		graphics.fill(x, y, x + width, y + height, PANEL_2);
		graphics.outline(x, y, width, height, BORDER_LIGHT);
		if (fraction <= 0) {
			int stripe = Math.max(6, width / 5);
			long phase = System.currentTimeMillis() / 12 % (2L * (width - 2 - stripe));
			int at = (int) (phase < width - 2 - stripe ? phase : 2L * (width - 2 - stripe) - phase);
			graphics.fill(x + 1 + at, y + 1, x + 1 + at + stripe, y + height - 1, accentDark());
			return;
		}
		graphics.fill(x + 1, y + 1, x + 1 + Math.round((width - 2) * Math.min(1f, fraction)), y + height - 1, accent());
	}

	/** A 10x10 checkbox. */
	public static void checkbox(OrbitGraphics graphics, int x, int y, boolean checked, boolean hot) {
		graphics.fill(x, y, x + 10, y + 10, hot ? TEXT : BORDER_LIGHT);
		graphics.fill(x + 1, y + 1, x + 9, y + 9, checked ? accentDark() : PANEL_2);
		if (checked) {
			icon(graphics, "check_small", x, y, TEXT);
		}
	}

	/** A 9x9 icon, tinted. */
	private static final Identifier VANILLA_BUTTON = Identifier.withDefaultNamespace("widget/button");
	private static final Identifier VANILLA_BUTTON_HOT = Identifier.withDefaultNamespace("widget/button_highlighted");
	private static final Identifier VANILLA_BUTTON_OFF = Identifier.withDefaultNamespace("widget/button_disabled");

	/**
	 * A button's face: Minecraft's button texture when the player chose it in the settings (tinted with
	 * {@code tint}, white for none), or Orbit's flat one in {@code fill} with an edge. Returns whether it was
	 * Minecraft's.
	 */
	public static boolean buttonFace(OrbitGraphics graphics, int x, int y, int width, int height, boolean active, boolean hot, int fill, int tint) {
		if (UiPreferences.get().vanillaButtons()) {
			Identifier sprite = !active ? VANILLA_BUTTON_OFF : hot ? VANILLA_BUTTON_HOT : VANILLA_BUTTON;
			graphics.sprite(sprite, x, y, width, height, active ? tint : -1);
			return true;
		}
		graphics.fill(x, y, x + width, y + height, active && hot ? EDGE_HOT : EDGE);
		graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, fill);
		return false;
	}

	/** A raised button's face as Orbit's secondary buttons have it, whichever button texture the settings choose. */
	public static void raisedButton(OrbitGraphics graphics, int x, int y, int width, int height, boolean active, boolean hot) {
		int fill = !active ? PANEL_2 : hot ? 0xFF42424B : 0xFF34343C;
		graphics.fill(x, y, x + width, y + height, active && hot ? EDGE_HOT : EDGE);
		graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, fill);
		if (active) {
			graphics.fill(x + 1, y + 1, x + width - 1, y + 2, shade(fill, 1.35F));
			graphics.fill(x + 1, y + 2, x + 2, y + height - 3, shade(fill, 1.15F));
			graphics.fill(x + 1, y + height - 3, x + width - 1, y + height - 1, shade(fill, 0.62F));
		}
	}

	/** A dashed frame: two pixels drawn, two left out, all around. */
	public static void dashed(OrbitGraphics graphics, int x, int y, int width, int height, int color) {
		for (int i = 0; i < width; i += 4) {
			int end = Math.min(i + 2, width);
			graphics.fill(x + i, y, x + end, y + 1, color);
			graphics.fill(x + i, y + height - 1, x + end, y + height, color);
		}
		for (int i = 0; i < height; i += 4) {
			int end = Math.min(i + 2, height);
			graphics.fill(x, y + i, x + 1, y + end, color);
			graphics.fill(x + width - 1, y + i, x + width, y + end, color);
		}
	}

	/** A box with its corners cut by one bubble pixel ({@code unit} GUI pixels): message cards. */
	public static void round(OrbitGraphics graphics, int x, int y, int width, int height, int color, int unit) {
		graphics.fill(x + unit, y, x + width - unit, y + height, color);
		graphics.fill(x, y + unit, x + unit, y + height - unit, color);
		graphics.fill(x + width - unit, y + unit, x + width, y + height - unit, color);
	}

	/**
	 * A speech bubble: a box with corners cut by one bubble pixel ({@code unit} GUI pixels), except at the bottom on
	 * the speaker's side, where one more pixel points out (right for {@code right}, else left).
	 */
	public static void bubble(OrbitGraphics graphics, int x, int y, int width, int height, int color, int unit, boolean right) {
		graphics.fill(x + unit, y, x + width - unit, y + height - unit, color);
		graphics.fill(x, y + unit, x + width, y + height - unit, color);
		if (right) {
			graphics.fill(x + unit, y + height - unit, x + width + unit, y + height, color);
		} else {
			graphics.fill(x - unit, y + height - unit, x + width - unit, y + height, color);
		}
	}

	/** A filled box with its corner pixels cut off, such as a message bubble. */
	public static void round(OrbitGraphics graphics, int x, int y, int width, int height, int color) {
		graphics.fill(x + 1, y, x + width - 1, y + height, color);
		graphics.fill(x, y + 1, x + 1, y + height - 1, color);
		graphics.fill(x + width - 1, y + 1, x + width, y + height - 1, color);
	}

	public static void icon(OrbitGraphics graphics, String name, int x, int y, int color) {
		graphics.sprite(icon(name), x, y, 9, 9, color);
	}

	/** A gradient from left to right (Minecraft's own gradient goes from top to bottom), in 2-pixel strips. */
	public static void hGradient(OrbitGraphics graphics, int x0, int y0, int x1, int y1, int left, int right) {
		int width = x1 - x0;
		for (int x = 0; x < width; x += 2) {
			float t = width <= 2 ? 1 : x / (float) (width - 2);
			graphics.fill(x0 + x, y0, Math.min(x1, x0 + x + 2), y1, mix(left, right, t));
		}
	}

	/** A horizontal line with an optional label in its middle, like the website's section rules. */
	public static void separator(OrbitGraphics graphics, Font font, int x, int y, int width, Component label) {
		if (label == null) {
			graphics.fill(x, y, x + width, y + 1, BORDER);
			return;
		}
		int textWidth = font.width(label);
		int center = x + width / 2;
		int gap = 6;
		graphics.fill(x, y, center - textWidth / 2 - gap, y + 1, BORDER);
		graphics.fill(center + (textWidth + 1) / 2 + gap, y, x + width, y + 1, BORDER);
		graphics.text(font, label, center - textWidth / 2, y - 4, MUTED, false);
	}

	/** Text cut to a width, with an ellipsis. */
	public static FormattedCharSequence clip(Font font, Component text, int width) {
		if (font.width(text) <= width) {
			return text.getVisualOrderText();
		}
		String ellipsis = "...";
		String plain = text.getString();
		int keep = Math.max(0, font.plainSubstrByWidth(plain, Math.max(0, width - font.width(ellipsis))).length());
		return Component.literal(plain.substring(0, keep) + ellipsis).withStyle(text.getStyle()).getVisualOrderText();
	}

	/** Mixes two ARGB colors. */
	/** Whether a colour is light (text in it gets a shadow; text on it is dark). */
	public static boolean isLight(int color) {
		return ((color >> 16 & 0xFF) * 299 + (color >> 8 & 0xFF) * 587 + (color & 0xFF) * 114) / 1000 > 128;
	}

	public static int mix(int a, int b, float t) {
		int alpha = Math.round(((a >>> 24) & 0xFF) * (1 - t) + ((b >>> 24) & 0xFF) * t);
		int red = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
		int green = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
		int blue = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
		return alpha << 24 | red << 16 | green << 8 | blue;
	}

	public static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
	}
}
