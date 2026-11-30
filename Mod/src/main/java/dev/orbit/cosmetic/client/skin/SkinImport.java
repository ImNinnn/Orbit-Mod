package dev.orbit.cosmetic.client.skin;

import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.common.model.OrbitCape;
import dev.orbit.cosmetic.common.util.PngInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Adds picture files to the player's skins and Orbit capes: what a file is, and whether a skin has slim arms, is read
 * from the picture itself.
 */
public final class SkinImport {
	private enum Kind {
		CLASSIC, SLIM, CAPE
	}

	private SkinImport() {
	}

	/** Copies the files in the background and says what became of each. */
	public static void add(List<Path> files) {
		OrbitSkins skins = OrbitClient.get().skins();
		Util.ioPool().execute(() -> {
			List<String> added = new ArrayList<>();
			List<String> refused = new ArrayList<>();
			for (Path file : files) {
				String name = file.getFileName().toString();
				try {
					byte[] bytes = Files.size(file) > OrbitCape.MAX_PNG_BYTES ? null : Files.readAllBytes(file);
					Kind kind = bytes == null ? null : kind(bytes);
					if (kind == null) {
						refused.add(name);
						continue;
					}
					String base = name.toLowerCase(java.util.Locale.ROOT).endsWith(".png") ? name.substring(0, name.length() - 4) : name;
					if (kind == Kind.CAPE) {
						added.add(skins.capes().save(base, bytes));
					} else {
						added.add(skins.library().save(base.replaceAll("(?i)_(slim|classic)$", ""), kind == Kind.SLIM, bytes));
					}
				} catch (IOException | RuntimeException e) {
					OrbitClient.LOGGER.warn("Could not add {}", file, e);
					refused.add(name);
				}
			}
			Minecraft.getInstance().execute(() -> {
				if (!added.isEmpty()) {
					skins.library().reload();
					skins.capes().reload();
					Notifications.success(Component.translatable("orbit_cosmetic.skins.added"), Component.literal(String.join(", ", added)));
				}
				if (!refused.isEmpty()) {
					Notifications.error(Component.translatable("orbit_cosmetic.skins.add_refused", String.join(", ", refused)), Component.translatable("orbit_cosmetic.skins.add_refused.detail"));
				}
			});
		});
	}

	/** What a picture is, or null when it is neither a skin nor a cape. */
	private static Kind kind(byte[] png) throws IOException {
		PngInfo info = PngInfo.read(png);
		boolean skin = info != null && info.width() == 64 && (info.height() == 64 || info.height() == 32);
		if (!skin) {
			return OrbitCape.fits(png) ? Kind.CAPE : null;
		}
		try (OrbitImage image = OrbitImage.read(png)) {
			if (info.height() == 32) {
				// An old skin or a cape: only a skin draws under the cape and the elytra's wing, on the legs and body.
				return isEmpty(image, 0, 22, 56, 32) ? Kind.CAPE : Kind.CLASSIC;
			}
			// A slim arm is 3 pixels wide: its last two columns stay empty.
			return isEmpty(image, 54, 20, 56, 32) ? Kind.SLIM : Kind.CLASSIC;
		}
	}

	private static boolean isEmpty(OrbitImage image, int x0, int y0, int x1, int y1) {
		for (int x = x0; x < x1; x++) {
			for (int y = y0; y < y1; y++) {
				if (image.pixel(x, y) >>> 24 != 0) {
					return false;
				}
			}
		}
		return true;
	}
}
