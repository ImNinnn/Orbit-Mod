package dev.orbit.cosmetic.client.screenshot;

import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.video.VideoTools;
import dev.orbit.cosmetic.common.video.VideoInfo;
import dev.orbit.cosmetic.common.video.VideoJobs;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The player's screenshots and videos: the game's {@code screenshots} and {@code recordings} folders, each with a
 * {@code favorites} folder in it. Also small preview textures of them (thumbnails), made in the background and kept
 * until released, and the videos' lengths. Game thread only, except where noted.
 */
public final class ScreenshotLibrary {
	/** The most pixels a picture may have to be read (twice an 8K screen). */
	private static final long MAX_PIXELS = 2L * 7680 * 4320;
	/** One screenshot or video file. */
	public record Shot(Path path, long modified, boolean favorite) {
		public String name() {
			return path.getFileName().toString();
		}

		public boolean isVideo() {
			return ScreenshotLibrary.isVideoName(name());
		}

		/** The name without its extension. */
		public String stem() {
			return stripExtension(name());
		}
	}

	/** A preview texture: its id and its size in pixels. */
	public record Thumbnail(Identifier id, int width, int height) {
	}

	private static final int MAX_FILES = 2000;
	private final Map<Path, Thumbnail> thumbnails = new HashMap<>();
	private final Map<Path, Integer> thumbnailSizes = new HashMap<>();
	private final java.util.Set<Path> loading = new java.util.HashSet<>();
	private final java.util.Set<Path> failed = new java.util.HashSet<>();
	private final Map<Path, VideoInfo> infos = new HashMap<>();
	private final java.util.Set<Path> readingInfos = new java.util.HashSet<>();
	private int nextTexture;

