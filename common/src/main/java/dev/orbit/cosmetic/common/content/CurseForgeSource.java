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
import java.util.Locale;
import java.util.Map;

/**
 * CurseForge's API (v1), which needs a key: the player's own (sent to CurseForge directly), or Orbit Cloud's (Orbit
 * Cloud passes the request on with its key, which never leaves the server). Some files cannot be downloaded outside
 * CurseForge's own app (their authors opted out): they come without a URL.
 */
public final class CurseForgeSource implements ContentSource {
	private static final int MINECRAFT = 432;
	private static final int MAX_DEPTH = 64;
	private final String base;
	private final @Nullable String key;
	private final ContentHttp http;

	private CurseForgeSource(String base, @Nullable String key, ContentHttp http) {
		this.base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
		this.key = key;
		this.http = http;
	}

	/** Straight to CurseForge with the player's key. */
	public static CurseForgeSource withKey(String key, ContentHttp http) {
		return new CurseForgeSource("https://api.curseforge.com", key, http);
	}

	/** Through Orbit Cloud, which adds its key. */
	public static CurseForgeSource throughOrbitCloud(String orbitCloud, ContentHttp http) {
		return new CurseForgeSource(orbitCloud + "/v1/curseforge", null, http);
	}

	@Override
	public String id() {
		return "curseforge";
	}

	private Map<String, String> headers() {
		return key == null ? Map.of() : Map.of("x-api-key", key);
	}

	/** CurseForge's number for a loader (Forge 1, Fabric 4, Quilt 5, NeoForge 6). */
	static int loaderType(String loader) {
		return switch (loader) {
			case "forge" -> 1;
			case "fabric" -> 4;
			case "quilt" -> 5;
			case "neoforge" -> 6;
			default -> 0;
		};
	}

	@Override
	public SearchPage search(String text, ContentKind kind, ContentFilter filter, int offset, int limit) throws IOException {
		// Without words, "relevance" means the most popular.
		int sort = filter.sort == ContentFilter.Sort.RELEVANCE && text.isBlank() ? 2 : filter.sort.curseForge;
		StringBuilder url = new StringBuilder(base + "/v1/mods/search?gameId=" + MINECRAFT + "&classId=" + kind.curseForgeClass + "&gameVersion="
			+ encode(filter.minecraft) + "&index=" + offset + "&pageSize=" + limit + "&sortOrder=desc&sortField=" + sort);
		if (!text.isBlank()) {
			url.append("&searchFilter=").append(encode(text));
		}
		if (kind.usesLoader() && filter.loader != null && loaderType(filter.loader) != 0) {
			url.append("&modLoaderType=").append(loaderType(filter.loader));
		}
		if (!filter.categories.isEmpty()) {
			JsonArray ids = new JsonArray();
			for (String category : filter.categories) {
				try {
					ids.add(Long.parseLong(category));
				} catch (NumberFormatException ignored) {
					// another source's category
				}
			}
			url.append("&categoryIds=").append(encode(ids.toString()));
		}
		JsonObject body = object(http.get(URI.create(url.toString()), headers()));
		List<ContentProject> hits = new ArrayList<>();
		for (JsonElement element : array(body, "data")) {
			hits.add(project(element.getAsJsonObject(), kind));
		}
		JsonObject pagination = body.has("pagination") && body.get("pagination").isJsonObject() ? body.getAsJsonObject("pagination") : new JsonObject();
		// CurseForge pages no further than 10 000 results.
		return new SearchPage(hits, (int) Math.min(number(pagination, "totalCount"), 10_000 - limit));
	}

	@Override
	public List<ContentVersion> versions(String projectId, ContentKind kind, @Nullable ContentQuery game) throws IOException {
		StringBuilder url = new StringBuilder(base + "/v1/mods/" + encode(projectId) + "/files?pageSize=50");
		if (game != null) {
			url.append("&gameVersion=").append(encode(game.minecraft()));
			String loader = game.loaderFor(kind);
			if (loader != null && loaderType(loader) != 0) {
				url.append("&modLoaderType=").append(loaderType(loader));
			}
		}
		List<ContentVersion> versions = new ArrayList<>();
		for (JsonElement element : array(object(http.get(URI.create(url.toString()), headers())), "data")) {
			versions.add(version(element.getAsJsonObject()));
		}
		versions.sort((a, b) -> Long.compare(b.published(), a.published()));
		return versions;
	}

	@Override
	public List<ContentCategory> categories(ContentKind kind) throws IOException {
		List<ContentCategory> out = new ArrayList<>();
		String url = base + "/v1/categories?gameId=" + MINECRAFT + "&classId=" + kind.curseForgeClass;
		for (JsonElement element : array(object(http.get(URI.create(url), headers())), "data")) {
			JsonObject category = element.getAsJsonObject();
			out.add(new ContentCategory(Long.toString(number(category, "id")), text(category, "name", "?")));
		}
		out.sort(java.util.Comparator.comparing(ContentCategory::name));
		return out;
	}

