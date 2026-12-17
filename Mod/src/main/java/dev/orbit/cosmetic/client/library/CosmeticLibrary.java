package dev.orbit.cosmetic.client.library;

import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.common.library.OrbitState;
import dev.orbit.cosmetic.common.library.TileColors;
import dev.orbit.cosmetic.common.library.CosmeticSettingsFile;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.OrbitPaths;
import dev.orbit.cosmetic.common.anim.AnimationClip;
import dev.orbit.cosmetic.common.anim.AnimationSettings;
import dev.orbit.cosmetic.common.anim.AxisDrive;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.protocol.EquipCodec;
import dev.orbit.cosmetic.common.model.Anchor;
import dev.orbit.cosmetic.common.model.BBModelParser;
import dev.orbit.cosmetic.common.model.BodyParts;
import dev.orbit.cosmetic.common.model.CosmeticModel;
import dev.orbit.cosmetic.common.model.Issue;
import dev.orbit.cosmetic.common.model.ModelLimits;
import dev.orbit.cosmetic.common.model.ModelNames;
import dev.orbit.cosmetic.common.model.TemplateGenerator;
import dev.orbit.cosmetic.common.model.TextureEmbedder;
import dev.orbit.cosmetic.common.model.TextureStyles;
import dev.orbit.cosmetic.common.protocol.AssetId;
import dev.orbit.cosmetic.common.util.PngInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The player's own cosmetics: one folder per cosmetic in {@code Orbit/Cosmetics}, holding the {@code .bbmodel} and its
 * settings file. Files are validated in the background and nothing in them is executed. Each cosmetic's animation
 * settings, physics and details live in a JSON file of the same name next to the model (see
 * {@link CosmeticSettingsFile}), so a configured cosmetic can be shared as two files; a cosmetic without one gets
 * one when it is first read. A {@code .bbmodel} dropped
 * straight into {@code Orbit/Cosmetics} is moved into a folder of its own. Which cosmetics are equipped is kept in
 * the {@link OrbitState}.
 */
public final class CosmeticLibrary {
	private static final int MAX_SCAN_DEPTH = 3;
	private static final int MAX_FILES = 512;

	private final OrbitPaths paths;
	private final OrbitState state;
	private final Map<String, LocalCosmetic> entries = new LinkedHashMap<>();
	private final List<Runnable> listeners = new ArrayList<>();
	private boolean scanning;
	private boolean rescan;
	/** Scans finished so far; failures found by the first one (game start) are not announced. */
	private int scans;

	public CosmeticLibrary(OrbitPaths paths, OrbitState state) {
		this.paths = paths;
		this.state = state;
	}

	public void addListener(Runnable listener) {
		listeners.add(listener);
	}

	public void removeListener(Runnable listener) {
		listeners.remove(listener);
	}

	private void changed() {
		for (Runnable listener : List.copyOf(listeners)) {
			listener.run();
		}
	}

	public List<LocalCosmetic> entries() {
		return List.copyOf(entries.values());
	}

	public LocalCosmetic find(AssetId asset) {
		for (LocalCosmetic entry : entries.values()) {
			if (asset.equals(entry.asset) && entry.bytes != null) {
				return entry;
			}
		}
		return null;
	}

	/** The claimed featured cosmetic with this file, or null. The player's own copies do not count. */
	public LocalCosmetic findFeatured(AssetId asset) {
		for (LocalCosmetic entry : entries.values()) {
			if (entry.isFeatured() && asset.equals(entry.asset)) {
				return entry;
			}
		}
		return null;
	}

	/** Usable loaded cosmetics in a stable order. */
	public List<LocalCosmetic> loaded() {
		return entries.values().stream().filter(e -> e.loaded && e.isUsable()).toList();
	}

	public boolean isScanning() {
		return scanning;
	}

	// ---------------------------------------------------------------- scanning

	/** Rescans the orbit folder; changed files are re-validated in the background. */
	public void reload() {
		if (scanning) {
			// Files changed during this scan: scan once more when it is done.
			rescan = true;
			return;
		}
		scanning = true;
		ModelLimits limits = OrbitClient.get().config().modelLimits();
		Util.ioPool().execute(() -> {
			List<Path> files = findFiles();
			Minecraft.getInstance().execute(() -> applyScan(files, limits));
		});
	}

	/** Key prefix of claimed featured cosmetics, which live in {@link OrbitPaths#featuredCosmetics()}. */
	public static final String FEATURED = "featured:";

	private List<Path> findFiles() {
		moveLooseFiles(paths.cosmetics());
		List<Path> files = new ArrayList<>(scan(paths.cosmetics()));
		files.addAll(scan(paths.featuredCosmetics()));
		return files;
	}

	static List<Path> scan(Path root) {
		if (!Files.isDirectory(root)) {
			return List.of();
		}
		try (Stream<Path> stream = Files.walk(root, MAX_SCAN_DEPTH, new FileVisitOption[0])) {
			return stream
				.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
				.filter(path -> isModel(path) && !path.getParent().equals(root))
				.sorted()
				.limit(MAX_FILES)
				.toList();
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Could not scan {}", root, e);
			return List.of();
		}
	}

	/** The key of a file: its path in Orbit/Cosmetics, or {@link #FEATURED} and its path in the featured folder. */
	private String keyOf(Path file) {
		if (file.startsWith(paths.featuredCosmetics())) {
			return FEATURED + paths.featuredCosmetics().relativize(file).toString().replace('\\', '/');
		}
		return paths.cosmetics().relativize(file).toString().replace('\\', '/');
	}