	public Path folder() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots");
	}

	public Path favorites() {
		return folder().resolve("favorites");
	}

	public Path videos() {
		return dev.orbit.cosmetic.client.video.Recorder.folder();
	}

	public Path favoriteVideos() {
		return videos().resolve("favorites");
	}

	/** Every screenshot and video, newest first. */
	public List<Shot> list() {
		List<Shot> shots = new ArrayList<>();
		scan(folder(), false, false, shots);
		scan(favorites(), true, false, shots);
		scan(videos(), false, true, shots);
		scan(favoriteVideos(), true, true, shots);
		shots.sort(Comparator.comparingLong(Shot::modified).reversed());
		return shots.size() > MAX_FILES ? shots.subList(0, MAX_FILES) : shots;
	}

	/** Every screenshot (no videos), newest first. */
	public List<Shot> pictures() {
		return list().stream().filter(shot -> !shot.isVideo()).toList();
	}

	private static void scan(Path folder, boolean favorite, boolean videos, List<Shot> into) {
		if (!Files.isDirectory(folder)) {
			return;
		}
		try (Stream<Path> files = Files.list(folder)) {
			for (Path path : files.filter(videos ? ScreenshotLibrary::isVideo : ScreenshotLibrary::isImage).toList()) {
				into.add(new Shot(path, Files.getLastModifiedTime(path).toMillis(), favorite));
			}
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Could not list {}", folder, e);
		}
	}

	static boolean isImage(Path path) {
		String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
		return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && name.endsWith(".png") && !name.startsWith(".");
	}

	static boolean isVideo(Path path) {
		String name = path.getFileName().toString();
		return isVideoName(name) && !name.startsWith(".") && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
	}

	public static boolean isVideoName(String name) {
		return name.toLowerCase(Locale.ROOT).endsWith(".mp4");
	}

	/** A file name's extension with its dot, if it is one of ours. */
	private static String extension(String name) {
		return isVideoName(name) || name.toLowerCase(Locale.ROOT).endsWith(".png") ? name.substring(name.length() - 4) : "";
	}

	public static String stripExtension(String name) {
		return name.substring(0, name.length() - extension(name).length());
	}

	/** The screenshot or video at a path (it may have just been saved). */
	public Shot shot(Path path) {
		long modified;
		try {
			modified = Files.getLastModifiedTime(path).toMillis();
		} catch (IOException e) {
			modified = System.currentTimeMillis();
		}
		return new Shot(path, modified, path.getParent() != null && (path.getParent().equals(favorites()) || path.getParent().equals(favoriteVideos())));
	}

	/** Moves a screenshot into (or out of) the favourites folder. Returns where it is now. */
	public Shot toggleFavorite(Shot shot) {
		Path target = shot.isVideo() ? shot.favorite() ? videos() : favoriteVideos() : shot.favorite() ? folder() : favorites();
		try {
			Files.createDirectories(target);
			Path moved = Files.move(shot.path(), unique(target, shot.name()));
			forget(shot.path());
			return new Shot(moved, shot.modified(), !shot.favorite());
		} catch (IOException e) {
			Notifications.error(Component.translatable("orbit_cosmetic.screenshots.failed"), Component.literal(e.getMessage()));
			return shot;
		}
	}

	/** Renames a screenshot (the extension is kept). Returns where it is now. */
	public Shot rename(Shot shot, String name) {
		String clean = cleanName(name);
		String extension = extension(shot.name());
		if (clean.isEmpty() || (clean + extension).equals(shot.name())) {
			return shot;
		}
		try {
			Path moved = Files.move(shot.path(), unique(shot.path().getParent(), clean + extension));
			forget(shot.path());
			return new Shot(moved, shot.modified(), shot.favorite());
		} catch (IOException e) {
			Notifications.error(Component.translatable("orbit_cosmetic.screenshots.failed"), Component.literal(e.getMessage()));
			return shot;
		}
	}

	public boolean delete(Shot shot) {
		try {
			Files.deleteIfExists(shot.path());
			forget(shot.path());
			return true;
		} catch (IOException e) {
			Notifications.error(Component.translatable("orbit_cosmetic.screenshots.failed"), Component.literal(e.getMessage()));
			return false;
		}
	}

	/** A file name without what file systems refuse, and without the extension. */
	public static String cleanName(String name) {
		String base = stripExtension(name.trim());
		return base.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").replaceAll("^\\.+", "").trim();
	}

	/** {@code name} in {@code folder}, or {@code name (2)}, {@code name (3)}... when taken. */
	public static Path unique(Path folder, String name) {
		Path candidate = folder.resolve(name);
		String base = stripExtension(name);
		String extension = extension(name);
		for (int i = 2; Files.exists(candidate); i++) {
			candidate = folder.resolve(base + " (" + i + ")" + extension);
		}
		return candidate;
	}

	// ---------------------------------------------------------------- previews

	/**
	 * A preview of a screenshot no bigger than {@code maxSize} pixels, or null while it is being made (in the
	 * background; asking again later returns it).
	 */
	public @Nullable Thumbnail thumbnail(Path path, int maxSize) {
		Thumbnail known = thumbnails.get(path);
		if (known != null && thumbnailSizes.getOrDefault(path, 0) >= maxSize) {
			return known;
		}
		if (!failed.contains(path) && loading.add(path)) {
			Util.ioPool().execute(() -> {
				OrbitImage image = isVideoName(path.getFileName().toString()) ? readStill(path, maxSize) : readScaled(path, maxSize);
				Minecraft.getInstance().execute(() -> {
					loading.remove(path);
					if (image == null) {
						// Not again and again: a video that cannot be read, or no ffmpeg yet.
						failed.add(path);
						return;
					}
					forget(path);
					Identifier id = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "screenshot/" + nextTexture++);
					int width = image.width();
					int height = image.height();
					OrbitTextures.register(id, "Orbit screenshot " + path.getFileName(), image);
					thumbnails.put(path, new Thumbnail(id, width, height));
					thumbnailSizes.put(path, maxSize);
				});
			});
		}
		return known;
	}

	/** A video's length, size and sound; null while it is being read (ask again later), or when it cannot be. */
	public @Nullable VideoInfo info(Path video) {
		VideoInfo known = infos.get(video);
		if (known == null && !readingInfos.contains(video)) {
			readingInfos.add(video);
			Util.ioPool().execute(() -> {
				try {
					VideoInfo read = VideoTools.required().info(video);
					Minecraft.getInstance().execute(() -> {
						if (read != null) {
							infos.put(video, read);
							readingInfos.remove(video);
						}
					});
				} catch (IOException e) {
					OrbitClient.LOGGER.debug("Videos: could not read {}: {}", video, e.toString());
				}
			});
		}
		return known;
	}

	/** A video's first picture. Any thread. */
	private static @Nullable OrbitImage readStill(Path video, int maxSize) {
		try {
			return OrbitImage.read(VideoJobs.still(VideoTools.required(), video, 0, maxSize));
		} catch (IOException | RuntimeException e) {
			OrbitClient.LOGGER.debug("Videos: no preview of {}: {}", video, e.toString());
			return null;
		}
	}

	/** Whether a picture says it is larger than any screenshot: a friend's tiny file can claim to be enormous, and reading it would fill the memory. */
	private static boolean tooLarge(Path path) {
		try (var in = javax.imageio.ImageIO.createImageInputStream(path.toFile())) {
			var readers = in == null ? java.util.Collections.<javax.imageio.ImageReader>emptyIterator() : javax.imageio.ImageIO.getImageReaders(in);
			if (!readers.hasNext()) {
				return false; // not one Java knows: read (and refused) as before
			}
			var reader = readers.next();
			try {
				reader.setInput(in);
				return (long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS;
			} finally {
				reader.dispose();
			}
		} catch (IOException | RuntimeException e) {
			return false;
		}
	}

	/** Reads an image and shrinks it to fit {@code maxSize} (averaging pixels). Any thread. */
	public static @Nullable OrbitImage readScaled(Path path, int maxSize) {
		if (tooLarge(path)) {
			OrbitClient.LOGGER.warn("Not read, too large: {}", path);
			return null;
		}
		try (InputStream in = Files.newInputStream(path); OrbitImage full = OrbitImage.read(in)) {
			int step = Math.max(1, (int) Math.ceil(Math.max(full.width(), full.height()) / (double) maxSize));
			int width = Math.max(1, full.width() / step);
			int height = Math.max(1, full.height() / step);
			OrbitImage small = OrbitImage.create(width, height);
			for (int y = 0; y < height; y++) {
				for (int x = 0; x < width; x++) {
					long a = 0;
					long r = 0;
					long g = 0;
					long b = 0;
					int count = 0;
					for (int dy = 0; dy < step; dy++) {
						for (int dx = 0; dx < step; dx++) {
							int pixel = full.pixel(x * step + dx, y * step + dy);
							a += pixel >>> 24;
							r += pixel >> 16 & 0xFF;
							g += pixel >> 8 & 0xFF;
							b += pixel & 0xFF;
							count++;
						}
					}
					small.setPixel(x, y, (int) (a / count) << 24 | (int) (r / count) << 16 | (int) (g / count) << 8 | (int) (b / count));
				}
			}
			return small;
		} catch (IOException | RuntimeException e) {
			OrbitClient.LOGGER.warn("Could not read {}", path, e);
			return null;
		}
	}

	/** Drops the preview of a file (it changed or moved). */
	public void forget(Path path) {
		Thumbnail thumbnail = thumbnails.remove(path);
		thumbnailSizes.remove(path);
		failed.remove(path);
		infos.remove(path);
		readingInfos.remove(path);
		if (thumbnail != null) {
			OrbitTextures.release(thumbnail.id());
		}
	}

	/** Frees every preview (when the screenshot screens close). */
	public void releaseAll() {
		for (Path path : List.copyOf(thumbnails.keySet())) {
			forget(path);
		}
		failed.clear();
		readingInfos.clear();
	}

	/** Copies a file next to itself with another name, for edits saved as a copy. */
	public static Path copyNextTo(Path source, String name) throws IOException {
		Path target = unique(source.getParent(), cleanName(name) + extension(source.getFileName().toString()));
		Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
		return target;
	}
}