	@Override
	public Map<String, ContentProject> projects(Collection<String> ids, ContentKind kind) throws IOException {
		Map<String, ContentProject> found = new LinkedHashMap<>();
		if (ids.isEmpty()) {
			return found;
		}
		JsonObject request = new JsonObject();
		JsonArray list = new JsonArray();
		for (String id : ids) {
			try {
				list.add(Long.parseLong(id));
			} catch (NumberFormatException ignored) {
				// not a CurseForge ID
			}
		}
		request.add("modIds", list);
		for (JsonElement element : array(object(http.postJson(URI.create(base + "/v1/mods"), request.toString(), headers())), "data")) {
			ContentProject project = project(element.getAsJsonObject(), kind);
			found.put(project.id(), project);
		}
		return found;
	}

	@Override
	public Map<String, ContentVersion> identify(Collection<FileHashes> files) throws IOException {
		Map<String, ContentVersion> found = new LinkedHashMap<>();
		if (files.isEmpty()) {
			return found;
		}
		Map<Long, String> sha1ByFingerprint = new LinkedHashMap<>();
		JsonArray fingerprints = new JsonArray();
		for (FileHashes file : files) {
			sha1ByFingerprint.put(file.curseFingerprint(), file.sha1());
			fingerprints.add(file.curseFingerprint());
		}
		JsonObject request = new JsonObject();
		request.add("fingerprints", fingerprints);
		JsonObject body = object(http.postJson(URI.create(base + "/v1/fingerprints/" + MINECRAFT), request.toString(), headers()));
		JsonObject data = body.has("data") && body.get("data").isJsonObject() ? body.getAsJsonObject("data") : new JsonObject();
		for (JsonElement element : array(data, "exactMatches")) {
			JsonObject match = element.getAsJsonObject();
			if (match.has("file") && match.get("file").isJsonObject()) {
				ContentVersion version = version(match.getAsJsonObject("file"));
				String sha1 = sha1ByFingerprint.get(number(match.getAsJsonObject("file"), "fileFingerprint"));
				if (sha1 != null) {
					found.put(sha1, version);
				}
			}
		}
		return found;
	}

	private ContentProject project(JsonObject json, ContentKind kind) {
		String id = Long.toString(number(json, "id"));
		String slug = text(json, "slug", id);
		String author = "";
		JsonArray authors = array(json, "authors");
		if (!authors.isEmpty() && authors.get(0).isJsonObject()) {
			author = text(authors.get(0).getAsJsonObject(), "name", "");
		}
		String icon = json.has("logo") && json.get("logo").isJsonObject() ? nullableText(json.getAsJsonObject("logo"), "thumbnailUrl") : null;
		String page = json.has("links") && json.get("links").isJsonObject() ? nullableText(json.getAsJsonObject("links"), "websiteUrl") : null;
		List<String> categories = new ArrayList<>();
		for (JsonElement element : array(json, "categories")) {
			if (element.isJsonObject() && !text(element.getAsJsonObject(), "name", "").isEmpty()) {
				categories.add(text(element.getAsJsonObject(), "name", ""));
			}
		}
		return new ContentProject("curseforge", id, slug, text(json, "name", slug), author, text(json, "summary", ""), icon, number(json, "downloadCount"), kind, page,
			categories);
	}

	private static ContentVersion version(JsonObject json) {
		String sha1 = null;
		for (JsonElement element : array(json, "hashes")) {
			JsonObject hash = element.getAsJsonObject();
			if (number(hash, "algo") == 1) {
				sha1 = nullableText(hash, "value");
			}
		}
		List<String> games = new ArrayList<>();
		List<String> loaders = new ArrayList<>();
		for (JsonElement element : array(json, "gameVersions")) {
			String value = element.getAsString();
			if (Character.isDigit(value.isEmpty() ? 'x' : value.charAt(0))) {
				games.add(value);
			} else if (List.of("Fabric", "Forge", "NeoForge", "Quilt").contains(value)) {
				loaders.add(value.toLowerCase(Locale.ROOT));
			}
		}
		List<ContentVersion.Dependency> dependencies = new ArrayList<>();
		for (JsonElement element : array(json, "dependencies")) {
			JsonObject dependency = element.getAsJsonObject();
			long relation = number(dependency, "relationType");
			// 3: required, 2: optional.
			if (relation == 3 || relation == 2) {
				dependencies.add(new ContentVersion.Dependency(Long.toString(number(dependency, "modId")), null, relation == 3));
			}
		}
		long published = 0;
		try {
			published = Instant.parse(text(json, "fileDate", "1970-01-01T00:00:00Z")).toEpochMilli();
		} catch (RuntimeException ignored) {
			// no date: oldest
		}
		String fileName = text(json, "fileName", "file.jar");
		List<ContentVersion.File> files = List.of(new ContentVersion.File(nullableText(json, "downloadUrl"), fileName, sha1, number(json, "fileLength"), true));
		return new ContentVersion("curseforge", Long.toString(number(json, "modId")), Long.toString(number(json, "id")), text(json, "displayName", fileName), fileName,
			games, loaders, files, dependencies, published, releaseType(number(json, "releaseType")));
	}

	/** CurseForge's release type (1 release, 2 beta, 3 alpha) by Modrinth's name. */
	private static String releaseType(long type) {
		return type == 2 ? ContentFilter.BETA : type == 3 ? ContentFilter.ALPHA : ContentFilter.RELEASE;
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
