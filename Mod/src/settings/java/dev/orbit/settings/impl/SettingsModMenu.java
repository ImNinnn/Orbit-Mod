package dev.orbit.settings.impl;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.orbit.settings.api.ModSettings;
import dev.orbit.settings.api.OrbitSettings;

import java.util.AbstractMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Mod Menu's Configure button for every mod with settings here (a mod's own button, if it gives one, wins). Only
 * loaded when Mod Menu is installed.
 */
public final class SettingsModMenu implements ModMenuApi {
	@Override
	public Map<String, ConfigScreenFactory<?>> getProvidedConfigScreenFactories() {
		// Mod Menu asks while mods are still starting, and reads the map later: it follows the mods registered by then.
		return new AbstractMap<>() {
			@Override
			public Set<Entry<String, ConfigScreenFactory<?>>> entrySet() {
				Set<Entry<String, ConfigScreenFactory<?>>> entries = new LinkedHashSet<>();
				for (ModSettings mod : OrbitSettings.mods()) {
					String id = mod.id();
					entries.add(new SimpleImmutableEntry<>(id, parent -> OrbitSettings.screen(id, parent)));
				}
				return entries;
			}
		};
	}
}
