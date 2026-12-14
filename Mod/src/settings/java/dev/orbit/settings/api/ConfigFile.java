package dev.orbit.settings.api;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Supplier;

/**
 * Optional saving for mods without a config of their own: a class's fields kept as JSON in the game's
 * {@code config} folder. The class needs a constructor without arguments, whose values are the defaults (a field
 * missing from the file keeps its default).
 * <pre>{@code
 * static final ConfigFile<MyConfig> CONFIG = ConfigFile.of("my_mod", MyConfig.class, MyConfig::new);
 * ...
 * OrbitSettings.mod("my_mod").saves(CONFIG)
 *     .category("general", page -> page.toggle("enabled", () -> CONFIG.get().enabled, v -> CONFIG.get().enabled = v));
 * }</pre>
 */
public final class ConfigFile<T> {
	private static final Logger LOGGER = LoggerFactory.getLogger("Orbit Settings API");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private final Path path;
	private final Class<T> type;
	private final Supplier<T> defaults;
	private T values;

	private ConfigFile(Path path, Class<T> type, Supplier<T> defaults) {
		this.path = path;
		this.type = type;
		this.defaults = defaults;
		this.values = load();
	}

	/** {@code config/<name>.json}, read now (the defaults when it does not exist yet). */
	public static <T> ConfigFile<T> of(String name, Class<T> type, Supplier<T> defaults) {
		return new ConfigFile<>(Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(name + ".json"), type, defaults);
	}

	/** The values: change them, then {@link #save}. */
	public T get() {
		return values;
	}

	public Path path() {
		return path;
	}

	/** Writes the values (all at once: a crash while saving leaves the old file whole). */
	public synchronized void save() {
		try {
			Files.createDirectories(path.getParent());
			Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
			try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
				GSON.toJson(values, type, writer);
			}
			Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			LOGGER.error("Could not save {}", path, e);
		}
	}

	/** Reads the file again, dropping unsaved changes. */
	public synchronized void reload() {
		values = load();
	}

	private T load() {
		if (!Files.exists(path)) {
			return defaults.get();
		}
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			T read = GSON.fromJson(reader, type);
			return read != null ? read : defaults.get();
		} catch (IOException | JsonParseException e) {
			// A file that does not read is kept aside rather than written over, so nothing the player wrote is lost.
			LOGGER.warn("Could not read {}, starting from the defaults (the file is kept as .broken): {}", path, e.toString());
			try {
				Files.move(path, path.resolveSibling(path.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException ignored) {
				// Then it is written over at the next save.
			}
			return defaults.get();
		}
	}
}
