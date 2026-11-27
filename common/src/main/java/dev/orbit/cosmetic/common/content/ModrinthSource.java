package dev.orbit.cosmetic.common.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.common.util.Json;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Modrinth's API (v2), and Gravity's catalogue on Orbit Cloud, which answers in the same shapes: search, a project's
 * versions, projects by ID, and versions by file hash.
 */
public final class ModrinthSource implements ContentSource {
	private static final int MAX_DEPTH = 64;
	private final String id;
	private final String base;
	private final String site;
	private final ContentHttp http;

	/**
	 * @param base the API's address, such as https://api.modrinth.com/v2
	 * @param site where project pages are, such as https://modrinth.com (null: no page links)
	 */
	public ModrinthSource(String id, String base, @Nullable String site, ContentHttp http) {
		this.id = id;
		this.base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
		this.site = site;
		this.http = http;
	}

	public static ModrinthSource modrinth(ContentHttp http) {
		return new ModrinthSource("modrinth", "https://api.modrinth.com/v2", "https://modrinth.com", http);
	}

	/** Gravity Studios' catalogue (Orbit and the studio's other projects), on Orbit Cloud. */
	public static ModrinthSource gravity(String orbitCloud, ContentHttp http) {
		return new ModrinthSource("gravity", orbitCloud + "/v1/catalog", null, http);
	}

	@Override
	public String id() {
		return id;
	}

	@Override
	public SearchPage search(String text, ContentKind kind, ContentFilter filter, int offset, int limit) throws IOException {
		JsonArray facets = new JsonArray();
		facets.add(facet("project_type:" + kind.modrinthType));
		facets.add(facet("versions:" + filter.minecraft));
		// Mods: the mod loader; shaders: the shader loader (both are categories in Modrinth's search).
		if (filter.loader != null && (kind == ContentKind.MOD || kind == ContentKind.SHADER)) {
			facets.add(facet("categories:" + filter.loader));
		}
		for (String category : filter.categories) {
			facets.add(facet("categories:" + category));
		}
		if (filter.client) {
			facets.add(facets("client_side:required", "client_side:optional"));
		}
		if (filter.server) {
			facets.add(facets("server_side:required", "server_side:optional"));
		}
		// Gravity's catalogue (all open source, no disclosures) knows no more than these.
		if (id.equals("modrinth")) {
			if (filter.openSource) {
				facets.add(facet("open_source:true"));
			}
			for (String exclusion : filter.exclusions) {
				facets.add(facet("disclosure_types!=" + exclusion));
			}
		}
		String sort = filter.sort == ContentFilter.Sort.RELEVANCE && text.isBlank() ? "downloads" : filter.sort.modrinth;
		String url = base + "/search?query=" + encode(text) + "&facets=" + encode(facets.toString()) + "&offset=" + offset + "&limit=" + limit + "&index=" + sort;
		JsonObject body = object(http.get(URI.create(url), Map.of()));
		List<ContentProject> hits = new ArrayList<>();
		for (JsonElement element : array(body, "hits")) {
			JsonObject hit = element.getAsJsonObject();
			String projectId = text(hit, "project_id", "");
			String slug = text(hit, "slug", projectId);
			hits.add(new ContentProject(id, projectId, slug, text(hit, "title", slug), text(hit, "author", ""), text(hit, "description", ""),
				nullableText(hit, "icon_url"), number(hit, "downloads"), kind, page(kind, slug), categories(hit)));
		}
		return new SearchPage(hits, (int) number(body, "total_hits"));
	}

	/**
	 * The loader a version must list. Modrinth names packs' "loaders" too: a project with mod and datapack versions
	 * (VeinMiner) is told apart by "datapack", and resource packs list "minecraft". Shaders list the mod that loads
	 * them (Iris, OptiFine...), any of which is fine.
	 */
	private static @Nullable String versionLoader(ContentKind kind, ContentQuery game) {
		switch (kind) {
			case DATAPACK:
				return "datapack";
			case RESOURCE_PACK:
				return "minecraft";
			default:
				return game.loaderFor(kind);
		}
	}

