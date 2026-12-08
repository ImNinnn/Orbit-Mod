package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * The main menu's panorama, taken where the player last left a world: as they leave, Minecraft's own panorama shot
 * (six pictures around them, smaller than its usual 4096 pixels) goes into Orbit's folder, and Minecraft's panorama
 * shows those pictures instead of its own while the setting is on.
 */
public final class MenuPanorama {
	/** The size of each picture, in pixels. */
	public static final int SIZE = 1024;
	/** How long a picture must stay unchanged before it is taken as written. */
	private static final long SETTLE_MS = 500;
	/** How long a capture may take to be written before it is given up. */
	private static final long GIVE_UP_MS = 30_000;
	/** The game's panorama pictures (resource packs may change them, but not their names). */
	private static final String VANILLA = "textures/gui/title/background/panorama";

	private static boolean capturing;
	/** What waits for the capture being written (the lobby's world, kept with it), or null. */
	private static @Nullable Runnable whenTaken;
	/** When the last capture was taken, while its pictures are not in use yet; -1 when there is none. */
	private static long pendingSince = -1;
	private static boolean checking;
	private static boolean started;
	private static int generation;
	/** The pictures shown: one cube texture (1.21.5 and later), or one texture per side. Null when there are none. */
	private static Identifier @Nullable [] shown;

	private MenuPanorama() {
	}

	/** Whether Orbit is taking the panorama (Minecraft's shot then makes smaller pictures). */
	public static boolean capturing() {
		return capturing;
	}

	/**
	 * The player is about to leave a world: the panorama is taken where they stand; {@code taken} runs once its
	 * pictures are written and in use (not when they never are). Whether it is being taken.
	 */
	public static boolean capture(@Nullable Runnable taken) {
		Minecraft minecraft = Minecraft.getInstance();
		OrbitClient orbit = OrbitClient.get();
		whenTaken = null;
		if (orbit == null || !orbit.config().customPanorama || minecraft.level == null || minecraft.player == null) {
			return false;
		}
		Path folder = orbit.paths().panoramaCapture();
		capturing = true;
		// From the player's eyes, even when they look at themselves (without their hand: see GameRendererMixin).
		var camera = minecraft.options.getCameraType();
		minecraft.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
		try {
			Path shots = folder.resolve("screenshots");
			for (int i = 0; i < 6; i++) {
				Files.deleteIfExists(shots.resolve("panorama_" + i + ".png"));
			}
			Files.createDirectories(folder);
			//? if >=1.21.5 {
			minecraft.grabPanoramixScreenshot(folder.toFile());
			//?} else
			/*minecraft.grabPanoramixScreenshot(folder.toFile(), SIZE, SIZE);*/
			pendingSince = System.currentTimeMillis();
			whenTaken = taken;
			return true;
		} catch (IOException | RuntimeException e) {
			OrbitClient.LOGGER.warn("Panorama: it was not taken", e);
			return false;
		} finally {
			capturing = false;
			minecraft.options.setCameraType(camera);
		}
	}

