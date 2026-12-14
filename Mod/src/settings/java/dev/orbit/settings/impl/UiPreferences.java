package dev.orbit.settings.impl;

import dev.orbit.settings.ui.GridStyle;

/**
 * The player's own choices about menus, which win over a mod's style: animations, Minecraft's button texture, the
 * grid behind screens and how it moves. With Orbit installed they are Orbit's settings (Orbit hands them over at
 * start); without it, the library's own ({@link LibraryPreferences}, in {@code config/orbit_settings_api.json}).
 */
public interface UiPreferences {
	/** The library's mod id: the namespace of its icons. */
	String MOD_ID = "orbit_settings_api";

	/** Screens open and switch with a little movement, and lists scroll smoothly. */
	default boolean menuAnimations() {
		return true;
	}

	/** Buttons use Minecraft's own texture instead of Orbit's flat look. */
	default boolean vanillaButtons() {
		return false;
	}

	/** Screens have a grid behind them; off shows Minecraft's own menu background. */
	default boolean gridBackground() {
		return true;
	}

	/** The grid still or moving wherever a screen has one, or null to leave it to each mod. */
	default @org.jspecify.annotations.Nullable GridStyle gridStyle() {
		return null;
	}

	static UiPreferences get() {
		return Holder.preferences;
	}

	/** Where the preferences come from (Orbit calls this once, as it starts). */
	static void set(UiPreferences preferences) {
		Holder.preferences = preferences;
	}

	/** Whether these are the library's own preferences (no other mod, such as Orbit, gives them). */
	static boolean own() {
		return Holder.preferences instanceof LibraryPreferences;
	}

	final class Holder {
		private static volatile UiPreferences preferences = new LibraryPreferences();

		private Holder() {
		}
	}
}