	@Override
	public List<ContentVersion> versions(String projectId, ContentKind kind, @Nullable ContentQuery game) throws IOException {
		StringBuilder url = new StringBuilder(base + "/project/" + encode(projectId) + "/version");
		if (game != null) {
			url.append("?game_versions=").append(encode(list(game.minecraft())));
			String loader = versionLoader(kind, game);
			if (loader != null) {
				url.append("&loaders=").append(encode(list(loader)));
			}
		}
		List<ContentVersion> versions = new ArrayList<>();
		for (JsonElement element : Json.parseLenient(http.get(URI.create(url.toString()), Map.of()), MAX_DEPTH).getAsJsonArray()) {
			versions.add(version(element.getAsJsonObject()));
		}
		versions.sort((a, b) -> Long.compare(b.published(), a.published()));
		return versions;
	}

	/** Minecraft's versions, newest first: releases, or every snapshot too. */
	public List<String> gameVersions(boolean snapshots) throws IOException {
		List<String> out = new ArrayList<>();
		for (JsonElement element : Json.parseLenient(http.get(URI.create(base + "/tag/game_version"), Map.of()), MAX_DEPTH).getAsJsonArray()) {
			JsonObject version = element.getAsJsonObject();
			if (snapshots || text(version, "version_type", "").equals("release")) {
				out.add(text(version, "version", "?"));
			}
		}
		return out;
	}

	@Override
	public List<ContentCategory> categories(ContentKind kind) throws IOException {
		List<ContentCategory> out = new ArrayList<>();
		for (JsonElement element : Json.parseLenient(http.get(URI.create(base + "/tag/category"), Map.of()), MAX_DEPTH).getAsJsonArray()) {
			JsonObject category = element.getAsJsonObject();
			// Modrinth also lists resolutions and features here: the categories proper only.
			if (kind.modrinthType.equals(text(category, "project_type", "")) && text(category, "header", "categories").equals("categories")) {
				String name = text(category, "name", "");
				out.add(new ContentCategory(name, text(category, "display_name", capitalized(name))));
			}
		}
		out.sort(java.util.Comparator.comparing(ContentCategory::name));
		return out;
	}

	private static String capitalized(String name) {
		String spaced = name.replace('-', ' ');
		return spaced.isEmpty() ? spaced : Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
	}

	@Override
	public Map<String, ContentProject> projects(Collection<String> ids, ContentKind kind) throws IOException {
		Map<String, ContentProject> found = new LinkedHashMap<>();
		if (ids.isEmpty()) {
			return found;
		}
		JsonArray list = new JsonArray();
		ids.forEach(list::add);
		for (JsonElement element : Json.parseLenient(http.get(URI.create(base + "/projects?ids=" + encode(list.toString())), Map.of()), MAX_DEPTH).getAsJsonArray()) {
			JsonObject project = element.getAsJsonObject();
			String projectId = text(project, "id", "");
			String slug = text(project, "slug", projectId);
			ContentKind actual = kindOf(text(project, "project_type", kind.modrinthType), kind);
			found.put(projectId, new ContentProject(id, projectId, slug, text(project, "title", slug), "", text(project, "description", ""),
				nullableText(project, "icon_url"), number(project, "downloads"), actual, page(actual, slug), categories(project)));
		}
		return found;
	}

	@Override
	public Map<String, ContentVersion> identify(Collection<FileHashes> files) throws IOException {
		Map<String, ContentVersion> found = new LinkedHashMap<>();
		if (files.isEmpty()) {
			return found;
		}
		JsonObject request = new JsonObject();
		JsonArray hashes = new JsonArray();
		files.forEach(file -> hashes.add(file.sha1()));
		request.add("hashes", hashes);
		request.addProperty("algorithm", "sha1");
		JsonObject body = object(http.postJson(URI.create(base + "/version_files"), request.toString(), Map.of()));
		for (Map.Entry<String, JsonElement> entry : body.entrySet()) {
			if (entry.getValue().isJsonObject()) {
				found.put(entry.getKey(), version(entry.getValue().getAsJsonObject()));
			}
		}
		return found;
	}

	/** The newest version for this game of each installed file, by SHA-1 (an update when it is not the file's own). */
	public Map<String, ContentVersion> latest(Collection<String> sha1s, ContentKind kind, ContentQuery game) throws IOException {
		Map<String, ContentVersion> found = new LinkedHashMap<>();
		if (sha1s.isEmpty()) {
			return found;
		}
		JsonObject request = new JsonObject();
		JsonArray hashes = new JsonArray();
		sha1s.forEach(hashes::add);
		request.add("hashes", hashes);
		request.addProperty("algorithm", "sha1");
		JsonArray versions = new JsonArray();
		versions.add(game.minecraft());
		request.add("game_versions", versions);
		String loader = versionLoader(kind, game);
		if (loader != null) {
			JsonArray loaders = new JsonArray();
			loaders.add(loader);
			request.add("loaders", loaders);
		}
		JsonObject body = object(http.postJson(URI.create(base + "/version_files/update"), request.toString(), Map.of()));
		for (Map.Entry<String, JsonElement> entry : body.entrySet()) {
			if (entry.getValue().isJsonObject()) {
				found.put(entry.getKey(), version(entry.getValue().getAsJsonObject()));
			}
		}
		return found;
	}

