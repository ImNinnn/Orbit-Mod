package dev.orbit.cosmetic.common.content;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * What is installed in the game folder, by kind: mods, resource packs, shader packs, and Orbit's datapacks (copied
 * into each new world). Turning something off renames it with ".disabled" at the end, as launchers do (Prism, Galaxy,
 * MultiMC, the Modrinth and CurseForge apps), so they show it turned off too.
 */
public final class InstalledContent {
	public static final String DISABLED = ".disabled";
	private final Path gameDir;

	/** One installed file (or unpacked pack folder); {@code name} is its file name without ".disabled". */
	public record Item(ContentKind kind, Path path, String name, boolean enabled, boolean folder, long size, long modified) {
	}

	public InstalledContent(Path gameDir) {
		this.gameDir = gameDir;
	}

	public Path folder(ContentKind kind) {
		return gameDir.resolve(kind.folder);
	}

	/** Everything of that kind, by name. */
	public List<Item> list(ContentKind kind) throws IOException {
		Path folder = folder(kind);
		List<Item> items = new ArrayList<>();
		if (!Files.isDirectory(folder)) {
			return items;
		}
		try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
			for (Path path : entries) {
				Item item = item(kind, path);
				if (item != null) {
					items.add(item);
				}
			}
		}
		items.sort(Comparator.comparing(item -> item.name().toLowerCase(Locale.ROOT)));
		return items;
	}

	private static @Nullable Item item(ContentKind kind, Path path) throws IOException {
		String fileName = path.getFileName().toString();
		if (fileName.startsWith(".")) {
			return null;
		}
		boolean enabled = !fileName.endsWith(DISABLED);
		String name = enabled ? fileName : fileName.substring(0, fileName.length() - DISABLED.length());
		boolean folder = Files.isDirectory(path);
		String lower = name.toLowerCase(Locale.ROOT);
		boolean archive = kind == ContentKind.MOD ? lower.endsWith(".jar") : lower.endsWith(".zip") || lower.endsWith(".jar");
		// Mods are jars; packs are zips, or folders (unpacked packs).
		if (folder ? kind == ContentKind.MOD : !archive || !Files.isRegularFile(path)) {
			return null;
		}
		return new Item(kind, path, name, enabled, folder, folder ? 0 : Files.size(path), Files.getLastModifiedTime(path).toMillis());
	}

	/** Turns an item on or off (renamed with or without ".disabled"); the item as it is now. */
	public Item setEnabled(Item item, boolean enabled) throws IOException {
		if (item.enabled() == enabled) {
			return item;
		}
		Path target = item.path().resolveSibling(enabled ? item.name() : item.name() + DISABLED);
		if (Files.exists(target)) {
			throw new IOException(target.getFileName() + " already exists");
		}
		Files.move(item.path(), target);
		return new Item(item.kind(), target, item.name(), enabled, item.folder(), item.size(), item.modified());
	}

	public void delete(Item item) throws IOException {
		if (item.folder()) {
			try (var walk = Files.walk(item.path())) {
				for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
					Files.delete(path);
				}
			}
		} else {
			Files.delete(item.path());
		}
	}

	/**
	 * Puts a downloaded file in place (written next to it first, then moved, so a half-written file is never loaded).
	 * {@code replacing}: the version it updates, removed once the new one is there (the new one takes its on/off).
	 */
	public Path install(ContentKind kind, String fileName, byte[] data, @Nullable Item replacing) throws IOException {
		String safe = safeName(fileName);
		String lower = safe.toLowerCase(Locale.ROOT);
		if (kind == ContentKind.MOD ? !lower.endsWith(".jar") : !lower.endsWith(".zip") && !lower.endsWith(".jar")) {
			throw new IOException("not a " + kind.id() + " file: " + safe);
		}
		Path folder = folder(kind);
		Files.createDirectories(folder);
		boolean enabled = replacing == null || replacing.enabled();
		Path target = folder.resolve(enabled ? safe : safe + DISABLED);
		Path part = folder.resolve("." + safe + ".part");
		Files.write(part, data);
		if (replacing != null && replacing.path().equals(target)) {
			Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
			return target;
		}
		Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
		if (replacing != null) {
			delete(replacing);
		}
		return target;
	}

	/** A file name from a source, kept to a plain name (no folders, no odd characters). */
	static String safeName(String fileName) throws IOException {
		String name = fileName.replace('\\', '/');
		name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._+ ()\\[\\]-]", "_");
		if (name.isBlank() || name.startsWith(".") || name.length() > 200) {
			throw new IOException("unusable file name: " + fileName);
		}
		return name;
	}
}
