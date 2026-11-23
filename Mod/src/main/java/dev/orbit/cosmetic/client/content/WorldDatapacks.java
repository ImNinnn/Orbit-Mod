package dev.orbit.cosmetic.client.content;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.content.ContentKind;
import dev.orbit.cosmetic.common.content.InstalledContent;
import net.minecraft.server.packs.repository.PackRepository;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * The datapacks of the Content menu (in Orbit/Datapacks) go into every new world: when the Create World screen opens,
 * they are copied into its temporary datapack folder and selected, as if the player had dropped them on the Data Packs
 * screen. They can still be turned off there, and Minecraft copies them into the world when it is created.
 */
public final class WorldDatapacks {
	private WorldDatapacks() {
	}

	/** The datapacks turned on in the Content menu. */
	public static List<InstalledContent.Item> enabled() {
		try {
			return ContentManager.get().installed().list(ContentKind.DATAPACK).stream().filter(InstalledContent.Item::enabled).toList();
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Datapacks for new worlds: {}", e.toString());
			return List.of();
		}
	}

	/**
	 * Copies the datapacks into the screen's folder and selects them in its pack list (already loaded from that
	 * folder by the caller, then loaded again here). True when something was added.
	 */
	public static boolean addTo(Path tempFolder, PackRepository packs) {
		List<InstalledContent.Item> items = enabled();
		if (items.isEmpty()) {
			return false;
		}
		List<String> added = new ArrayList<>();
		for (InstalledContent.Item item : items) {
			Path target = tempFolder.resolve(item.path().getFileName().toString());
			try {
				if (!Files.exists(target)) {
					copy(item.path(), target);
				}
				// Minecraft names the packs of a folder "file/<name>".
				added.add("file/" + target.getFileName());
			} catch (IOException | UncheckedIOException e) {
				OrbitClient.LOGGER.warn("Datapacks for new worlds: could not copy {}: {}", item.name(), e.toString());
			}
		}
		packs.reload();
		List<String> selected = new ArrayList<>(packs.getSelectedIds());
		boolean changed = false;
		for (String id : added) {
			if (packs.isAvailable(id) && !selected.contains(id)) {
				selected.add(id);
				changed = true;
			}
		}
		if (changed) {
			packs.setSelected(selected);
			OrbitClient.LOGGER.info("Datapacks for the new world: {}", added);
		}
		return changed;
	}

	/** A pack's zip, or its folder with everything in it. */
	private static void copy(Path from, Path to) throws IOException {
		if (!Files.isDirectory(from)) {
			Files.copy(from, to, StandardCopyOption.COPY_ATTRIBUTES);
			return;
		}
		try (Stream<Path> paths = Files.walk(from)) {
			paths.forEach(path -> {
				try {
					Path target = to.resolve(from.relativize(path).toString());
					if (Files.isDirectory(path)) {
						Files.createDirectories(target);
					} else {
						Files.copy(path, target, StandardCopyOption.COPY_ATTRIBUTES);
					}
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			});
		}
	}
}
