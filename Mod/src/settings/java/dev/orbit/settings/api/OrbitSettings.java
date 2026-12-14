package dev.orbit.settings.api;

import dev.orbit.settings.impl.LibraryPreferences;
import dev.orbit.settings.impl.ModListButtons;
import dev.orbit.settings.impl.UiCompat;
import dev.orbit.settings.impl.UiPreferences;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Orbit Settings API: mods describe their settings here and get screens in Orbit's look, in their own colour.
 * <p>
 * On Fabric a mod registers from its {@code "orbit_settings_api"} entrypoint ({@link OrbitSettingsEntrypoint}); on
 * Forge and NeoForge it calls {@link #mod} while the client sets up. Either way:
 * <pre>{@code
 * OrbitSettings.mod("my_mod")
 *     .style(Style.accent(0xFF4DA6FF).background(Background.solid(0xFF101820).grid()))
 *     .category("general", page -> page
 *         .toggle("enabled", () -> config.enabled, v -> config.enabled = v)
 *         .slider("strength", 0, 1, 0.05, () -> config.strength, v -> config.strength = v))
 *     .onSave(config::save);
 * }</pre>
 * Texts come from the mod's language file: {@code my_mod.settings.<id>} for a setting's name and
 * {@code my_mod.settings.<id>.description} for what it does (see {@link ModSettings#translations}).
 */
public final class OrbitSettings {
	/** The Fabric entrypoint's name. */
	public static final String ENTRYPOINT = "orbit_settings_api";

	private static final Map<String, ModSettings> MODS = new LinkedHashMap<>();
	private static boolean discovered;

	private OrbitSettings() {
	}

	/** A mod's settings, made the first time it is asked for: describe them on what this returns. */
	public static synchronized ModSettings mod(String modId) {
		return MODS.computeIfAbsent(modId, id -> {
			// The Config button in the loader's mod list (Forge, NeoForge; Mod Menu asks by itself).
			ModListButtons.offer(id);
			return new ModSettings(id);
		});
	}

	/** Every mod with settings here, in the order they came (Orbit's first when it is installed). */
	public static synchronized List<ModSettings> mods() {
		discover();
		List<ModSettings> mods = new ArrayList<>(MODS.values());
		// Without Orbit, the player's menu preferences have a page of their own, last.
		if (UiPreferences.get() instanceof LibraryPreferences library) {
			mods.add(library.page());
		}
		return mods;
	}

	public static synchronized @Nullable ModSettings get(String modId) {
		discover();
		if (modId.equals(UiPreferences.MOD_ID) && UiPreferences.get() instanceof LibraryPreferences library) {
			return library.page();
		}
		return MODS.get(modId);
	}

	/** A mod's settings screen, going back to {@code parent}. */
	public static Screen screen(String modId, @Nullable Screen parent) {
		ModSettings mod = get(modId);
		if (mod == null) {
			throw new IllegalArgumentException("No settings registered for " + modId);
		}
		return mod.screen(parent);
	}

	/** Opens a mod's settings over what is on screen now. */
	public static void open(String modId) {
		UiCompat.setScreen(screen(modId, UiCompat.screen()));
	}

	/** The mods' entrypoints, once (Fabric; Forge and NeoForge mods register themselves). */
	private static void discover() {
		if (discovered) {
			return;
		}
		discovered = true;
		//? if fabric {
		for (var container : net.fabricmc.loader.api.FabricLoader.getInstance().getEntrypointContainers(ENTRYPOINT, OrbitSettingsEntrypoint.class)) {
			try {
				container.getEntrypoint().register();
			} catch (RuntimeException | LinkageError e) {
				org.slf4j.LoggerFactory.getLogger("Orbit Settings API").error("{} could not register its settings", container.getProvider().getMetadata().getId(), e);
			}
		}
		//?}
	}
}