	private ContentVersion version(JsonObject json) {
		List<ContentVersion.File> files = new ArrayList<>();
		for (JsonElement element : array(json, "files")) {
			JsonObject file = element.getAsJsonObject();
			JsonObject hashes = file.has("hashes") && file.get("hashes").isJsonObject() ? file.getAsJsonObject("hashes") : new JsonObject();
			files.add(new ContentVersion.File(nullableText(file, "url"), text(file, "filename", "file"), nullableText(hashes, "sha1"), number(file, "size"),
				file.has("primary") && file.get("primary").getAsBoolean()));
		}
		List<ContentVersion.Dependency> dependencies = new ArrayList<>();
		for (JsonElement element : array(json, "dependencies")) {
			JsonObject dependency = element.getAsJsonObject();
			String type = text(dependency, "dependency_type", "");
			if (type.equals("required") || type.equals("optional")) {
				dependencies.add(new ContentVersion.Dependency(nullableText(dependency, "project_id"), nullableText(dependency, "version_id"), type.equals("required")));
			}
		}
		long published = 0;
		try {
			published = Instant.parse(text(json, "date_published", "1970-01-01T00:00:00Z")).toEpochMilli();
		} catch (RuntimeException ignored) {
			// no date: oldest
		}
		return new ContentVersion(id, text(json, "project_id", ""), text(json, "id", ""), text(json, "name", ""), text(json, "version_number", ""),
			strings(json, "game_versions"), strings(json, "loaders"), files, dependencies, published, text(json, "version_type", ContentFilter.RELEASE));
	}

	/** Modrinth lists loaders among a project's categories: the categories proper only. */
	private static final java.util.Set<String> NOT_CATEGORIES = java.util.Set.of("fabric", "forge", "neoforge", "quilt", "liteloader", "modloader", "rift",
		"minecraft", "datapack", "iris", "optifine", "canvas", "vanilla", "bukkit", "paper", "spigot", "folia", "purpur", "sponge", "velocity", "bungeecord",
		"waterfall");

	private static List<String> categories(JsonObject project) {
		List<String> out = new ArrayList<>();
		for (String category : strings(project, "categories")) {
			if (!NOT_CATEGORIES.contains(category)) {
				out.add(category);
			}
		}
		return out;
	}

	private @Nullable String page(ContentKind kind, String slug) {
		return site == null ? null : site + "/" + kind.modrinthType + "/" + slug;
	}

	private static ContentKind kindOf(String type, ContentKind fallback) {
		for (ContentKind kind : ContentKind.values()) {
			if (kind.modrinthType.equals(type)) {
				return kind;
			}
		}
		return fallback;
	}

	private static JsonArray facet(String value) {
		JsonArray group = new JsonArray();
		group.add(value);
		return group;
	}

	private static JsonArray facets(String... values) {
		JsonArray group = new JsonArray();
		for (String value : values) {
			group.add(value);
		}
		return group;
	}

	private static String list(String value) {
		JsonArray array = new JsonArray();
		array.add(value);
		return array.toString();
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	private static JsonObject object(String text) throws IOException {
		JsonElement element = Json.parseLenient(text, MAX_DEPTH);
		if (!element.isJsonObject()) {
			throw new IOException("unexpected answer");
		}
		return element.getAsJsonObject();
	}

	private static JsonArray array(JsonObject json, String key) {
		return json.has(key) && json.get(key).isJsonArray() ? json.getAsJsonArray(key) : new JsonArray();
	}

	private static List<String> strings(JsonObject json, String key) {
		List<String> out = new ArrayList<>();
		for (JsonElement element : array(json, key)) {
			if (element.isJsonPrimitive()) {
				out.add(element.getAsString());
			}
		}
		return out;
	}

	private static String text(JsonObject json, String key, String fallback) {
		String value = nullableText(json, key);
		return value == null ? fallback : value;
	}

	private static @Nullable String nullableText(JsonObject json, String key) {
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
	}

	private static long number(JsonObject json, String key) {
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber() ? element.getAsLong() : 0;
	}
}
