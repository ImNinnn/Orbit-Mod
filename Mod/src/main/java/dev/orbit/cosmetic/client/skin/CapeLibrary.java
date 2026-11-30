package dev.orbit.cosmetic.client.skin;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.model.OrbitCape;
import dev.orbit.cosmetic.common.protocol.AssetId;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** The player's Orbit capes: PNG files in {@code Orbit/Capes} laid out like a Minecraft cape (see {@link OrbitCape}). */
public final class CapeLibrary {
	private static final int MAX_FILES = 256;

	/**
	 * One cape file.
	 *
	 * @param key its file name, which outfits and the state file use
	 * @param png its picture, with nothing but the pixels
	 * @param file what is shared: the picture in a model
	 * @param asset the shared file's hash
	 */
	public record LocalCape(Path path, String key, String name, byte[] png, byte[] file, AssetId asset) {
	}

	private final Path folder;
	private final List<Runnable> listeners = new ArrayList<>();
	private List<LocalCape> capes = List.of();
	private boolean scanning;
	private boolean rescan;

	public CapeLibrary(Path folder) {
		this.folder = folder;
	}

	public Path folder() {
		return folder;
	}

	public List<LocalCape> capes() {
		return capes;
	}

	public LocalCape find(String key) {
		return key == null ? null : capes.stream().filter(cape -> cape.key().equals(key)).findFirst().orElse(null);
	}

	/** The cape shared as this file, or null. */
	public LocalCape find(AssetId asset) {
		return capes.stream().filter(cape -> cape.asset().equals(asset)).findFirst().orElse(null);
	}

	public void addListener(Runnable listener) {
		listeners.add(listener);
	}

	public void removeListener(Runnable listener) {
		listeners.remove(listener);
	}

	public void reload() {
		if (scanning) {
			rescan = true;
			return;
		}
		scanning = true;
		Util.ioPool().execute(() -> {
			List<LocalCape> found = scan();
			Minecraft.getInstance().execute(() -> {
				scanning = false;
				capes = found;
				List.copyOf(listeners).forEach(Runnable::run);
				if (rescan) {
					rescan = false;
					reload();
				}
			});
		});
	}

	private List<LocalCape> scan() {
		if (!Files.isDirectory(folder)) {
			return List.of();
		}
		List<LocalCape> result = new ArrayList<>();
		try (Stream<Path> files = Files.list(folder)) {
			for (Path path : files.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")).sorted().limit(MAX_FILES).toList()) {
				LocalCape cape = read(path);
				if (cape != null) {
					result.add(cape);
				}
			}
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Could not list {}", folder, e);
		}
		result.sort(Comparator.comparing(cape -> cape.name().toLowerCase(Locale.ROOT)));
		return List.copyOf(result);
	}

	private static LocalCape read(Path path) {
		try {
			if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > OrbitCape.MAX_PNG_BYTES) {
				return null;
			}
			byte[] bytes = Files.readAllBytes(path);
			byte[] png = OrbitCape.fits(bytes) ? OrbitCape.clean(bytes) : null;
			if (png == null) {
				return null;
			}
			String file = path.getFileName().toString();
			byte[] shared = OrbitCape.wrap(png);
			return new LocalCape(path, file, file.substring(0, file.length() - ".png".length()).replace('_', ' ').trim(), png, shared, AssetId.of(shared));
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/** Saves a cape into the folder as {@code <name>.png} and returns its key. */
	public String save(String name, byte[] png) throws IOException {
		Files.createDirectories(folder);
		String base = SkinLibrary.fileName(name, "cape");
		Path target = folder.resolve(base + ".png");
		for (int i = 2; Files.exists(target); i++) {
			target = folder.resolve(base + "_" + i + ".png");
		}
		Path temp = target.resolveSibling(target.getFileName() + ".tmp");
		Files.write(temp, png);
		Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
		reload();
		return target.getFileName().toString();
	}

	public boolean delete(LocalCape cape) {
		try {
			Files.deleteIfExists(cape.path());
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Could not delete {}", cape.path(), e);
			return false;
		}
		reload();
		return true;
	}
}
