package dev.orbit.settings.api;

/**
 * A mod's look in its settings screens: its accent colour (switches, checkboxes, the main button, what is picked)
 * and its background. Orbit's is red on its dark grid ({@link #ORBIT}).
 */
public final class Style {
	/** Orbit's own: red on its dark grid. */
	public static final Style ORBIT = new Style(0xFFFF2626, Background.orbit());

	private final int accent;
	private final Background background;

	private Style(int accent, Background background) {
		this.accent = (accent >>> 24) == 0 ? accent | 0xFF000000 : accent;
		this.background = background;
	}

	/** A style in this accent colour (ARGB; an alpha of 0 is taken as opaque), on Orbit's background. */
	public static Style accent(int color) {
		return new Style(color, Background.orbit());
	}

	/** This style with another background. */
	public Style background(Background background) {
		return new Style(accent, background);
	}

	public int accent() {
		return accent;
	}

	/** The accent, darker: switches and checkboxes that are on, progress still waiting. */
	public int accentDark() {
		return shade(accent, 0.72F);
	}

	/** A main button's face, and hovered. */
	public int buttonFill() {
		return shade(accent, 0.76F);
	}

	public int buttonHover() {
		return shade(accent, 0.88F);
	}

	/** Text on a main button: dark on a light accent (yellow), light otherwise. */
	public int textOnAccent() {
		int fill = buttonFill();
		int r = fill >> 16 & 0xFF;
		int g = fill >> 8 & 0xFF;
		int b = fill & 0xFF;
		return (r * 299 + g * 587 + b * 114) / 1000 > 150 ? 0xFF141416 : 0xFFECECEF;
	}

	public Background background() {
		return background;
	}

	private static int shade(int color, float factor) {
		int r = Math.min(255, Math.round((color >> 16 & 0xFF) * factor));
		int g = Math.min(255, Math.round((color >> 8 & 0xFF) * factor));
		int b = Math.min(255, Math.round((color & 0xFF) * factor));
		return color & 0xFF000000 | r << 16 | g << 8 | b;
	}
}
