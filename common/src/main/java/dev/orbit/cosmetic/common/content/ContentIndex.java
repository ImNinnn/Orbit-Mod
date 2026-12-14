package dev.orbit.cosmetic.common.content;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.common.util.Json;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

/**
 * What Orbit knows about installed files, kept between starts: each file's hashes (read again only when its size or
 * date changes), what a source says it is (project, version, name, icon), when that was last asked, and whether the
 * player hides it from the mod lists friends and party members see.
 */
public final class ContentIndex {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	/**
	 * How long a file no source knew stays unknown before it is asked about again. Short: a jar is often put in the
	 * mods folder minutes before its version is published (a studio's own mods on Gravity), and one question for all
	 * unknown files costs little.
	 */
	public static final long RECHECK_UNKNOWN_MS = 5L * 60 * 1000;
	private final Path file;
	private final Map<String, Entry> entries = new HashMap<>();

	/** One file, by kind and name (without ".disabled"). */
	public static final class Entry {
		public long size;
		public long modified;
		public @Nullable String sha1;
		public long fingerprint;
		public @Nullable String source;
		public @Nullable String projectId;
		public @Nullable String versionId;
		public @Nullable String title;
		public @Nullable String version;
		public @Nullable String iconUrl;
		/** The project's categories (Modrinth's names, CurseForge's), null when not asked yet. */
		public java.util.@Nullable List<String> categories;
		/** When the sources were last asked about this file (0: never). */
		public long checked;
		/** Hidden from the mod lists others see. */
		public boolean hidden;

		public boolean known() {
			return projectId != null;
		}
	}

	public ContentIndex(Path file) {
		this.file = file;
		load();
	}

	private static String key(ContentKind kind, String name) {
		return kind.id() + "/" + name;
	}

	/** The entry for an installed item; its hashes and identity are dropped when the file changed. */
	public synchronized Entry entry(InstalledContent.Item item) {
		Entry entry = entries.computeIfAbsent(key(item.kind(), item.name()), key -> new Entry());
		if (entry.size != item.size() || entry.modified != item.modified()) {
			boolean hidden = entry.hidden;
			entry = new Entry();
			entry.hidden = hidden;
			entry.size = item.size();
			entry.modified = item.modified();
			entries.put(key(item.kind(), item.name()), entry);
		}
		return entry;
	}

	/** Forgets files that are no longer installed (their hidden flag too). */
	public synchronized void retain(ContentKind kind, java.util.Collection<InstalledContent.Item> items) {
		java.util.Set<String> keep = new java.util.HashSet<>();
		items.forEach(item -> keep.add(key(item.kind(), item.name())));
		entries.keySet().removeIf(key -> key.startsWith(kind.id() + "/") && !keep.contains(key));
	}

	/** Records what a source said about a file (null: no source knows it). */
	public synchronized void identified(Entry entry, @Nullable ContentVersion version, @Nullable ContentProject project, long now) {
		entry.checked = now;
		if (version == null) {
			return;
		}
		entry.source = version.source();
		entry.projectId = version.projectId();
		entry.versionId = version.id();
		entry.version = version.versionNumber();
		if (project != null) {
			entry.title = project.title();
			entry.iconUrl = project.iconUrl();
			entry.categories = project.categories();
		}
	}

	private void load() {
		try {
			if (!Files.isRegularFile(file)) {
				return;
			}
			JsonElement root = Json.parseLenient(Files.readString(file), 16);
			if (root.isJsonObject() && root.getAsJsonObject().get("files") instanceof JsonObject files) {
				for (Map.Entry<String, JsonElement> entry : files.entrySet()) {
					entries.put(entry.getKey(), GSON.fromJson(entry.getValue(), Entry.class));
				}
			}
		} catch (IOException | RuntimeException e) {
			entries.clear();
		}
	}

	public synchronized void save() throws IOException {
		JsonObject files = new JsonObject();
		entries.forEach((key, entry) -> files.add(key, GSON.toJsonTree(entry)));
		JsonObject root = new JsonObject();
		root.add("files", files);
		Files.createDirectories(file.getParent());
		Path part = file.resolveSibling(file.getFileName() + ".part");
		Files.writeString(part, GSON.toJson(root));
		Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
	}
}