	/** Each cosmetic lives in its own folder: a model saved straight into Orbit/Cosmetics is moved into one. */
	static void moveLooseFiles(Path root) {
		if (!Files.isDirectory(root)) {
			return;
		}
		try (Stream<Path> stream = Files.list(root)) {
			for (Path file : stream.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && isModel(path)).toList()) {
				Path folder = uniqueFolder(root, stripExtension(file.getFileName().toString()));
				Files.createDirectories(folder);
				Path settings = CosmeticSettingsFile.pathFor(file);
				if (Files.isRegularFile(settings, LinkOption.NOFOLLOW_LINKS)) {
					Files.move(settings, folder.resolve(settings.getFileName()));
				}
				Files.move(file, folder.resolve(file.getFileName()));
				OrbitClient.LOGGER.info("Moved {} into its own folder {}", file.getFileName(), folder.getFileName());
			}
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Could not move loose cosmetics in {} into folders", root, e);
		}
	}

	/**
	 * When a texture file next to a model last changed (0: none), so editing one outside Blockbench reloads the
	 * cosmetic. Only its folder and the folders in it are looked at, as for its textures.
	 */
	private static long newestTexture(Path folder) {
		long newest = 0;
		try (Stream<Path> stream = Files.walk(folder, 2)) {
			for (Path path : stream.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")).limit(64).toList()) {
				newest = Math.max(newest, Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toMillis());
			}
		} catch (IOException | RuntimeException ignored) {
			// No textures to watch.
		}
		return newest;
	}

	static boolean isModel(Path path) {
		return path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".bbmodel");
	}

	private void applyScan(List<Path> files, ModelLimits limits) {
		scanning = false;
		if (rescan) {
			rescan = false;
			reload();
		}
		boolean announce = scans++ > 0;
		Set<String> seen = new LinkedHashSet<>();
		Map<Path, Integer> perFolder = new HashMap<>();
		for (Path file : files) {
			perFolder.merge(file.getParent(), 1, Integer::sum);
		}
		for (Path file : files) {
			String key = keyOf(file);
			seen.add(key);
			String baseName = perFolder.get(file.getParent()) == 1 ? file.getParent().getFileName().toString() : stripExtension(file.getFileName().toString());
			LocalCosmetic known = entries.get(key);
			if (known != null) {
				known.baseName = baseName;
			}
			long modified;
			long size;
			try {
				modified = Math.max(Files.getLastModifiedTime(file).toMillis(), newestTexture(file.getParent()));
				size = Files.size(file);
			} catch (IOException e) {
				continue;
			}
			LocalCosmetic entry = entries.get(key);
			if (entry != null && entry.modified == modified && entry.size == size && entry.status != LocalCosmetic.Status.CHECKING) {
				if (entry.status == LocalCosmetic.Status.READY && CosmeticSettingsFile.modified(file) != entry.settingsModified) {
					reloadSettings(entry);
				}
				continue;
			}
			if (entry == null) {
				entry = new LocalCosmetic(file, key);
				entry.baseName = baseName;
				entry.loaded = state.equipped().contains(key);
				entry.style = Clamp.clamp(state.styles().getOrDefault(key, 0), 0, TextureStyles.MAX - 1);
				entries.put(key, entry);
			}
			entry.modified = modified;
			entry.size = size;
			entry.status = LocalCosmetic.Status.CHECKING;
			validate(entry, limits, announce);
		}
		entries.keySet().removeIf(key -> {
			if (!seen.contains(key)) {
				LocalCosmetic removed = entries.get(key);
				if (removed.asset != null) {
					OrbitClient.get().registry().invalidate(removed.asset);
				}
				return true;
			}
			return false;
		});
		updateDuplicates();
		changed();
	}

	private void validate(LocalCosmetic entry, ModelLimits limits, boolean announce) {
		Path file = entry.path;
		Util.backgroundExecutor().execute(() -> {
			Loaded loaded = load(file, limits);
			CosmeticSettingsFile.Data settings = CosmeticSettingsFile.read(file);
			Minecraft.getInstance().execute(() -> finishValidation(entry, loaded.result(), loaded.bytes(), loaded.issues(), settings, announce));
		});
	}

	/** A model file read with its textures embedded (the bytes other players receive) and parsed. */
	record Loaded(byte[] bytes, BBModelParser.Result result, List<Issue> issues) {
	}

	/** Reads, embeds the textures of and parses a model file. Runs in the background. */
	static Loaded load(Path file, ModelLimits limits) {
		List<Issue> issues = new ArrayList<>();
		byte[] canonical = null;
		BBModelParser.Result result = null;
		try {
			long size = Files.size(file);
			if (size > limits.maxFileBytes()) {
				issues.add(Issue.error("too_large", "The file is " + size / 1024 + " KiB; the limit is " + limits.maxFileBytes() / 1024 + " KiB"));
			} else {
				byte[] raw = Files.readAllBytes(file);
				long saved = Files.getLastModifiedTime(file).toMillis();
				TextureEmbedder.Result embedded = TextureEmbedder.embed(raw, limits, (relative, absolute, name) -> readTexture(file.getParent(), relative, absolute, name, limits, 0),
					(relative, absolute, name) -> readTexture(file.getParent(), relative, absolute, name, limits, saved));
				canonical = embedded.bytes();
				if (embedded.missing() > 0) {
					issues.add(Issue.warning("missing_texture", embedded.missing() + " texture file(s) could not be found next to the model. Put the PNG files in the model's folder, or save the model in Blockbench with textures embedded."));
				}
				result = BBModelParser.parse(canonical, stripExtension(file.getFileName().toString()), limits);
				issues.addAll(result.issues());
			}
		} catch (BBModelParser.InvalidModelException e) {
			issues.add(Issue.error(e.code(), e.getMessage()));
		} catch (IOException e) {
			issues.add(Issue.error("io", "Could not read the file: " + e.getMessage()));
		}
		return new Loaded(canonical, result, issues);
	}

	private void finishValidation(LocalCosmetic entry, BBModelParser.Result result, byte[] bytes, List<Issue> issues, CosmeticSettingsFile.Data settings, boolean announce) {
		if (entries.get(entry.key) != entry) {
			return;
		}
		AssetId previous = entry.asset;
		entry.issues = List.copyOf(issues);
		if (result != null && result.ok()) {
			entry.status = LocalCosmetic.Status.READY;
			entry.model = result.model();
			entry.hideableParts = BodyParts.valid(entry.model);
			entry.bytes = bytes;
			entry.asset = AssetId.of(bytes);
			applySettings(entry, settings);
			if (!settings.exists() && !entry.isFeatured()) {
				// Every cosmetic gets its settings file, ready to edit (name, author, colours) and to share.
				writeSettings(entry);
			}
			OrbitClient.get().registry().prepare(entry.asset, entry.model);
		} else {
			entry.status = LocalCosmetic.Status.INVALID;
			entry.model = null;
			entry.bytes = null;
			entry.asset = null;
			if (announce || entry.loaded) {
				String reason = readable(issues.stream().filter(Issue::isError).map(Issue::message).findFirst().orElse("Not a valid Blockbench model"));
				Notifications.error(Component.translatable("orbit_cosmetic.notify.load_failed", entry.displayName()), Component.literal(reason));
			}
		}
		if (previous != null && !previous.equals(entry.asset)) {
			OrbitClient.get().registry().invalidate(previous);
		}
		updateDuplicates();
		changed();
	}

	/** Parts the settings hide that the cosmetic cannot hide (it draws nothing there): the player's own part shows. */
	private static List<Issue> hidingIssues(List<Issue> issues, LocalCosmetic entry) {
		List<Issue> all = new ArrayList<>(issues);
		all.removeIf(issue -> issue.code().equals("part_away") || issue.code().equals("part_missing"));
		BodyParts.Check[] checks = BodyParts.check(entry.model);
		for (Anchor part : BodyParts.PARTS) {
			if ((entry.hiddenParts & BodyParts.bit(part)) == 0) {
				continue;
			}
			if (checks[part.ordinal()] == BodyParts.Check.AWAY) {
				all.add(Issue.warning("part_away", "It hides " + part.name() + " but draws nothing where it is, so the player's own " + part.name() + " shows"));
			} else if (checks[part.ordinal()] == BodyParts.Check.MISSING) {
				all.add(Issue.warning("part_missing", "It hides " + part.name() + " but has nothing in its " + part.name() + " group, so the player's own " + part.name() + " shows"));
			}
		}
		return List.copyOf(all);
	}

	private void applySettings(LocalCosmetic entry, CosmeticSettingsFile.Data data) {
		entry.settingsRoot = data.root();
		entry.settingsModified = data.modified();
		entry.settingsForeign = data.foreign();
		entry.settingsProblem = data.problem();
		entry.nameOverride = data.name() == null || data.name().isBlank() ? null : BBModelParser.sanitizeName(data.name());
		entry.author = data.author();
		entry.description = data.description();
		entry.gradient = TileColors.of(data.root().get("gradient"));
		entry.savedSettings = Map.copyOf(data.animations());
		entry.savedPhysics = new LinkedHashMap<>(data.physics());
		entry.savedParticles = new LinkedHashMap<>(data.particles());
		entry.hiddenParts = 0;
		if (data.root().get("player") instanceof JsonObject player && player.get("hide") instanceof JsonObject hide) {
			for (Anchor part : BodyParts.PARTS) {
				JsonElement value = hide.get(part.name());
				if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() && value.getAsBoolean()) {
					entry.hiddenParts |= BodyParts.bit(part);
				}
			}
		}
		if (entry.model != null) {
			entry.issues = hidingIssues(entry.issues, entry);
		}
	}

	/** Re-reads a settings file edited outside the game. */
	/** Reads a cosmetic's settings file again right away (after it was edited in game), so the screens show it. */
	public void reloadSettingsNow(LocalCosmetic entry) {
		if (entries.get(entry.key) != entry || entry.model == null) {
			return;
		}
		entry.settingsModified = CosmeticSettingsFile.modified(entry.path);
		applySettings(entry, CosmeticSettingsFile.read(entry.path));
		changed();
	}

	private void reloadSettings(LocalCosmetic entry) {
		entry.settingsModified = CosmeticSettingsFile.modified(entry.path);
		Util.ioPool().execute(() -> {
			CosmeticSettingsFile.Data data = CosmeticSettingsFile.read(entry.path);
			Minecraft.getInstance().execute(() -> {
				if (entries.get(entry.key) == entry && entry.model != null) {
					applySettings(entry, data);
					changed();
				}
			});
		});
	}

	/** Writes the cosmetic's settings file. Returns false if it cannot be written (or belongs to another program). */
	private boolean writeSettings(LocalCosmetic entry) {
		if (entry.model == null || entry.settingsForeign || entry.isFeatured()) {
			return false;
		}
		long modified = CosmeticSettingsFile.write(entry.path, entry.settingsRoot, entry.model, entry.animationSettings(), entry.savedPhysics, entry.savedParticles);
		if (modified < 0) {
			OrbitClient.LOGGER.warn("Could not save {}", CosmeticSettingsFile.pathFor(entry.path));
			return false;
		}
		entry.settingsModified = modified;
		return true;
	}

	/**
	 * Finds a texture referenced by a model. Only PNG files inside the model's own folder (or its subfolders)
	 * are accepted, so a model can never pull arbitrary files from the disk into an uploaded cosmetic.
	 */
	/**
	 * A model's texture file from its folder, found by Blockbench's relative path, then by file name.
	 *
	 * @param newerThan only a file changed after this time (milliseconds; 0: any), so a texture edited outside
	 *                  Blockbench after the model was saved replaces the copy saved in the model, and saving the
	 *                  model in Blockbench again makes its own copy win
	 */
	static byte[] readTexture(Path modelDirectory, String relative, String absolute, String name, ModelLimits limits, long newerThan) {
		List<String> candidates = new ArrayList<>();
		if (relative != null) {
			candidates.add(relative);
		}
		for (String other : new String[] {absolute, name}) {
			if (other != null && !other.isBlank()) {
				String fileName = Path.of(other.replace('\\', '/').replaceAll(".*/", "")).toString();
				candidates.add(fileName);
				if (!fileName.toLowerCase(Locale.ROOT).endsWith(".png")) {
					candidates.add(fileName + ".png");
				}
			}
		}
		Path base = modelDirectory.toAbsolutePath().normalize();
		for (String candidate : candidates) {
			try {
				Path path = base.resolve(candidate.replace('\\', '/')).toAbsolutePath().normalize();
				if (!path.startsWith(base) || !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
					continue;
				}
				if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > limits.maxTotalTextureBytes()) {
					continue;
				}
				if (newerThan > 0 && Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toMillis() <= newerThan) {
					// Found, but the model's own copy is as recent: keep that one.
					return null;
				}
				byte[] png = Files.readAllBytes(path);
				if (PngInfo.read(png) != null) {
					return png;
				}
			} catch (IOException | RuntimeException ignored) {
				// try the next candidate
			}
		}
		return null;
	}

	/** The same file twice among the player's own cosmetics (or twice among claimed featured ones) is used once. */
	private void updateDuplicates() {
		Map<String, LocalCosmetic> first = new HashMap<>();
		for (LocalCosmetic entry : entries.values()) {
			entry.duplicateOf = null;
			if (entry.asset == null) {
				continue;
			}
			// Featured items are separate from the player's own: an editable copy is not a duplicate of the original.
			LocalCosmetic original = first.putIfAbsent((entry.isFeatured() ? "f:" : "u:") + entry.asset.hex(), entry);
			if (original != null) {
				entry.duplicateOf = original.key;
			}
		}
	}

	// ---------------------------------------------------------------- actions

	public void setLoaded(LocalCosmetic entry, boolean loaded) {
		if (entry.loaded == loaded) {
			return;
		}
		entry.loaded = loaded;
		state.equipped().remove(entry.key);
		if (loaded) {
			state.equipped().add(entry.key);
		}
		state.save();
		if (loaded) {
			Notifications.success(Component.translatable("orbit_cosmetic.notify.loaded", entry.displayName()), null);
		} else {
			Notifications.info(Component.translatable("orbit_cosmetic.notify.unloaded", entry.displayName()), null);
		}
		changed();
	}

	/** Chooses the alternate texture a cosmetic is worn with. */
	public void setStyle(LocalCosmetic entry, int style) {
		int chosen = Clamp.clamp(style, 0, TextureStyles.MAX - 1);
		if (entry.style == chosen) {
			return;
		}
		entry.style = chosen;
		if (chosen == 0) {
			state.styles().remove(entry.key);
		} else {
			state.styles().put(entry.key, chosen);
		}
		state.save();
		changed();
	}

	public void setAnimationSettings(LocalCosmetic entry, int index, AnimationSettings settings) {
		if (entry.model == null || index < 0 || index >= entry.model.animations().size()) {
			return;
		}
		AnimationClip clip = entry.model.animations().get(index);
		Map<String, AnimationSettings> updated = new LinkedHashMap<>(entry.savedSettings);
		updated.put(clip.name(), settings);
		entry.savedSettings = Map.copyOf(updated);
		writeSettings(entry);
		changed();
	}

	public void resetAnimationSettings(LocalCosmetic entry) {
		entry.savedSettings = Map.of();
		writeSettings(entry);
		changed();
	}

	/** Sets (or, with all axes off, keeps) the movement physics of one part. */
	public void setPhysics(LocalCosmetic entry, int bone, List<AxisDrive> axes) {
		String key = entry.boneKey(bone);
		if (key == null) {
			return;
		}
		Map<String, List<AxisDrive>> updated = new LinkedHashMap<>(entry.savedPhysics);
		if (!updated.containsKey(key) && updated.size() >= EquipCodec.MAX_PHYSICS_LINKS) {
			return;
		}
		updated.put(key, List.copyOf(axes));
		entry.savedPhysics = updated;
		writeSettings(entry);
		changed();
	}

	/** Makes a group a particle emitter, with the default settings (at most {@link ParticleSettings#MAX_EMITTERS}). */
	public void addParticles(LocalCosmetic entry, int bone) {
		if (entry.model != null && entry.particles().size() < ParticleSettings.MAX_EMITTERS && entry.particles().stream().noneMatch(p -> p.bone() == bone)) {
			setParticles(entry, CosmeticSettingsFile.newEmitter(entry.model, bone));
		}
	}

	/** A group stops being a particle emitter. */
	public void removeParticles(LocalCosmetic entry, int bone) {
		String key = entry.boneKey(bone);
		if (key == null || !entry.savedParticles.containsKey(key)) {
			return;
		}
		Map<String, CosmeticSettingsFile.SavedParticles> updated = new LinkedHashMap<>(entry.savedParticles);
		updated.remove(key);
		entry.savedParticles = updated;
		writeSettings(entry);
		changed();
	}

	/**
	 * Sets how a texture is animated: frames of this size stacked in the image, each shown {@code ticks} ticks (a
	 * frame as big as the image: not animated).
	 */
	public void setTextureAnimation(LocalCosmetic entry, int texture, int frameWidth, int frameHeight, int ticks) {
		if (entry.model == null || texture < 0 || texture >= entry.model.textures().size()) {
			return;
		}
		entry.settingsRoot = CosmeticSettingsFile.withTextureAnimation(entry.settingsRoot, entry.model.textures().get(texture).name(), frameWidth, frameHeight, ticks);
		writeSettings(entry);
		changed();
	}

	/**
	 * Makes a group, or an element ({@code unit}: see ArmorPart#unit), an armor part for {@code slot} (null: not armor
	 * any more), hiding Minecraft's own piece or not. At most
	 * {@link dev.orbit.cosmetic.common.armor.ArmorPart#MAX_PER_COSMETIC} parts.
	 */
	public void setArmor(LocalCosmetic entry, int unit, dev.orbit.cosmetic.common.armor.ArmorSlot slot, boolean hide) {
		if (entry.model == null || unit < 0 || unit >= entry.model.bones().size() + entry.model.elements().size()) {
			return;
		}
		int bones = entry.model.bones().size();
		List<dev.orbit.cosmetic.common.armor.ArmorPart> parts = entry.armorParts();
		if (slot != null && parts.size() >= dev.orbit.cosmetic.common.armor.ArmorPart.MAX_PER_COSMETIC && parts.stream().noneMatch(p -> p.unit(bones) == unit)) {
			return;
		}
		entry.settingsRoot = CosmeticSettingsFile.withArmor(entry.settingsRoot, entry.model, unit, slot, hide);
		writeSettings(entry);
		changed();
	}

	/** Sets a cosmetic's scale of the player's look (1 removes it from the settings file). */
	public void setBodyScale(LocalCosmetic entry, float scale) {
		float value = BodyParts.clampScale(scale);
		JsonObject root = entry.settingsRoot.deepCopy();
		JsonObject player = root.get("player") instanceof JsonObject object ? object : new JsonObject();
		if (Math.abs(value - 1) < 0.005F) {
			player.remove("scale");
		} else {
			player.addProperty("scale", Math.round(value * 100) / 100F);
		}
		putPlayer(root, player);
		entry.settingsRoot = root;
		writeSettings(entry);
		changed();
	}

	/** Renames a group in a cosmetic's model file; it is read again right after. False when it could not be. */
	public boolean renameGroup(LocalCosmetic entry, int bone, String name) {
		String clean = BBModelParser.sanitizeName(name);
		if (entry.isFeatured() || entry.model == null || entry.bytes == null || bone < 0 || bone >= entry.model.bones().size() || clean.isEmpty()) {
			return false;
		}
		try {
			return writeModel(entry, ModelNames.renameGroup(entry.bytes, entry.model.bones().get(bone), clean));
		} catch (BBModelParser.InvalidModelException e) {
			return false;
		}
	}

	/** The same for a texture, with what the settings file says about it. */
	public boolean renameTexture(LocalCosmetic entry, int texture, String name) {
		String clean = BBModelParser.sanitizeName(name);
		if (entry.isFeatured() || entry.model == null || entry.bytes == null || texture < 0 || texture >= entry.model.textures().size() || clean.isEmpty()) {
			return false;
		}
		String before = entry.model.textures().get(texture).name();
		try {
			if (!writeModel(entry, ModelNames.renameTexture(entry.bytes, entry.model.textures().get(texture), clean))) {
				return false;
			}
		} catch (BBModelParser.InvalidModelException e) {
			return false;
		}
		JsonObject root = entry.settingsRoot.deepCopy();
		if (root.get("textures") instanceof JsonObject textures && textures.has(before)) {
			textures.add(clean, textures.remove(before));
		}
		entry.settingsRoot = root;
		Map<String, CosmeticSettingsFile.SavedParticles> particles = new LinkedHashMap<>();
		entry.savedParticles.forEach((key, saved) -> particles.put(key, before.equals(saved.texture()) ? new CosmeticSettingsFile.SavedParticles(clean, saved.settings()) : saved));
		entry.savedParticles = particles;
		writeSettings(entry);
		return true;
	}

	/** Puts new content in a cosmetic's model file (null: nothing to change) and reads it again. */
	private boolean writeModel(LocalCosmetic entry, byte[] content) {
		if (content == null) {
			return false;
		}
		Path next = entry.path.resolveSibling(entry.path.getFileName() + ".tmp");
		try {
			Files.write(next, content);
			Files.move(next, entry.path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Could not save {}", entry.path, e);
			return false;
		}
		reload();
		return true;
	}

	/** Sets how much the wearer's cape swings with a cosmetic (1 removes it from the settings file). */
	public void setCapeMovement(LocalCosmetic entry, float amount) {
		JsonObject root = entry.settingsRoot.deepCopy();
		JsonObject player = root.get("player") instanceof JsonObject object ? object : new JsonObject();
		if (amount > 0.995F) {
			player.remove("cape_movement");
		} else {
			player.addProperty("cape_movement", Math.round(Math.max(0, amount) * 100) / 100F);
		}
		putPlayer(root, player);
		entry.settingsRoot = root;
		writeSettings(entry);
		changed();
	}

	/** Shows a part ({@code unit}: see ArmorPart#unit) with slim arms (TRUE), with classic ones (FALSE) or with both (null). */
	public void setArms(LocalCosmetic entry, int unit, Boolean slim) {
		if (entry.model == null || unit < 0 || unit >= entry.model.bones().size() + entry.model.elements().size()) {
			return;
		}
		if (slim != null && entry.armsParts().size() >= dev.orbit.cosmetic.common.model.ArmsPart.MAX_PER_COSMETIC
			&& entry.armsParts().stream().noneMatch(part -> part.unit() == unit)) {
			return;
		}
		entry.settingsRoot = CosmeticSettingsFile.withArms(entry.settingsRoot, entry.model, unit, slim);
		writeSettings(entry);
		changed();
	}

	/** Back to the texture animations the model file sets. */
	public void resetTextureAnimations(LocalCosmetic entry) {
		if (entry.settingsRoot.has("textures")) {
			entry.settingsRoot = entry.settingsRoot.deepCopy();
			entry.settingsRoot.remove("textures");
			writeSettings(entry);
			changed();
		}
	}

	/** Sets the settings of one particle emitter. */
	public void setParticles(LocalCosmetic entry, ParticleSettings settings) {
		String key = entry.boneKey(settings.bone());
		if (key == null) {
			return;
		}
		Map<String, CosmeticSettingsFile.SavedParticles> updated = new LinkedHashMap<>(entry.savedParticles);
		String texture = settings.texture() >= 0 && settings.texture() < entry.model.textures().size() ? entry.model.textures().get(settings.texture()).name() : null;
		updated.put(key, new CosmeticSettingsFile.SavedParticles(texture, settings));
		entry.savedParticles = updated;
		writeSettings(entry);
		changed();
	}

	public void removePhysics(LocalCosmetic entry, int bone) {
		String key = entry.boneKey(bone);
		if (key == null || !entry.savedPhysics.containsKey(key)) {
			return;
		}
		Map<String, List<AxisDrive>> updated = new LinkedHashMap<>(entry.savedPhysics);
		updated.remove(key);
		entry.savedPhysics = updated;
		if (entry.model != null) {
			entry.settingsRoot = CosmeticSettingsFile.withAvoidBlocks(entry.settingsRoot, entry.model, bone, 0);
			entry.settingsRoot = CosmeticSettingsFile.withInside(entry.settingsRoot, entry.model, bone, CosmeticSettingsFile.InsideSetting.OFF);
			entry.settingsRoot = CosmeticSettingsFile.withWhen(entry.settingsRoot, entry.model, bone, dev.orbit.cosmetic.common.anim.ActionCondition.ALWAYS);
		}
		writeSettings(entry);
		changed();
	}

	/**
	 * Gives another group the same movement settings as {@code from} (its axes, how far it avoids blocks, whether
	 * the groups inside it move too and when it moves).
	 *
	 * @return false when {@code to} cannot have them (the cosmetic already has the most movement parts)
	 */
	public boolean copyPhysics(LocalCosmetic entry, int from, int to) {
		List<AxisDrive> axes = entry.physicsFor(from);
		if (entry.model == null || axes == null || from == to) {
			return false;
		}
		boolean existed = entry.physicsFor(to) != null;
		setPhysics(entry, to, axes);
		if (!existed && entry.physicsFor(to) == null) {
			return false;
		}
		setAvoidBlocks(entry, to, entry.avoidBlocksFor(from));
		setInside(entry, to, entry.insideFor(from));
		setWhen(entry, to, entry.whenFor(from));
		return true;
	}

	/** When a movement part moves: always, or only / except while the wearer does some actions. */
	public void setWhen(LocalCosmetic entry, int bone, dev.orbit.cosmetic.common.anim.ActionCondition condition) {
		if (entry.model == null || bone < 0 || bone >= entry.model.bones().size()) {
			return;
		}
		entry.settingsRoot = CosmeticSettingsFile.withWhen(entry.settingsRoot, entry.model, bone, condition);
		writeSettings(entry);
		changed();
	}

	/** How far a movement part bends away from blocks, in degrees (0: it goes through them). */
	public void setAvoidBlocks(LocalCosmetic entry, int bone, int degrees) {
		if (entry.model == null || bone < 0 || bone >= entry.model.bones().size()) {
			return;
		}
		entry.settingsRoot = CosmeticSettingsFile.withAvoidBlocks(entry.settingsRoot, entry.model, bone, degrees);
		writeSettings(entry);
		changed();
	}

	/** Whether a movement part's movement goes to the groups inside it, and how. */
	public void setInside(LocalCosmetic entry, int bone, CosmeticSettingsFile.InsideSetting setting) {
		if (entry.model == null || bone < 0 || bone >= entry.model.bones().size()) {
			return;
		}
		entry.settingsRoot = CosmeticSettingsFile.withInside(entry.settingsRoot, entry.model, bone, setting);
		writeSettings(entry);
		changed();
	}

	/** Deletes the model, its settings file and its folder if nothing else is in it. The caller confirms first. */
	public boolean remove(LocalCosmetic entry) {
		try {
			Files.deleteIfExists(entry.path);
			if (!entry.settingsForeign) {
				Files.deleteIfExists(CosmeticSettingsFile.pathFor(entry.path));
			}
			Path folder = entry.path.getParent();
			if (!folder.equals(paths.cosmetics()) && !folder.equals(paths.featuredCosmetics())) {
				try (Stream<Path> rest = Files.list(folder)) {
					if (rest.findAny().isEmpty()) {
						Files.delete(folder);
					}
				}
			}
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Could not delete {}", entry.path, e);
			return false;
		}
		entries.remove(entry.key);
		state.equipped().remove(entry.key);
		state.styles().remove(entry.key);
		state.save();
		if (entry.asset != null) {
			OrbitClient.get().registry().invalidate(entry.asset);
		}
		updateDuplicates();
		changed();
		return true;
	}

	/**
	 * Copies .bbmodel files into the orbit folder, embedding textures found next to them.
	 *
	 * @return one human-readable line per file
	 */
	public List<String> importFiles(List<Path> files) {
		List<String> report = new ArrayList<>();
		ModelLimits limits = OrbitClient.get().config().modelLimits();
		for (Path source : files) {
			String fileName = source.getFileName().toString();
			if (!fileName.toLowerCase(Locale.ROOT).endsWith(".bbmodel")) {
				report.add(fileName + ": not a .bbmodel file");
				continue;
			}
			try {
				if (!Files.isRegularFile(source) || Files.size(source) > limits.maxFileBytes()) {
					report.add(fileName + ": missing or larger than " + limits.maxFileBytes() / 1024 + " KiB");
					continue;
				}
				byte[] raw = Files.readAllBytes(source);
				long saved = Files.getLastModifiedTime(source).toMillis();
				TextureEmbedder.Result embedded = TextureEmbedder.embed(raw, limits, (relative, absolute, name) -> readTexture(source.getParent(), relative, absolute, name, limits, 0),
					(relative, absolute, name) -> readTexture(source.getParent(), relative, absolute, name, limits, saved));
				AssetId id = AssetId.of(embedded.bytes());
				LocalCosmetic existing = entries.values().stream().filter(e -> id.equals(e.asset)).findFirst().orElse(null);
				if (existing != null) {
					report.add(fileName + ": already in the library as " + existing.key);
					continue;
				}
				String base = stripExtension(sanitizeFileName(fileName));
				Path folder = uniqueFolder(paths.cosmetics(), base);
				Files.createDirectories(folder);
				Path target = folder.resolve(base + ".bbmodel");
				Path temp = target.resolveSibling(target.getFileName() + ".tmp");
				Files.write(temp, embedded.bytes());
				Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
				// Bring the cosmetic's settings along when they were shared with it.
				Path settings = CosmeticSettingsFile.pathFor(source);
				boolean withSettings = CosmeticSettingsFile.isSettingsFile(settings);
				if (withSettings) {
					Files.copy(settings, CosmeticSettingsFile.pathFor(target), StandardCopyOption.REPLACE_EXISTING);
				}
				report.add(fileName + ": imported" + (withSettings ? " with its settings" : "") + (embedded.missing() > 0 ? " (some textures were not found)" : ""));
			} catch (IOException | BBModelParser.InvalidModelException e) {
				report.add(fileName + ": " + e.getMessage());
			}
		}
		reload();
		return report;
	}

	/**
	 * Saves a cosmetic claimed from the featured catalog into {@code Orbit/Cosmetics/<name>/} and equips it once it is
	 * checked. The bytes must already match the catalog's SHA-256; they are written unchanged so the cosmetic keeps
	 * the same identity as on Orbit Cloud.
	 *
	 * @return the existing entry if this cosmetic is already in the library (it is equipped), otherwise null
	 */
	public LocalCosmetic installFeatured(String name, byte[] bytes, byte[] settings, JsonElement gradient, int style) throws IOException {
		return installFeatured(name, bytes, settings, gradient, style, true);
	}

	/** Like the other; {@code equip} false only adds it to the wardrobe (restored from Orbit Cloud). */
	public LocalCosmetic installFeatured(String name, byte[] bytes, byte[] settings, JsonElement gradient, int style, boolean equip) throws IOException {
		AssetId id = AssetId.of(bytes);
		LocalCosmetic existing = findFeatured(id);
		if (existing != null) {
			if (equip) {
				setLoaded(existing, true);
			}
			return existing;
		}
		String base = folderName(name);
		Path folder = uniqueFolder(paths.featuredCosmetics(), base);
		Files.createDirectories(folder);
		Path target = folder.resolve(folder.getFileName() + ".bbmodel");
		byte[] settingsFile = settings != null && CosmeticSettingsFile.isSettingsJson(settings) ? settings : null;
		if (gradient != null) {
			// The catalog's tile colours go into the settings file, which then exists even for cosmetics without one.
			settingsFile = CosmeticSettingsFile.withGradient(settingsFile, target.getFileName().toString(), gradient);
		}
		if (settingsFile != null) {
			// Written first, so the model is read with its animation and physics settings.
			Path settingsPath = CosmeticSettingsFile.pathFor(target);
			Path settingsTemp = settingsPath.resolveSibling(settingsPath.getFileName() + ".tmp");
			Files.write(settingsTemp, settingsFile);
			Files.move(settingsTemp, settingsPath, StandardCopyOption.REPLACE_EXISTING);
		}
		Path temp = target.resolveSibling(target.getFileName() + ".tmp");
		Files.write(temp, bytes);
		Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
		if (equip) {
			state.equipped().add(keyOf(target));
		}
		if (style > 0) {
			state.styles().put(keyOf(target), Math.min(style, TextureStyles.MAX - 1));
		}
		state.save();
		reload();
		return null;
	}

	/**
	 * Replaces a claimed featured cosmetic with the catalog's current version (model and settings file). It keeps its
	 * place: same folder, still equipped, same style.
	 */
	public void updateFeatured(LocalCosmetic entry, byte[] bytes, byte[] settings, JsonElement gradient) throws IOException {
		byte[] settingsFile = settings != null && CosmeticSettingsFile.isSettingsJson(settings) ? settings : null;
		if (gradient != null) {
			settingsFile = CosmeticSettingsFile.withGradient(settingsFile, entry.path.getFileName().toString(), gradient);
		}
		if (settingsFile != null) {
			Path settingsPath = CosmeticSettingsFile.pathFor(entry.path);
			Path settingsTemp = settingsPath.resolveSibling(settingsPath.getFileName() + ".tmp");
			Files.write(settingsTemp, settingsFile);
			Files.move(settingsTemp, settingsPath, StandardCopyOption.REPLACE_EXISTING);
		}
		Path temp = entry.path.resolveSibling(entry.path.getFileName() + ".tmp");
		Files.write(temp, bytes);
		Files.move(temp, entry.path, StandardCopyOption.REPLACE_EXISTING);
		reload();
	}

	/**
	 * Makes an editable copy of a claimed featured cosmetic: its folder is copied into Orbit/Cosmetics, where the copy
	 * can be changed. The claimed one stays as it is (and stays equipped if it was).
	 */
	public void makeEditable(LocalCosmetic entry) throws IOException {
		if (!entry.isFeatured()) {
			return;
		}
		Path source = entry.path.getParent();
		Path target = uniqueFolder(paths.cosmetics(), source.getFileName().toString());
		Files.createDirectories(target);
		try (Stream<Path> files = Files.list(source)) {
			for (Path file : files.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).toList()) {
				Files.copy(file, target.resolve(file.getFileName()));
			}
		}
		reload();
	}

	/**
	 * Wears exactly these cosmetics (keys) with these alternate textures, as an outfit does. Keys of cosmetics that are
	 * gone are left out.
	 */
	public void wear(List<String> keys, Map<String, Integer> styles) {
		state.equipped().clear();
		for (LocalCosmetic entry : entries.values()) {
			entry.loaded = keys.contains(entry.key);
			if (entry.loaded) {
				state.equipped().add(entry.key);
			}
			Integer style = styles.get(entry.key);
			if (style != null) {
				entry.style = Clamp.clamp(style, 0, TextureStyles.MAX - 1);
				if (entry.style == 0) {
					state.styles().remove(entry.key);
				} else {
					state.styles().put(entry.key, entry.style);
				}
			}
		}
		state.save();
		changed();
	}

	/** A folder name for a display name: "Cool Wings" becomes "Cool_Wings", which shows as "Cool Wings" again. */
	public static String folderName(String name) {
		String cleaned = name.trim().replace(' ', '_').replaceAll("[^A-Za-z0-9._-]", "");
		return cleaned.isEmpty() || cleaned.startsWith(".") ? "cosmetic" + cleaned : cleaned;
	}

	public static Path uniqueFolder(Path directory, String base) {
		Path folder = directory.resolve(base);
		for (int i = 2; Files.exists(folder); i++) {
			folder = directory.resolve(base + "_" + i);
		}
		return folder;
	}

	/**
	 * Writes a new cosmetic template straight into a folder of its own in Orbit/Cosmetics (new_cosmetic, new_cosmetic_2,
	 * ...), with a short guide next to it, and returns its path. It shows up in the menu right away.
	 */
	public Path createTemplate() throws IOException {
		Path folder = uniqueFolder(paths.cosmetics(), "new_cosmetic");
		Files.createDirectories(folder);
		Path target = folder.resolve(folder.getFileName() + ".bbmodel");
		Files.writeString(folder.resolve("HOW_TO.txt"), TemplateGenerator.guide(), StandardCharsets.UTF_8);
		Files.write(target, TemplateGenerator.generate(folder.getFileName().toString()));
		return target;
	}

	/**
	 * Like {@link #createTemplate()}, for a player model (the whole player as geometry on the wearer's skin, hiding
	 * the player's own parts): Orbit/Cosmetics/new_player_model/, with its guide and settings.
	 */
	public Path createPlayerModelTemplate() throws IOException {
		Path folder = uniqueFolder(paths.cosmetics(), "new_player_model");
		Files.createDirectories(folder);
		Path target = folder.resolve(folder.getFileName() + ".bbmodel");
		Files.writeString(folder.resolve("HOW_TO.txt"), TemplateGenerator.playerModelGuide(), StandardCharsets.UTF_8);
		Files.writeString(CosmeticSettingsFile.pathFor(target), TemplateGenerator.playerModelSettings(target.getFileName().toString()), StandardCharsets.UTF_8);
		Files.write(target, TemplateGenerator.generatePlayerModel(folder.getFileName().toString()));
		return target;
	}

	/** Whether a cosmetic hides one of the player's own parts ({@code "player": {"hide": {...}}}). */
	public void setHidden(LocalCosmetic entry, Anchor part, boolean hidden) {
		int value = hidden ? entry.hiddenParts | BodyParts.bit(part) : entry.hiddenParts & ~BodyParts.bit(part);
		if (value == entry.hiddenParts || entry.isFeatured()) {
			return;
		}
		entry.hiddenParts = value;
		JsonObject root = entry.settingsRoot.deepCopy();
		JsonObject player = root.get("player") instanceof JsonObject object ? object : new JsonObject();
		JsonObject hide = new JsonObject();
		for (Anchor anchor : BodyParts.PARTS) {
			if ((value & BodyParts.bit(anchor)) != 0) {
				hide.addProperty(anchor.name(), true);
			}
		}
		if (hide.size() == 0) {
			player.remove("hide");
		} else {
			player.add("hide", hide);
		}
		putPlayer(root, player);
		entry.settingsRoot = root;
		if (entry.model != null) {
			entry.issues = hidingIssues(entry.issues, entry);
		}
		writeSettings(entry);
		changed();
	}

	/** Puts the {@code "player"} settings back, or removes them when empty. */
	private static void putPlayer(JsonObject root, JsonObject player) {
		if (player.size() == 0) {
			root.remove("player");
		} else {
			root.add("player", player);
		}
	}

	static String stripExtension(String fileName) {
		return fileName.toLowerCase(Locale.ROOT).endsWith(".bbmodel") ? fileName.substring(0, fileName.length() - ".bbmodel".length()) : fileName;
	}

	private static String sanitizeFileName(String fileName) {
		String cleaned = fileName.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
		return cleaned.isEmpty() || cleaned.startsWith(".") ? "cosmetic" + cleaned + ".bbmodel" : cleaned;
	}

	/** Parser messages can quote Java exception names, which mean nothing to players; this removes them. */
	public static String readable(String message) {
		return message.replaceAll("(?:[a-z0-9_]+\\.)+[A-Za-z0-9_]*(?:Exception|Error): ", "");
	}

	public static Comparator<LocalCosmetic> byName() {
		return Comparator.comparing(entry -> entry.displayName().toLowerCase(Locale.ROOT));
	}
}
