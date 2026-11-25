package dev.orbit.cosmetic.client.content;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.ConfigFileScreen;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.content.ConfigFiles;
import dev.orbit.cosmetic.common.content.ModMetadata;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A mod's settings from the Content menu: its own settings screen when it has one (and is loaded), else its config
 * files, shown as settings (or as text when they cannot be).
 */
public final class ModSettings {
	/** Each mod file's ID and name (read from the jar once), and each mod's config files. */
	private static final Map<String, ModMetadata> METADATA = new ConcurrentHashMap<>();
	private static final Map<String, List<Path>> FILES = new ConcurrentHashMap<>();
	private static final ModMetadata NONE = new ModMetadata("", "");

	private ModSettings() {
	}

	/** Looks again for config files (they appear when a mod first runs). */
	public static void forgetFiles() {
		FILES.clear();
	}

	public static @Nullable ModMetadata metadata(ContentManager.Installed mod) {
		Path path = mod.item().path();
		ModMetadata found = METADATA.computeIfAbsent(path + "@" + mod.item().modified(), key -> {
			ModMetadata read = ModMetadata.read(path);
			return read == null ? NONE : read;
		});
		return found == NONE ? null : found;
	}

	private static List<Path> files(ModMetadata mod) {
		return FILES.computeIfAbsent(mod.id(), id -> ConfigFiles.find(OrbitPlatform.configDir(), mod.id(), mod.name()));
	}

	/** Whether there is something to open for a mod: its screen (loaded mods) or a config file. */
	public static boolean available(ContentManager.Installed mod) {
		ModMetadata metadata = metadata(mod);
		return metadata != null && (OrbitPlatform.isModLoaded(metadata.id()) && OrbitPlatform.hasConfigScreen(metadata.id()) || !files(metadata).isEmpty());
	}

	/** Opens a mod's settings; false when it has none. */
	public static boolean open(Screen parent, ContentManager.Installed mod) {
		ModMetadata metadata = metadata(mod);
		if (metadata == null) {
			return false;
		}
		if (OrbitPlatform.isModLoaded(metadata.id())) {
			Screen screen = OrbitPlatform.configScreen(metadata.id(), parent);
			if (screen != null) {
				Compat.setScreen(screen);
				return true;
			}
		}
		List<Path> files = files(metadata);
		if (files.isEmpty()) {
			return false;
		}
		Compat.setScreen(new ConfigFileScreen(parent, metadata.name(), files));
		return true;
	}
}
