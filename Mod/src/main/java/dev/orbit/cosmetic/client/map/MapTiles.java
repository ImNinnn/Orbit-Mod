package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.cosmetic.common.map.MapPainter;
import dev.orbit.cosmetic.common.map.MapStyle;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The map as textures: squares of 256 pixels in six levels, from every block in full detail to 16 blocks a pixel.
 * Painted on a thread of their own when something asks for them, painted again when their part of the map changes,
 * and let go when not seen for a while. Render thread, except {@link #changed}.
 */
final class MapTiles {
	static final int PIXELS = 256;
	/** How many blocks wide a tile of each level is. */
	static final int[] BLOCKS = {16, 32, 64, 256, 1024, 4096};
	/** The level of one pixel a block: Minecraft's own style has none finer. */
	static final int PLAIN = 3;
	private static final int MOST = 700;
	private static final int UPLOADS_A_TICK = 24;
	private static final long AGAIN_MS = 400;
	/** The same for land that comes in region by region. */
	private static final long FAR_AGAIN_MS = 1500;

	/** No style: how dark it is there without the sun (from level {@link #PLAIN} on). */
	private record Key(MapLayer layer, @Nullable MapStyle style, int level, int x, int z) {
	}

	static final class Tile {
		private @Nullable Identifier texture;
		private boolean painting;
		private volatile boolean stale = true;
		private volatile long used;
		private long paintedAt;

		/** Null while it is not painted, or nothing is known there. */
		@Nullable Identifier texture() {
			return texture;
		}

		/** Whether it was painted at least once. */
		boolean known() {
			return paintedAt != 0;
		}
	}

	private record Painted(Key key, Tile tile, byte @Nullable [] pixels, boolean skipped) {
	}

	private static final Map<Key, Tile> TILES = new ConcurrentHashMap<>();
	private static final Queue<Painted> DONE = new ConcurrentLinkedQueue<>();
	private static final ArrayDeque<Identifier> FREE = new ArrayDeque<>();
	private static @Nullable OrbitImage upload;
	private static int names;
	/** Something to paint: what this player saw before what is only known from afar, then the first asked for. */
	private record Job(boolean far, long number, Key key, Tile tile) implements Runnable, Comparable<Job> {
		@Override
		public void run() {
			paint(key, tile);
		}

		@Override
		public int compareTo(Job other) {
			return far != other.far ? Boolean.compare(far, other.far) : Long.compare(number, other.number);
		}
	}

	private static long jobs;
	private static final ThreadPoolExecutor PAINTER = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new PriorityBlockingQueue<>(), task -> {
		Thread thread = new Thread(task, "Orbit map painter");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY + 1);
		return thread;
	});

	private MapTiles() {
	}

	/** The level to draw with when a block is this many of the screen's pixels wide. */
	static int level(double scale, MapStyle style) {
		// (Never drawn at less than half its size: single pixels would flicker as it moves.)
		if (scale >= 0.5) {
			return style == MapStyle.VANILLA || scale < 2 ? PLAIN : scale > 8 ? 0 : scale > 4 ? 1 : 2;
		}
		return scale >= 0.125 ? 4 : 5;
	}

	/** A tile (coordinates in tiles of its level); painted soon if it was not, or changed. */
	static Tile get(MapLayer layer, @Nullable MapStyle style, int level, int x, int z) {
		Key key = new Key(layer, style, level, x, z);
		Tile tile = TILES.computeIfAbsent(key, k -> new Tile());
		long now = System.currentTimeMillis();
		tile.used = now;
		if (tile.stale && !tile.painting && now - tile.paintedAt > (layer.far ? FAR_AGAIN_MS : AGAIN_MS)) {
			tile.painting = true;
			tile.stale = false;
			PAINTER.execute(new Job(layer.far, jobs++, key, tile));
		}
		return tile;
	}

	/** A tile only if it is there already. */
	static @Nullable Tile peek(MapLayer layer, @Nullable MapStyle style, int level, int x, int z) {
		return TILES.get(new Key(layer, style, level, x, z));
	}

	private static void paint(Key key, Tile tile) {
		// Zoomed or moved away meanwhile: what is on the screen now comes first.
		if (System.currentTimeMillis() - tile.used > 1500) {
			DONE.add(new Painted(key, tile, null, true));
			return;
		}
		int[] pixels = null;
		try {
			pixels = pixels(key);
			if (pixels != null && key.style() == null) {
				MapPainter.shade(pixels);
			}
		} catch (RuntimeException e) {
			OrbitClient.LOGGER.warn("Map: a part cannot be painted", e);
		}
		byte[] bytes = null;
		if (pixels != null) {
			boolean any = false;
			bytes = new byte[PIXELS * PIXELS * 4];
			for (int i = 0, at = 0; i < pixels.length; i++, at += 4) {
				int color = pixels[i];
				any |= color != 0;
				bytes[at] = (byte) (color >> 16);
				bytes[at + 1] = (byte) (color >> 8);
				bytes[at + 2] = (byte) color;
				bytes[at + 3] = (byte) (color >>> 24);
			}
			bytes = any ? bytes : null;
		}
		DONE.add(new Painted(key, tile, bytes, false));
	}

	private static int @Nullable [] pixels(Key key) {
		int blocks = BLOCKS[key.level()];
		int x0 = key.x() * blocks;
		int z0 = key.z() * blocks;
		MapLayer layer = key.layer();
		if (key.level() <= PLAIN) {
			if (key.style() == null) {
				return layer.hasRegion(x0 >> 8, z0 >> 8) ? MapPainter.dark(layer, layer.cave, x0, z0, blocks) : null;
			}
			return layer.hasRegion(x0 >> 8, z0 >> 8) ? MapPainter.paint(layer, MapLooks.INSTANCE, key.style(), x0, z0, blocks, PIXELS / blocks) : null;
		}
		// Put together from the regions' small pictures.
		int regions = blocks / 256;
		int side = PIXELS / regions;
		int[] out = null;
		for (int j = 0; j < regions; j++) {
			for (int i = 0; i < regions; i++) {
				int[] small = layer.small((x0 >> 8) + i, (z0 >> 8) + j, key.style());
				if (small == null) {
					continue;
				}
				out = out == null ? new int[PIXELS * PIXELS] : out;
				int[] part = side == 64 ? small : MapPainter.shrink(small, 64, 64 / side);
				for (int row = 0; row < side; row++) {
					System.arraycopy(part, row * side, out, (j * side + row) * PIXELS + i * side, side);
				}
			}
		}
		return out;
	}

	/** Called every tick: what was painted goes to the graphics card, what is not seen any more leaves it. */
	static void tick() {
		for (int i = 0; i < UPLOADS_A_TICK; i++) {
			Painted painted = DONE.poll();
			if (painted == null) {
				break;
			}
			Tile tile = painted.tile();
			tile.painting = false;
			if (painted.skipped()) {
				tile.stale = true;
				continue;
			}
			if (TILES.get(painted.key()) != tile) {
				continue;
			}
			tile.paintedAt = System.currentTimeMillis();
			if (painted.pixels() == null) {
				free(tile);
				continue;
			}
			if (upload == null) {
				upload = OrbitImage.create(PIXELS, PIXELS);
			}
			upload.setRgba(painted.pixels());
			if (tile.texture == null && !FREE.isEmpty()) {
				tile.texture = FREE.pop();
			}
			if (tile.texture != null) {
				OrbitTextures.update(tile.texture, upload);
			} else {
				tile.texture = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "map/" + names++);
				OrbitTextures.register(tile.texture, "Orbit map", upload.copy());
			}
		}
		if (TILES.size() > MOST) {
			long now = System.currentTimeMillis();
			List<Map.Entry<Key, Tile>> old = new ArrayList<>(TILES.entrySet());
			old.removeIf(entry -> entry.getValue().painting || now - entry.getValue().used < 2000);
			old.sort(Comparator.comparingLong(entry -> entry.getValue().used));
			old.subList(0, Math.min(old.size(), TILES.size() - MOST * 3 / 4)).forEach(entry -> {
				TILES.remove(entry.getKey());
				free(entry.getValue());
			});
		}
	}

	private static void free(Tile tile) {
		if (tile.texture == null) {
			return;
		}
		if (FREE.size() < 64) {
			FREE.push(tile.texture);
		} else {
			OrbitTextures.release(tile.texture);
		}
		tile.texture = null;
	}

	/** A chunk of a sheet looks different now (its neighbours too: slopes are shaded). Any thread. */
	static void changed(MapLayer layer, int chunkX, int chunkZ) {
		changed(layer, chunkX << 4, chunkZ << 4, 16);
	}

	/** The same for a square of blocks. */
	static void changed(MapLayer layer, int x, int z, int wide) {
		TILES.forEach((key, tile) -> {
			if (key.layer() == layer) {
				int blocks = BLOCKS[key.level()];
				int x0 = key.x() * blocks;
				int z0 = key.z() * blocks;
				if (x + wide + 1 > x0 && x - 1 < x0 + blocks && z + wide + 1 > z0 && z - 1 < z0 + blocks) {
					tile.stale = true;
				}
			}
		});
	}

	/** All of a sheet looks different now. Any thread. */
	static void changed(MapLayer layer) {
		TILES.forEach((key, tile) -> {
			if (key.layer() == layer) {
				tile.stale = true;
			}
		});
	}

	/** Everything is painted again (other resource packs). */
	static void allChanged() {
		TILES.values().forEach(tile -> tile.stale = true);
	}

	/** Out of the world: nothing stays on the graphics card. */
	static void clear() {
		TILES.values().forEach(MapTiles::free);
		TILES.clear();
		while (!FREE.isEmpty()) {
			OrbitTextures.release(FREE.pop());
		}
		if (upload != null) {
			upload.close();
			upload = null;
		}
	}
}
