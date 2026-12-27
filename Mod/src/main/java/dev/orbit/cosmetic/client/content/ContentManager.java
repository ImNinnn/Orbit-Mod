package dev.orbit.cosmetic.client.content;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.content.ContentCategory;
import dev.orbit.cosmetic.common.content.ContentFilter;
import dev.orbit.cosmetic.common.content.ContentHttp;
import dev.orbit.cosmetic.common.content.ContentIndex;
import dev.orbit.cosmetic.common.content.ContentKind;
import dev.orbit.cosmetic.common.content.ContentProject;
import dev.orbit.cosmetic.common.content.ContentQuery;
import dev.orbit.cosmetic.common.content.ContentSource;
import dev.orbit.cosmetic.common.content.ContentVersion;
import dev.orbit.cosmetic.common.content.CurseForgeSource;
import dev.orbit.cosmetic.common.content.DownloadHosts;
import dev.orbit.cosmetic.common.content.FileHashes;
import dev.orbit.cosmetic.common.content.InstalledContent;
import dev.orbit.cosmetic.common.content.ModMetadata;
import dev.orbit.cosmetic.common.content.ModrinthSource;
import dev.orbit.cosmetic.common.content.SearchPage;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Content menu's work: what is installed (and what each file is, asked of the sources by its hashes), updates,
 * searching, installing with what a version needs, turning things on and off, and whether Minecraft needs a restart
 * (mods load once, at start). Network and file work runs on a thread of its own; results come back on the game
 * thread.
 */
public final class ContentManager {
	private static final long MAX_DOWNLOAD = 256L * 1024 * 1024;
	private static @Nullable ContentManager instance;

