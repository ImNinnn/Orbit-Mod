package dev.orbit.cosmetic.common.content;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A mod's config files in the config folder, found by name: "sodium-options.json" for Sodium, "create-client.toml"
 * for Create, everything in "config/xaero/" for Xaero's maps. A file belongs to a mod when its name starts with the
 * mod's ID (or name), followed only by words such as "client" or "options"; so "sodium-extra-options.json" is Sodium
 * Extra's, not Sodium's.
 */
public final class ConfigFiles {
	private static final Set<String> EXTENSIONS = Set.of("json", "json5", "jsonc", "toml", "properties", "txt", "ini", "cfg", "yml", "yaml", "conf");
	/** Words a config file's name may add after the mod's ID. */
	private static final Set<String> EXTRA_WORDS = Set.of("client", "common", "server", "options", "option", "config", "configs", "configuration", "settings",
		"setting", "mod", "general", "main", "prefs", "preferences", "default", "defaults", "user", "fabric", "forge", "neoforge", "quilt", "mixin", "mixins");
	private static final int MAX_DEPTH = 3;

	private ConfigFiles() {
	}

	/** The files that look like the mod's config, the closest names first. */
	public static List<Path> find(Path configFolder, String modId, String modName) {
		List<String> idWords = words(modId);
		List<String> nameWords = words(modName);
		List<Path> found = new ArrayList<>();
		if (!Files.isDirectory(configFolder) || idWords.isEmpty()) {
			return found;
		}
		try (Stream<Path> paths = Files.walk(configFolder, MAX_DEPTH)) {
			paths.filter(Files::isRegularFile).filter(ConfigFiles::isConfig).forEach(path -> {
				if (belongs(configFolder.relativize(path), idWords, nameWords)) {
					found.add(path);
				}
			});
		} catch (IOException | RuntimeException e) {
			return found;
		}
		found.sort(Comparator.comparingInt((Path path) -> configFolder.relativize(path).getNameCount()).thenComparing(Path::toString));
		return found;
	}

	private static boolean isConfig(Path path) {
		String name = path.getFileName().toString();
		int dot = name.lastIndexOf('.');
		return dot > 0 && EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT)) && !name.startsWith(".");
	}

	/** A file of the mod: in a folder named after it, or named after it. */
	private static boolean belongs(Path relative, List<String> idWords, List<String> nameWords) {
		for (int i = 0; i < relative.getNameCount() - 1; i++) {
			List<String> folder = words(relative.getName(i).toString());
			if (folder.equals(idWords) || !nameWords.isEmpty() && folder.equals(nameWords) || joined(folder).equals(joined(idWords))) {
				return true;
			}
		}
		String fileName = relative.getFileName().toString();
		List<String> file = words(fileName.substring(0, fileName.lastIndexOf('.')));
		return startsWith(file, idWords) || nameWords.size() > 0 && startsWith(file, nameWords) || startsJoined(file, idWords);
	}

	/** The name's words start with the mod's, and the rest are words such as "client". */
	private static boolean startsWith(List<String> file, List<String> mod) {
		if (file.size() < mod.size() || !file.subList(0, mod.size()).equals(mod)) {
			return false;
		}
		return EXTRA_WORDS.containsAll(file.subList(mod.size(), file.size()));
	}

	/** "xaerominimap" for "xaero_minimap": the same words written together. */
	private static boolean startsJoined(List<String> file, List<String> mod) {
		if (file.isEmpty()) {
			return false;
		}
		String id = joined(mod);
		return id.length() >= 4 && file.get(0).equals(id) && EXTRA_WORDS.containsAll(file.subList(1, file.size()));
	}

	private static String joined(List<String> words) {
		return String.join("", words);
	}

	/** Lower-case words of a name ("Xaero's Minimap" and "xaero-minimap" alike). */
	static List<String> words(String text) {
		List<String> words = new ArrayList<>();
		for (String word : text.replace("'s", "").split("[^A-Za-z0-9]+")) {
			if (!word.isEmpty()) {
				words.add(word.toLowerCase(Locale.ROOT));
			}
		}
		return words;
	}
}
