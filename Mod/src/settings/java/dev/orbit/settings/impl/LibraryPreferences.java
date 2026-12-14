package dev.orbit.settings.impl;

import dev.orbit.settings.api.ConfigFile;
import dev.orbit.settings.api.ModSettings;
import dev.orbit.settings.api.Style;
import dev.orbit.settings.ui.GridStyle;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The player's menu preferences when no mod (such as Orbit) gives them: kept in {@code config/orbit_settings_api.json}
 * and set on the library's own page in the list of mods.
 */
public final class LibraryPreferences implements UiPreferences {
	/** What the file holds. */
	public static final class Values {
		public boolean menuAnimations = true;
		public boolean vanillaButtons = false;
		public boolean gridBackground = true;
		public Grid grid = Grid.EACH_MOD;
	}

	/** The grid's movement: each mod's own choice, or the player's everywhere. */
	public enum Grid {
		EACH_MOD, STILL, MOVING
	}

	private @Nullable ConfigFile<Values> file;
	private @Nullable ModSettings page;

	/** Read on first use: the game's folder is not known when the class loads. */
	private synchronized ConfigFile<Values> file() {
		if (file == null) {
			file = ConfigFile.of(MOD_ID, Values.class, Values::new);
		}
		return file;
	}

	private Values values() {
		return file().get();
	}

	@Override
	public boolean menuAnimations() {
		return values().menuAnimations;
	}

	@Override
	public boolean vanillaButtons() {
		return values().vanillaButtons;
	}

	@Override
	public boolean gridBackground() {
		return values().gridBackground;
	}

	@Override
	public @Nullable GridStyle gridStyle() {
		Grid grid = values().grid;
		return grid == null || grid == Grid.EACH_MOD ? null : grid == Grid.STILL ? GridStyle.STILL : GridStyle.MOVING;
	}

	/** The library's page of these preferences. */
	public synchronized ModSettings page() {
		if (page == null) {
			ConfigFile<Values> file = file();
			page = ModSettings.create(MOD_ID)
				.name(Component.translatable("orbit_settings_api.settings.title"))
				.style(Style.ORBIT)
				.saves(file)
				.category("menus", menus -> {
					// What the reset buttons put back.
					Values defaults = new Values();
					menus.toggle("menu_animations", () -> file.get().menuAnimations, v -> file.get().menuAnimations = v).resetsTo(defaults.menuAnimations)
						.toggle("vanilla_buttons", () -> file.get().vanillaButtons, v -> file.get().vanillaButtons = v).resetsTo(defaults.vanillaButtons)
						.toggle("grid_background", () -> file.get().gridBackground, v -> file.get().gridBackground = v).resetsTo(defaults.gridBackground)
						.choice("grid", Grid.values(), () -> file.get().grid == null ? Grid.EACH_MOD : file.get().grid, v -> file.get().grid = v).resetsTo(defaults.grid);
				});
		}
		return page;
	}
}