	private final InstalledContent installed;
	private final ContentIndex index;
	private final ContentHttp http;
	private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "Orbit content");
		thread.setDaemon(true);
		return thread;
	});
	/** Updates found, by installed file (kind/name). */
	private final Map<String, ContentVersion> updates = new ConcurrentHashMap<>();
	/** The IDs of mods updated because a new one needed it: the game still runs their old version until it restarts. */
	private final Set<String> renewed = ConcurrentHashMap.newKeySet();
	/** Mods changed since Minecraft started (installed, removed, turned on or off): a restart applies them. */
	private volatile boolean restartNeeded;
	/**
	 * With Hotwire, the mods changed since Minecraft started that it could bring into the running game instead: by mod
	 * id, the jar it is in now (empty: turned off or deleted). A restart applies them too.
	 */
	private final Map<String, java.util.Optional<java.nio.file.Path>> live = new ConcurrentHashMap<>();

	/** An installed file and what Orbit knows about it. */
	public record Installed(InstalledContent.Item item, ContentIndex.Entry entry, @Nullable ContentVersion update) {
		public String title() {
			return entry.title != null ? entry.title : item.name();
		}
	}

	private ContentManager() {
		Minecraft minecraft = Minecraft.getInstance();
		installed = new InstalledContent(minecraft.gameDirectory.toPath());
		index = new ContentIndex(OrbitClient.get().paths().root().resolve("content-index.json"));
		http = ContentHttp.jdk("OrbitCosmetic/" + OrbitPlatform.version() + " (+https://orbitcosmetics.dev)");
	}

	public static synchronized ContentManager get() {
		if (instance == null) {
			instance = new ContentManager();
		}
		return instance;
	}

	// ---------------------------------------------------------------- the game and the sources

	/** This game: its Minecraft version and loader. */
	public static ContentQuery game() {
		String loader = OrbitPlatform.loaderName().toLowerCase(Locale.ROOT).replace(" ", "");
		return new ContentQuery(OrbitPlatform.minecraftVersion(), loader);
	}

	/**
	 * The sources in the order they are tried: Modrinth, Gravity, CurseForge. Without Orbit Cloud (off, or its terms
	 * not accepted) there is no Gravity, and CurseForge only with the player's own key.
	 */
	public List<ContentSource> sources() {
		List<ContentSource> sources = new ArrayList<>();
		sources.add(modrinth());
		if (cloud()) {
			sources.add(gravity());
		}
		if (cloud() || ownCurseForgeKey()) {
			sources.add(curseForge());
		}
		return sources;
	}

	private static boolean cloud() {
		return OrbitClient.get().config().cloudAllowed();
	}

	private static boolean ownCurseForgeKey() {
		String key = OrbitClient.get().config().curseForgeKey;
		return key != null && !key.isBlank();
	}

	public ModrinthSource modrinth() {
		return ModrinthSource.modrinth(http);
	}

	private ModrinthSource gravity() {
		return ModrinthSource.gravity(dev.orbit.cosmetic.client.net.OrbitCloud.url(), http);
	}

	/** CurseForge with the player's own key when set, through Orbit Cloud otherwise. */
	private CurseForgeSource curseForge() {
		return ownCurseForgeKey() ? CurseForgeSource.withKey(OrbitClient.get().config().curseForgeKey.trim(), http)
			: CurseForgeSource.throughOrbitCloud(dev.orbit.cosmetic.client.net.OrbitCloud.url(), http);
	}

	public @Nullable ContentSource source(String id) {
		return sources().stream().filter(source -> source.id().equals(id)).findFirst().orElse(null);
	}

	// ---------------------------------------------------------------- what is installed

	public InstalledContent installed() {
		return installed;
	}

	/** A mod's config file was saved: most mods read it when the game starts. */
	public void settingsChanged() {
		restartNeeded = true;
	}

	public boolean restartNeeded() {
		return restartNeeded || !live.isEmpty();
	}

	/** What is installed of a kind, with what is known of each (no network). */
	public List<Installed> list(ContentKind kind) {
		List<Installed> out = new ArrayList<>();
		try {
			for (InstalledContent.Item item : installed.list(kind)) {
				out.add(new Installed(item, index.entry(item), updates.get(key(item))));
			}
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Content: could not list {}: {}", kind.folder, e.toString());
		}
		return out;
	}

	private static String key(InstalledContent.Item item) {
		return item.kind().id() + "/" + item.name();
	}

	/**
	 * Finds out what installed files are (their hashes, then each source in turn for the ones still unknown) and
	 * which have updates; {@code done} runs on the game thread.
	 */
	public void refresh(ContentKind kind, Runnable done) {
		run(() -> {
			List<InstalledContent.Item> items = installed.list(kind);
			index.retain(kind, items);
			Map<String, ContentIndex.Entry> unknown = new LinkedHashMap<>();
			Map<String, FileHashes> hashes = new LinkedHashMap<>();
			long now = System.currentTimeMillis();
			for (InstalledContent.Item item : items) {
				if (item.folder()) {
					continue;
				}
				ContentIndex.Entry entry = index.entry(item);
				if (entry.sha1 == null) {
					FileHashes computed = FileHashes.of(Files.readAllBytes(item.path()));
					entry.sha1 = computed.sha1();
					entry.fingerprint = computed.curseFingerprint();
				}
				hashes.put(entry.sha1, new FileHashes(entry.sha1, entry.fingerprint));
				if (!entry.known() && now - entry.checked > ContentIndex.RECHECK_UNKNOWN_MS) {
					unknown.put(entry.sha1, entry);
				}
			}
			for (ContentSource source : sources()) {
				if (unknown.isEmpty()) {
					break;
				}
				try {
					Map<String, ContentVersion> found = source.identify(unknown.keySet().stream().map(hashes::get).toList());
					Map<String, ContentProject> projects = source.projects(found.values().stream().map(ContentVersion::projectId).distinct().toList(), kind);
					for (Map.Entry<String, ContentVersion> match : found.entrySet()) {
						ContentIndex.Entry entry = unknown.remove(match.getKey());
						if (entry != null) {
							index.identified(entry, match.getValue(), projects.get(match.getValue().projectId()), now);
						}
					}
				} catch (IOException | RuntimeException e) {
					OrbitClient.LOGGER.debug("Content: {} could not identify files: {}", source.id(), e.toString());
				}
			}
			if (cloud()) {
				// Without Orbit Cloud not every source was asked: asked again later.
				unknown.values().forEach(entry -> index.identified(entry, null, null, now));
			}
			named(kind, items);
			findUpdates(kind, items);
			index.save();
			return null;
		}, ignored -> done.run(), error -> done.run());
	}

	/** Titles and icons for files known by their project but not named yet (installed here: only the version is known). */
	private void named(ContentKind kind, List<InstalledContent.Item> items) {
		Map<String, List<ContentIndex.Entry>> bySource = new LinkedHashMap<>();
		for (InstalledContent.Item item : items) {
			ContentIndex.Entry entry = index.entry(item);
			if (entry.known() && (entry.title == null || entry.categories == null)) {
				bySource.computeIfAbsent(entry.source, ignored -> new ArrayList<>()).add(entry);
			}
		}
		for (Map.Entry<String, List<ContentIndex.Entry>> group : bySource.entrySet()) {
			ContentSource source = source(group.getKey());
			if (source == null) {
				continue;
			}
			try {
				Map<String, ContentProject> projects = source.projects(group.getValue().stream().map(entry -> entry.projectId).distinct().toList(), kind);
				for (ContentIndex.Entry entry : group.getValue()) {
					ContentProject project = projects.get(entry.projectId);
					if (project != null) {
						entry.title = project.title();
						entry.iconUrl = project.iconUrl();
						entry.categories = project.categories();
					}
				}
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.debug("Content: no names from {}: {}", group.getKey(), e.toString());
			}
		}
	}

	/** Whether a source's files are named by Orbit Cloud (its catalogue, and CurseForge without a key of one's own). */
	private static boolean toldByOrbitCloud(String source) {
		return source.equals("gravity") || source.equals("curseforge") && !ownCurseForgeKey();
	}

	private static boolean ownMod(InstalledContent.Item item) {
		ModMetadata mod = item.folder() ? null : ModMetadata.read(item.path());
		return mod != null && mod.id().equals(OrbitClient.MOD_ID);
	}

	private void findUpdates(ContentKind kind, List<InstalledContent.Item> items) {
		ContentQuery game = game();
		Map<String, List<InstalledContent.Item>> bySource = new LinkedHashMap<>();
		for (InstalledContent.Item item : items) {
			ContentIndex.Entry entry = index.entry(item);
			if (kind == ContentKind.MOD && entry.known() && toldByOrbitCloud(entry.source) && ownMod(item)) {
				updates.remove(key(item));
				continue;
			}
			if (entry.known() && entry.sha1 != null) {
				bySource.computeIfAbsent(entry.source, ignored -> new ArrayList<>()).add(item);
			}
		}
		for (Map.Entry<String, List<InstalledContent.Item>> group : bySource.entrySet()) {
			ContentSource from = source(group.getKey());
			if (from == null) {
				continue;
			}
			try {
				if (group.getKey().equals("curseforge")) {
					for (InstalledContent.Item item : group.getValue()) {
						ContentIndex.Entry entry = index.entry(item);
						List<ContentVersion> versions = from.versions(entry.projectId, kind, game);
						if (!versions.isEmpty() && !versions.get(0).id().equals(entry.versionId)) {
							updates.put(key(item), versions.get(0));
						}
					}
					continue;
				}
				ModrinthSource source = (ModrinthSource) from;
				Map<String, InstalledContent.Item> bySha1 = new LinkedHashMap<>();
				group.getValue().forEach(item -> bySha1.put(index.entry(item).sha1, item));
				for (Map.Entry<String, ContentVersion> latest : source.latest(bySha1.keySet(), kind, game).entrySet()) {
					InstalledContent.Item item = bySha1.get(latest.getKey());
					if (item != null && !latest.getValue().id().equals(index.entry(item).versionId)) {
						updates.put(key(item), latest.getValue());
					} else if (item != null) {
						updates.remove(key(item));
					}
				}
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.debug("Content: no updates from {}: {}", group.getKey(), e.toString());
			}
		}
	}

	public void setEnabled(Installed content, boolean enabled, Runnable done) {
		run(() -> {
			InstalledContent.Item item = installed.setEnabled(content.item(), enabled);
			live(item.kind(), item.path(), item.enabled());
			return item;
		}, item -> {
			changed(item.kind());
			done.run();
		}, error -> done.run());
	}

	public void delete(Installed content, Runnable done) {
		run(() -> {
			live(content.item().kind(), content.item().path(), false);
			installed.delete(content.item());
			return content.item();
		}, item -> {
			changed(item.kind());
			done.run();
		}, error -> done.run());
	}

	/** Hides a mod from the lists others see (or shows it again). */
	public void setHidden(Installed content, boolean hidden) {
		content.entry().hidden = hidden;
		run(() -> {
			index.save();
			return null;
		}, ignored -> ModLists.share(), error -> {
		});
	}

	private void changed(ContentKind kind) {
		// (With Hotwire, the mods changed are in live: it may apply them, or a restart does.)
		if (kind == ContentKind.MOD && !HotwireBridge.present()) {
			restartNeeded = true;
		}
	}

	/**
	 * A mod's file changed (on the worker thread): with Hotwire, kept in {@link #live}, by the id in its jar (read
	 * before a delete). A jar whose id cannot be read waits for a restart.
	 */
	private void live(ContentKind kind, java.nio.file.Path path, boolean on) {
		if (kind != ContentKind.MOD || !HotwireBridge.present()) {
			return;
		}
		String[] mod = HotwireBridge.modId(path);
		if (mod == null) {
			restartNeeded = true;
		} else {
			live.put(mod[0], on ? java.util.Optional.of(path) : java.util.Optional.empty());
		}
	}

	/** The mods Hotwire could bring into the running game (see {@link #live}). */
	public Map<String, java.util.Optional<java.nio.file.Path>> liveChanges() {
		return Map.copyOf(live);
	}

	/** Mods the running game now runs as the folder has them (applied by Hotwire, or nothing to apply). */
	public void applied(java.util.Collection<String> ids) {
		ids.forEach(live::remove);
	}

	// ---------------------------------------------------------------- searching and installing

	public CompletableFuture<SearchPage> search(ContentSource source, String text, ContentKind kind, ContentFilter filter, int offset, int limit) {
		return supply(() -> source.search(text, kind, filter, offset, limit));
	}

	private final Map<String, List<ContentCategory>> categories = new java.util.concurrent.ConcurrentHashMap<>();

	/** A source's categories for a kind (asked once while the game runs). */
	public CompletableFuture<List<ContentCategory>> categories(ContentSource source, ContentKind kind) {
		String key = source.id() + "/" + kind.id();
		List<ContentCategory> known = categories.get(key);
		if (known != null) {
			return CompletableFuture.completedFuture(known);
		}
		return supply(() -> {
			List<ContentCategory> found = source.categories(kind);
			categories.put(key, found);
			return found;
		});
	}

	private final Map<Boolean, List<String>> gameVersions = new java.util.concurrent.ConcurrentHashMap<>();

	/** Minecraft's versions (releases, or with snapshots), newest first, from Modrinth (asked once). */
	public CompletableFuture<List<String>> gameVersions(boolean snapshots) {
		List<String> known = gameVersions.get(snapshots);
		if (known != null) {
			return CompletableFuture.completedFuture(known);
		}
		return supply(() -> {
			List<String> found = modrinth().gameVersions(snapshots);
			gameVersions.put(snapshots, found);
			return found;
		});
	}

	/** A project as its source describes it (fails when the source has none with this ID). */
	public CompletableFuture<ContentProject> project(ContentSource source, String id, ContentKind kind) {
		return supply(() -> source.projects(List.of(id), kind).values().stream().findFirst().orElseThrow(() -> new IOException("no such project")));
	}

	/** Every version of a project (newest first), to pick an older one or one for another game. */
	public CompletableFuture<List<ContentVersion>> allVersions(ContentSource source, String projectId, ContentKind kind) {
		return supply(() -> source.versions(projectId, kind, null));
	}

	// ---------------------------------------------------------------- progress

	/** Downloads in progress, 0 to 1 (0 also while waiting for its turn), by source/project or "update/" + file. */
	private final Map<String, Float> progress = new java.util.concurrent.ConcurrentHashMap<>();
	/** The task the worker downloads for now. */
	private volatile @Nullable String current;

	/** How far the download of a project (source/ID) or an update ("update/" + file) is, or -1 when none runs. */
	public float progress(String key) {
		Float value = progress.get(key);
		return value == null ? -1 : value;
	}

	public static String updateKey(Installed content) {
		return "update/" + key(content.item());
	}

	/** Runs a download task, its progress under {@code key} until it ends. */
	private <T> CompletableFuture<T> tracked(String key, Work<T> work) {
		progress.put(key, 0f);
		CompletableFuture<T> future = supply(() -> {
			current = key;
			try {
				return work.run();
			} finally {
				current = null;
			}
		});
		future.whenComplete((value, error) -> progress.remove(key));
		return future;
	}

	/** Projects already installed (by source and project ID), to mark search results. */
	public Set<String> installedProjects(ContentKind kind) {
		Set<String> out = new java.util.HashSet<>();
		for (Installed content : list(kind)) {
			if (content.entry().known()) {
				out.add(content.entry().source + "/" + content.entry().projectId);
			}
		}
		return out;
	}

	/**
	 * Installs the newest version of a project for this game, and the projects it needs that are not installed yet
	 * (from the same source). Completes with the names of what was installed.
	 */
	public CompletableFuture<List<String>> install(ContentSource source, ContentProject project) {
		ContentFilter filter = new ContentFilter(game().minecraft(), game().loaderFor(project.kind()));
		filter.releaseTypes.add(ContentFilter.RELEASE);
		filter.releaseTypes.add(ContentFilter.BETA);
		filter.releaseTypes.add(ContentFilter.ALPHA);
		return install(source, project, filter);
	}

	/**
	 * The same, for the Minecraft version and loader a filter names (another game's when the player chose it) and
	 * the newest of its release types.
	 */
	public CompletableFuture<List<String>> install(ContentSource source, ContentProject project, ContentFilter filter) {
		return tracked(source.id() + "/" + project.id(), () -> {
			List<String> names = new ArrayList<>();
			Set<String> have = installedProjects(project.kind());
			installProject(source, project.id(), project.kind(), filter, have, names, 0);
			changed(project.kind());
			return names;
		});
	}

	/**
	 * Installs one chosen version (an older one, or one for another game), with what it needs; it replaces the
	 * installed file it is given (changing an installed item's version).
	 */
	public CompletableFuture<List<String>> installVersion(ContentSource source, ContentVersion version, ContentKind kind, @Nullable Installed replacing) {
		return tracked(source.id() + "/" + version.projectId(), () -> {
			List<String> names = new ArrayList<>();
			install(version, kind, replacing == null ? null : replacing.item());
			names.add(version.name());
			Set<String> have = installedProjects(kind);
			ContentFilter filter = new ContentFilter(game().minecraft(), game().loaderFor(kind));
			installDependencies(source, version, kind, filter, have, names, 0);
			if (replacing != null) {
				updates.remove(key(replacing.item()));
			}
			changed(kind);
			return names;
		});
	}

	/** Updates an installed file to the version found. */
	public CompletableFuture<List<String>> update(Installed content) {
		return tracked(updateKey(content), () -> {
			ContentVersion update = content.update();
			ContentSource source = update == null ? null : source(update.source());
			if (update == null || source == null) {
				throw new IOException("no update");
			}
			install(update, content.item().kind(), content.item());
			updates.remove(key(content.item()));
			changed(content.item().kind());
			return List.of(update.versionNumber());
		});
	}

	private void installProject(ContentSource source, String projectId, ContentKind kind, ContentFilter filter, Set<String> have, List<String> names, int depth)
		throws IOException {
		if (depth > 8 || !have.add(source.id() + "/" + projectId)) {
			return;
		}
		ContentQuery query = filter.query(game());
		ContentVersion version = source.versions(projectId, kind, query).stream().filter(filter::allows).findFirst().orElse(null);
		if (version == null) {
			String loader = game().loader().equals(query.loader()) ? OrbitPlatform.loaderName() : query.loader();
			throw new IOException("it has no version for Minecraft " + query.minecraft() + (kind.usesLoader() ? " on " + loader : ""));
		}
		boolean forThisGame = kind == ContentKind.MOD && query.minecraft().equals(game().minecraft()) && game().loader().equals(query.loader());
		install(version, kind, null, forThisGame);
		names.add(version.name());
		installDependencies(source, version, kind, filter, have, names, depth);
	}

	/**
	 * Updates the installed mods a new one needs a later version of (Fabric API, mostly): with them as they are the
	 * loader would not start the game anymore. Refuses the new mod when there is no later version to install.
	 */
	private void renewNeeded(byte[] jar) throws IOException {
		for (Map.Entry<String, List<String>> need : ModMetadata.fabricNeeds(jar).entrySet()) {
			if (!OrbitPlatform.isModTooOld(need.getKey(), need.getValue())) {
				continue;
			}
			for (Installed content : list(ContentKind.MOD)) {
				ModMetadata mod = content.item().enabled() && !content.item().folder() ? ModMetadata.read(content.item().path()) : null;
				if (mod == null || !mod.id().equals(need.getKey())) {
					continue;
				}
				// (One renewed already, since the game started, has no update left.)
				if (content.update() != null) {
					install(content.update(), ContentKind.MOD, content.item(), false);
					updates.remove(key(content.item()));
				} else if (!renewed.contains(mod.id())) {
					throw new IOException("it needs another version of " + mod.name() + ": " + String.join(" or ", need.getValue()));
				}
				renewed.add(mod.id());
			}
		}
	}

	private void installDependencies(ContentSource source, ContentVersion version, ContentKind kind, ContentFilter filter, Set<String> have, List<String> names,
		int depth) {
		// What a pack needs is found for the same game, in any release type.
		ContentFilter needs = new ContentFilter(filter.minecraft, filter.loader);
		for (ContentVersion.Dependency dependency : version.dependencies()) {
			if (dependency.required() && dependency.projectId() != null) {
				// A datapack needs datapacks; anything else needs mods (a library, the shader loader).
				ContentKind needed = kind == ContentKind.DATAPACK ? ContentKind.DATAPACK : ContentKind.MOD;
				if (needed == ContentKind.MOD && kind != ContentKind.MOD) {
					needs.loader = game().loader();
				}
				try {
					installProject(source, dependency.projectId(), needed, needs, have, names, depth + 1);
				} catch (IOException e) {
					// What was asked for is installed: a missing dependency is reported, not a failure.
					OrbitClient.LOGGER.warn("Content: {} needs {}, which could not be installed: {}", version.name(), dependency.projectId(), e.getMessage());
				}
			}
		}
	}

	private void install(ContentVersion version, ContentKind kind, InstalledContent.@Nullable Item replacing) throws IOException {
		install(version, kind, replacing, false);
	}

	private void install(ContentVersion version, ContentKind kind, InstalledContent.@Nullable Item replacing, boolean renewNeeded) throws IOException {
		ContentVersion.File file = version.primaryFile();
		if (file == null) {
			throw new IOException("the version has no file");
		}
		if (file.url() == null) {
			throw new IOException(version.name() + " can only be downloaded from CurseForge's own app");
		}
		byte[] data = download(version.source(), file.url(), file.size());
		if (file.sha1() != null && !file.sha1().equalsIgnoreCase(sha1(data))) {
			throw new IOException("the download is not the file the source announced");
		}
		if (kind == ContentKind.MOD && toldByOrbitCloud(version.source()) && ModMetadata.contains(data, OrbitClient.MOD_ID)) {
			// Orbit's own updates are signed (see Updates). A file Orbit Cloud only names is not, so it never replaces Orbit.
			throw new IOException("Orbit is only updated by its own update");
		}
		if (renewNeeded) {
			renewNeeded(data);
		}
		java.nio.file.Path path = installed.install(kind, file.filename(), data, replacing);
		live(kind, path, true);
		// What it is, known at once (the menus and the mod list comparison show it as installed).
		for (InstalledContent.Item item : installed.list(kind)) {
			if (item.path().equals(path)) {
				ContentIndex.Entry entry = index.entry(item);
				FileHashes hashes = FileHashes.of(data);
				entry.sha1 = hashes.sha1();
				entry.fingerprint = hashes.curseFingerprint();
				index.identified(entry, version, null, System.currentTimeMillis());
				index.save();
			}
		}
	}

	/** Downloads a source's file, from where that source keeps its files only (also when it is sent on elsewhere). */
	private byte[] download(String source, String url, long expectedSize) throws IOException {
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
		URI uri = ContentHttp.uri(url);
		try {
			HttpResponse<InputStream> response = null;
			for (int hops = 0; response == null; hops++) {
				if (!DownloadHosts.allowed(source, uri, dev.orbit.cosmetic.client.net.OrbitCloud.url())) {
					throw new IOException("the download is not where " + source + " keeps its files: " + uri.getHost());
				}
				response = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofMinutes(3))
					.header("User-Agent", "OrbitCosmetic/" + OrbitPlatform.version() + " (+https://orbitcosmetics.dev)").GET().build(), HttpResponse.BodyHandlers.ofInputStream());
				String next = response.statusCode() / 100 == 3 && hops < 5 ? response.headers().firstValue("location").orElse(null) : null;
				if (next != null) {
					response.body().close();
					response = null;
					uri = uri.resolve(ContentHttp.uri(next));
				}
			}
			if (response.statusCode() != 200) {
				throw new IOException("the download answered " + response.statusCode());
			}
			long size = response.headers().firstValueAsLong("content-length").orElse(expectedSize);
			String task = current;
			try (InputStream in = response.body(); java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(size > 0 && size < MAX_DOWNLOAD ? (int) size : 1 << 16)) {
				byte[] buffer = new byte[64 * 1024];
				for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
					out.write(buffer, 0, read);
					if (out.size() > MAX_DOWNLOAD) {
						throw new IOException("the file is too large");
					}
					if (task != null && size > 0) {
						progress.put(task, Math.min(1f, out.size() / (float) size));
					}
				}
				return out.toByteArray();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted");
		}
	}

	private static String sha1(byte[] data) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data));
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	// ---------------------------------------------------------------- threads

	@FunctionalInterface
	private interface Work<T> {
		T run() throws IOException;
	}

	private <T> void run(Work<T> work, java.util.function.Consumer<T> done, java.util.function.Consumer<String> failed) {
		supply(work).whenComplete((value, error) -> Minecraft.getInstance().execute(() -> {
			if (error != null) {
				failed.accept(message(error));
			} else {
				done.accept(value);
			}
		}));
	}

	private <T> CompletableFuture<T> supply(Work<T> work) {
		CompletableFuture<T> future = new CompletableFuture<>();
		worker.execute(() -> {
			try {
				future.complete(work.run());
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.warn("Content: {}", e.toString());
				future.completeExceptionally(e);
			}
		});
		return future;
	}

	/** An error as the player reads it. */
	public static String message(Throwable error) {
		Throwable cause = error instanceof java.util.concurrent.CompletionException && error.getCause() != null ? error.getCause() : error;
		return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
	}

}