	/** Loads the kept panorama at the start, and the new one once Minecraft has written its pictures. */
	public static void tick() {
		OrbitClient orbit = OrbitClient.get();
		if (orbit == null || checking) {
			return;
		}
		if (!started) {
			started = true;
			Path kept = orbit.paths().panorama();
			if (Files.exists(kept.resolve("panorama_5.png"))) {
				checking = true;
				Util.ioPool().execute(() -> load(kept, null));
			}
			return;
		}
		if (pendingSince < 0) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - pendingSince > GIVE_UP_MS) {
			pendingSince = -1;
			whenTaken = null;
			OrbitClient.LOGGER.warn("Panorama: its pictures were not written");
			return;
		}
		Path shots = orbit.paths().panoramaCapture().resolve("screenshots");
		checking = true;
		Util.ioPool().execute(() -> {
			try {
				for (int i = 0; i < 6; i++) {
					Path file = shots.resolve("panorama_" + i + ".png");
					if (!Files.exists(file) || now - Files.getLastModifiedTime(file).toMillis() < SETTLE_MS) {
						checking = false;
						return;
					}
				}
			} catch (IOException e) {
				checking = false;
				return;
			}
			load(shots, orbit.paths().panorama());
		});
	}

	/**
	 * Reads the six pictures in {@code folder} (off the game's thread) and shows them; {@code keepIn}, when given, is
	 * where they are moved once they read well.
	 */
	private static void load(Path folder, @Nullable Path keepIn) {
		OrbitImage[] sides = new OrbitImage[6];
		try {
			for (int i = 0; i < 6; i++) {
				try (InputStream in = Files.newInputStream(folder.resolve("panorama_" + i + ".png"))) {
					sides[i] = OrbitImage.read(in);
				}
				if (sides[i].width() != sides[0].width() || sides[i].height() != sides[0].height()) {
					throw new IOException("the pictures are not the same size");
				}
			}
			if (blank(sides)) {
				for (OrbitImage side : sides) {
					side.close();
				}
				// The world was not drawn into them (see PanoramaShotMixin): Minecraft's panorama (or the last good
				// one) stays, and a new capture is not waited for again.
				OrbitClient.LOGGER.warn("Panorama: the pictures came out blank, they are not used");
				if (keepIn != null) {
					for (int i = 0; i < 6; i++) {
						Files.deleteIfExists(folder.resolve("panorama_" + i + ".png"));
					}
					Minecraft.getInstance().execute(() -> {
						pendingSince = -1;
						whenTaken = null;
					});
				}
				checking = false;
				return;
			}
			if (keepIn != null) {
				Files.createDirectories(keepIn);
				for (int i = 0; i < 6; i++) {
					Files.move(folder.resolve("panorama_" + i + ".png"), keepIn.resolve("panorama_" + i + ".png"), StandardCopyOption.REPLACE_EXISTING);
				}
			}
		} catch (IOException | RuntimeException e) {
			for (OrbitImage side : sides) {
				if (side != null) {
					side.close();
				}
			}
			// A capture still being written is read again later; a kept one that does not read stays unused.
			if (keepIn == null) {
				OrbitClient.LOGGER.warn("Panorama: the kept pictures could not be read", e);
			}
			checking = false;
			return;
		}
		Minecraft.getInstance().execute(() -> {
			show(sides);
			checking = false;
			if (keepIn != null) {
				pendingSince = -1;
				Runnable taken = whenTaken;
				whenTaken = null;
				if (taken != null) {
					taken.run();
				}
			}
		});
	}

	/** Whether all six pictures are one colour (sampled), as when the world was not drawn into them. */
	private static boolean blank(OrbitImage[] sides) {
		int first = sides[0].pixel(0, 0);
		for (OrbitImage side : sides) {
			for (int y = 0; y < 32; y++) {
				for (int x = 0; x < 32; x++) {
					if (side.pixel(x * side.width() / 32, y * side.height() / 32) != first) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** Uploads the pictures (which the textures then own) in place of the ones shown before. */
	private static void show(OrbitImage[] sides) {
		Identifier[] before = shown;
		int id = ++generation;
		try {
			//? if >=1.21.5 {
			Identifier cube = Identifier.fromNamespaceAndPath("orbit_cosmetic", "panorama/" + id);
			Cube texture = new Cube(cube, stack(sides));
			//? if >=26.4 {
			/*// Since 26.4 a texture is made by a provider when it is first asked for: asked for here, since the panorama
			// first asks for it inside a render pass, where uploading is not allowed.
			Minecraft.getInstance().getTextureManager().registerProvider(cube, texture);
			Minecraft.getInstance().getTextureManager().getTexture(cube);
			*///?} else {
			try (var contents = texture.loadContents(Minecraft.getInstance().getResourceManager())) {
				texture.apply(contents);
			}
			Minecraft.getInstance().getTextureManager().register(cube, texture);
			//?}
			shown = new Identifier[] {cube};
			//?} else {
			/*Identifier[] textures = new Identifier[6];
			for (int i = 0; i < 6; i++) {
				textures[i] = Identifier.fromNamespaceAndPath("orbit_cosmetic", "panorama/" + id + "_" + i);
				OrbitTextures.register(textures[i], "Orbit panorama", sides[i]);
			}
			shown = textures;
			*///?}
		} catch (Exception e) {
			// (Reading the pictures again, 1.21.5 and later, may fail too.)
			OrbitClient.LOGGER.warn("Panorama: it could not be shown", e);
		}
		if (before != null && before != shown) {
			for (Identifier texture : before) {
				OrbitTextures.release(texture);
			}
		}
	}

	private static boolean on() {
		OrbitClient orbit = OrbitClient.get();
		return shown != null && orbit != null && orbit.config() != null && orbit.config().customPanorama;
	}

	/** The cube texture to show in place of Minecraft's panorama {@code location}, or null to keep it. */
	public static @Nullable Identifier cube(Identifier location) {
		return on() && shown.length == 1 && location.getPath().equals(VANILLA) ? shown[0] : null;
	}

	/** The texture to show in place of Minecraft's panorama picture {@code side} (0 to 5), or null to keep it. */
	public static @Nullable Identifier side(Identifier location, int side) {
		return on() && shown.length == 6 && location.getPath().startsWith(VANILLA) ? shown[side] : null;
	}

	//? if >=1.21.5 {
	/** Minecraft's sides in the order its cube texture stacks them. */
	private static final int[] CUBE_ORDER = {1, 3, 5, 4, 0, 2};

	/** The six pictures one under the other, as Minecraft's cube texture takes them (it closes the pictures). */
	private static com.mojang.blaze3d.platform.NativeImage stack(OrbitImage[] sides) {
		int width = sides[0].width();
		int height = sides[0].height();
		var stacked = new com.mojang.blaze3d.platform.NativeImage(width, height * 6, false);
		for (int i = 0; i < 6; i++) {
			sides[CUBE_ORDER[i]].raw().copyRect(stacked, 0, 0, 0, i * height, width, height, false, true);
		}
		for (OrbitImage side : sides) {
			side.close();
		}
		return stacked;
	}

	/** Minecraft's cube texture, with Orbit's pictures (read again from the kept files when resources reload). */
	//? if >=26.4 {
	/*private static final class Cube extends net.minecraft.client.renderer.texture.CubemapTextureProvider {
	*///?} else {
	private static final class Cube extends net.minecraft.client.renderer.texture.CubeMapTexture {
	//?}
		private com.mojang.blaze3d.platform.@Nullable NativeImage first;

		Cube(Identifier id, com.mojang.blaze3d.platform.NativeImage stacked) {
			//? if <26.4
			super(id);
			first = stacked;
		}

		@Override
		//? if >=26.4 {
		/*public net.minecraft.client.renderer.texture.TextureContents prepareState(net.minecraft.server.packs.resources.ResourceManager resources, Identifier id) throws IOException {
		*///?} else {
		public net.minecraft.client.renderer.texture.TextureContents loadContents(net.minecraft.server.packs.resources.ResourceManager resources) throws IOException {
		//?}
			var image = first;
			first = null;
			if (image == null) {
				Path folder = OrbitClient.get().paths().panorama();
				OrbitImage[] sides = new OrbitImage[6];
				for (int i = 0; i < 6; i++) {
					try (InputStream in = Files.newInputStream(folder.resolve("panorama_" + i + ".png"))) {
						sides[i] = OrbitImage.read(in);
					}
				}
				image = stack(sides);
			}
			//? if >=1.21.11 {
			var metadata = new net.minecraft.client.resources.metadata.texture.TextureMetadataSection(true, false, net.minecraft.client.renderer.texture.MipmapStrategy.MEAN, 0);
			//?} else
			/*var metadata = new net.minecraft.client.resources.metadata.texture.TextureMetadataSection(true, false);*/
			return new net.minecraft.client.renderer.texture.TextureContents(image, metadata);
		}
	}
	//?}
}
