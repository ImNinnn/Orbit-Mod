package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.cosmetic.common.map.MapChunk;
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
	/** Painted straight from Distant Horizons, there is no word of a change: so long a picture stays, whole or with gaps. */
	private static final long FAR_WHOLE_MS = 600_000;
	private static final long FAR_GAPS_MS = 20_000;

	/** No style: how dark it is there without the sun (from level {@link #PLAIN} on). */
	private record Key(MapLayer layer, @Nullable MapStyle style, int level, int x, int z, int outline) {
		/** @param outline not the map but the outline of what was seen in it, this many pixels thick; 0 for the map */
		Key {
		}

		Key(MapLayer layer, @Nullable MapStyle style, int level, int x, int z) {
			this(layer, style, level, x, z, 0);
		}
	}

	static final class Tile {
		private @Nullable Identifier texture;
		private boolean painting;
		private volatile boolean stale = true;
		private volatile long used;
		private long paintedAt;
		/** Land from afar changes without a word: when it is painted again anyway. */
		private long next = Long.MAX_VALUE;
		/** Painted straight from Distant Horizons: before anything was cut out, as asking it again can take seconds. */
		private volatile int @Nullable [] uncut;
		/** Only what is cut out of it changed. */
		private volatile boolean cutOnly;
		private volatile boolean cutting;

		/** Null while it is not painted, or nothing is known there. */
		@Nullable Identifier texture() {
			return texture;
		}

		/** Whether it was painted at least once. */
		boolean known() {
			return paintedAt != 0;
		}
	}

	/** @param next in how long it is painted again though nothing said it changed, or 0 */
	private record Painted(Key key, Tile tile, byte @Nullable [] pixels, boolean skipped, long next) {
	}

	/** @param whole all of it is known */
	record Picture(int[] pixels, boolean whole) {
	}

	private static final Map<Key, Tile> TILES = new ConcurrentHashMap<>();
	private static final Queue<Painted> DONE = new ConcurrentLinkedQueue<>();
	private static final ArrayDeque<Identifier> FREE = new ArrayDeque<>();
	private static @Nullable OrbitImage upload;
	private static int names;
	/**
	 * Something to paint: what this player saw before what is only known from afar, and of that the largest tiles (they
	 * stand in for the others) and the nearest to the middle; then the first asked for.
	 */
	private record Job(boolean far, double distance, long number, Key key, Tile tile) implements Runnable, Comparable<Job> {
		@Override
		public void run() {
			paint(key, tile);
		}

		@Override
		public int compareTo(Job other) {
			int order = Boolean.compare(far, other.far);
			order = order == 0 && far ? Integer.compare(other.key.level, key.level) : order;
			order = order == 0 && far ? Double.compare(distance, other.distance) : order;
			return order == 0 ? Long.compare(number, other.number) : order;
		}
	}

	private static long jobs;
	private static final ThreadPoolExecutor PAINTER = painter(1);
	/** For what is painted straight from Distant Horizons: they mostly wait for it, and nothing else may wait for them. */
	private static final ThreadPoolExecutor FAR_PAINTERS = painter(4);

	private static ThreadPoolExecutor painter(int threads) {
		return new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS, new PriorityBlockingQueue<>(), task -> {
			Thread thread = new Thread(task, "Orbit map painter");
			thread.setDaemon(true);
			thread.setPriority(Thread.MIN_PRIORITY + 1);
			return thread;
		});
	}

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
		return get(new Key(layer, style, level, x, z));
	}

	/** The outline between what was seen and what is only known from afar, as thick as looks thin at this size. */
	static Tile outline(MapLayer layer, int level, int x, int z, double scale) {
		return get(new Key(layer, null, level, x, z, scale * BLOCKS[level] / PIXELS < 1 ? 2 : 1));
	}

	private static Tile get(Key key) {
		MapLayer layer = key.layer();
		int level = key.level();
		boolean later = layer.far || key.outline() > 0;
		Tile tile = TILES.computeIfAbsent(key, k -> new Tile());
		long now = System.currentTimeMillis();
		tile.used = now;
		boolean straight = layer.far && FarMap.paints(layer, level);
		if (straight && key.style() != null) {
			// (Night may fall: kept as long as the map it belongs to.)
			Tile dark = TILES.get(new Key(layer, null, level, key.x(), key.z()));
			if (dark != null) {
				dark.used = now;
			}
		}
		// (Also when it is due to be read again: that comes after, and may take seconds.)
		if (tile.stale && tile.cutOnly && tile.uncut != null && !tile.painting && now - tile.paintedAt > AGAIN_MS) {
			tile.painting = true;
			tile.stale = false;
			tile.cutOnly = false;
			tile.cutting = true;
			PAINTER.execute(new Job(true, 0, jobs++, key, tile));
		} else if ((tile.stale || now > tile.next) && !tile.painting && now - tile.paintedAt > (later ? FAR_AGAIN_MS : AGAIN_MS)) {
			tile.painting = true;
			tile.stale = false;
			tile.cutOnly = false;
			tile.cutting = false;
			tile.next = Long.MAX_VALUE;
			(straight ? FAR_PAINTERS : PAINTER).execute(new Job(later, later ? FarMap.distance((key.x() + 0.5) * BLOCKS[level], (key.z() + 0.5) * BLOCKS[level]) : 0, jobs++, key, tile));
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
			DONE.add(new Painted(key, tile, null, true, 0));
			return;
		}
		int[] pixels = null;
		long next = 0;
		try {
			int[] uncut = tile.uncut;
			if (tile.cutting && uncut != null) {
				pixels = uncut.clone();
				cut(key, pixels);
			} else if (key.layer().far && FarMap.paints(key.layer(), key.level())) {
				Picture picture = FarMap.picture(key.layer(), key.style(), key.level(), key.x(), key.z());
				pixels = picture == null ? null : picture.pixels();
				tile.uncut = pixels == null ? null : pixels.clone();
				cut(key, pixels);
				next = picture != null && picture.whole() ? FAR_WHOLE_MS : FAR_GAPS_MS;
				if (key.style() != null) {
					// How dark it is there with it, from the same reading: night may fall, and reading takes longest.
					Picture dark = picture == null ? null : FarMap.picture(key.layer(), null, key.level(), key.x(), key.z());
					Key darkKey = new Key(key.layer(), null, key.level(), key.x(), key.z());
					Tile darkTile = TILES.computeIfAbsent(darkKey, k -> new Tile());
					darkTile.used = System.currentTimeMillis();
					darkTile.stale = false;
					darkTile.cutOnly = false;
					darkTile.uncut = dark == null ? null : dark.pixels().clone();
					if (dark != null) {
						cut(key, dark.pixels());
						MapPainter.shade(dark.pixels());
					}
					DONE.add(new Painted(darkKey, darkTile, dark == null ? null : bytes(dark.pixels()), false, next));
				}
			} else {
				pixels = pixels(key);
				if (key.layer().far) {
					cut(key, pixels);
				}
			}
			if (pixels != null && key.style() == null && key.outline() == 0) {
				MapPainter.shade(pixels);
			}
		} catch (FarSource.NotNow e) {
			// What is shown stays until then.
			DONE.add(new Painted(key, tile, null, true, FAR_AGAIN_MS));
			return;
		} catch (RuntimeException e) {
			OrbitClient.LOGGER.warn("Map: a part cannot be painted", e);
		}
		DONE.add(new Painted(key, tile, pixels == null ? null : bytes(pixels), false, next));
	}

	/** As the graphics card takes them; null when all of it is see-through. */
	private static byte @Nullable [] bytes(int[] pixels) {
		boolean any = false;
		byte[] bytes = new byte[PIXELS * PIXELS * 4];
		for (int i = 0, at = 0; i < pixels.length; i++, at += 4) {
			int color = pixels[i];
			any |= color != 0;
			bytes[at] = (byte) (color >> 16);
			bytes[at + 1] = (byte) (color >> 8);
			bytes[at + 2] = (byte) color;
			bytes[at + 3] = (byte) (color >>> 24);
		}
		return any ? bytes : null;
	}

	/** Takes out of land known from afar what this player saw to be empty: it is gone, or was another world's. */
	private static void cut(Key key, int @Nullable [] pixels) {
		MapLayer seen = key.layer().above;
		if (seen == null || pixels == null) {
			return;
		}
		int blocks = BLOCKS[key.level()];
		int chunks = blocks / 16;
		int wide = PIXELS / chunks;
		int x0 = key.x() * chunks;
		int z0 = key.z() * chunks;
		if (key.level() > PLAIN) {
			int side = PIXELS / (chunks / MapLayer.REGION);
			int step = 64 / side;
			for (int rz = 0; rz < chunks / MapLayer.REGION; rz++) {
				for (int rx = 0; rx < chunks / MapLayer.REGION; rx++) {
					int[] small = seen.small((x0 >> 4) + rx, (z0 >> 4) + rz, OrbitClient.get().config().mapStyle);
					for (int i = 0; small != null && i < side * side; i++) {
						if (small[(i / side * step + step / 2) * 64 + i % side * step + step / 2] == MapLayer.NOTHING) {
							pixels[(rz * side + i / side) * PIXELS + rx * side + i % side] = 0;
						}
					}
				}
			}
			return;
		}
		// (How dark it is there is painted from one pixel a block on, as the map is; closer up blocks are larger.)
		int block = wide / 16;
		for (int z = 0; z < chunks; z++) {
			for (int x = 0; x < chunks; x++) {
				MapChunk chunk = seen.chunk(x0 + x, z0 + z);
				if (chunk == null || !chunk.hasHoles()) {
					continue;
				}
				for (int i = 0; i < wide * wide; i++) {
					if (chunk.top(i % wide / block, i / wide / block) == 0) {
						pixels[(z * wide + i / wide) * PIXELS + x * wide + i % wide] = 0;
					}
				}
			}
		}
	}

	private static final int DASH = 0xFFF2F2F5;
	private static final int GAP = 0xA0101014;

	/** Light dashes with dark between them (seen on snow and in the dark alike), just inside what was seen. */
	private static int @Nullable [] outline(Key key) {
		MapLayer seen = key.layer();
		MapLayer far = seen.beneath;
		if (far == null) {
			return null;
		}
		int chunks = BLOCKS[key.level()] / 16;
		int wide = PIXELS / chunks;
		int thick = key.outline();
		int dash = 8 * thick;
		int x0 = key.x() * chunks;
		int z0 = key.z() * chunks;
		// Zoomed out, a small picture tells what is known of a region; reading all of them would take long.
		boolean small = key.level() > PLAIN;
		int[] out = null;
		for (int z = 0; z < chunks; z++) {
			for (int x = 0; x < chunks; x++) {
				if (!seen.has(x0 + x, z0 + z, small)) {
					continue;
				}
				for (int side = 0; side < 4; side++) {
					int dx = side == 0 ? -1 : side == 1 ? 1 : 0;
					int dz = side == 2 ? -1 : side == 3 ? 1 : 0;
					if (seen.has(x0 + x + dx, z0 + z + dz, small) || !FarMap.knows(far, x0 + x + dx, z0 + z + dz, small)) {
						continue;
					}
					out = out == null ? new int[PIXELS * PIXELS] : out;
					for (int along = 0; along < wide; along++) {
						for (int in = 0; in < thick; in++) {
							int px = x * wide + (dx == 0 ? along : dx < 0 ? in : wide - 1 - in);
							int pz = z * wide + (dz == 0 ? along : dz < 0 ? in : wide - 1 - in);
							if (px >= 0 && pz >= 0 && px < PIXELS && pz < PIXELS) {
								out[pz * PIXELS + px] = Math.floorMod(dx == 0 ? px : pz, dash) < dash * 5 / 8 ? DASH : GAP;
							}
						}
					}
				}
			}
		}
		return out;
	}

	private static int @Nullable [] pixels(Key key) {
		if (key.outline() > 0) {
			return outline(key);
		}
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
				// (Where it is see-through it may say why: not for the screen.)
				int[] part = side == 64 ? small : MapPainter.shrink(small, 64, 64 / side);
				for (int row = 0; row < side; row++) {
					for (int at = 0; at < side; at++) {
						int color = part[row * side + at];
						out[(j * side + row) * PIXELS + i * side + at] = color == MapLayer.NOTHING ? 0 : color;
					}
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
			if (painted.next() > 0) {
				tile.next = System.currentTimeMillis() + painted.next();
			}
			if (painted.skipped()) {
				tile.stale |= painted.next() == 0;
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
			if (key.layer() == layer && key.outline() == 0 && touches(key, x, z, wide)) {
				tile.cutOnly = false;
				tile.stale = true;
			}
		});
	}

	/** Nothing is there any more where land is known from afar: it is cut out of what is painted already. Any thread. */
	static void cutOut(MapLayer far, int chunkX, int chunkZ) {
		TILES.forEach((key, tile) -> {
			if (key.layer() == far && touches(key, chunkX << 4, chunkZ << 4, 16) && !tile.stale) {
				tile.cutOnly = true;
				tile.stale = true;
			}
		});
	}

	/** More was seen, or more is known from afar, in a square of blocks of either sheet. Any thread. */
	static void outlineChanged(MapLayer layer, int x, int z, int wide) {
		TILES.forEach((key, tile) -> {
			if (key.outline() > 0 && (key.layer() == layer || key.layer().beneath == layer) && touches(key, x, z, wide)) {
				tile.stale = true;
			}
		});
	}

	/** Whether a tile shows a square of blocks, or is right next to it. */
	private static boolean touches(Key key, int x, int z, int wide) {
		int blocks = BLOCKS[key.level()];
		int x0 = key.x() * blocks;
		int z0 = key.z() * blocks;
		return x + wide + 1 > x0 && x - 1 < x0 + blocks && z + wide + 1 > z0 && z - 1 < z0 + blocks;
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
		TILES.values().forEach(tile -> {
			tile.cutOnly = false;
			tile.stale = true;
		});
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
