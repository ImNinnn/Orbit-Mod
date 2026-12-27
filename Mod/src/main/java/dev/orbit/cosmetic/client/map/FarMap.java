package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.map.MapChunk;
import dev.orbit.cosmetic.common.map.MapPainter;
import dev.orbit.cosmetic.common.map.MapStyle;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;

/**
 * Where this player has not been, the map shows what Distant Horizons (another mod, drawing the land far away) knows.
 * It is a sheet of its own under what was seen, so it never hides that and is never sent to the party. Only the parts
 * being looked at are read, the nearest first, on threads of its own; asking never makes Distant Horizons generate.
 * Zoomed out, the pictures are made straight from its coarser copies of the land (see {@link FarSource}).
 */
public final class FarMap {
	public static final boolean LOADED = OrbitPlatform.isModLoaded("distanthorizons");
	private static final int REGION = MapLayer.REGION;
	/** So long the reader works before it looks again at what is on the screen. */
	private static final long TURN_NS = 250_000_000;
	/** So many regions are asked for at once. */
	private static final int TOGETHER = 4;
	/** When a region is read again: one known whole, one with gaps (being generated), one with nothing. */
	private static final long WHOLE_MS = 600_000;
	private static final long GAPS_MS = 20_000;
	private static final long NOTHING_MS = 120_000;

	/** A part of the map on the screen, in regions. */
	private record View(double x, double z, int x0, int z0, int x1, int z1, long at) {
	}

	private record Place(int x, int z, boolean known, double distance) {
	}

	/** By how large they are: the minimap and the world map can be on the screen together. */
	private static final Map<Integer, View> VIEWS = new ConcurrentHashMap<>();
	/** The world being played, for the threads that read; null while there is none. */
	record Now(ClientLevel level, MapLayer layer, int bottom, @Nullable Integer roof) {
	}

	private static volatile @Nullable Now playing;
	/** Which chunks it knows as far as was read, by region: a bit for each. */
	private static final Map<Long, BitSet> KNOWN = new ConcurrentHashMap<>();
	/** The middle of what was drawn last. */
	private static double middleX;
	private static double middleZ;
	/** When each region of its sheet is read next. */
	private static final Map<Long, Long> NEXT = new ConcurrentHashMap<>();
	private static volatile boolean busy;
	private static volatile long notBefore;
	/** A version of it that works another way: left alone until the next start. */
	private static volatile boolean broken;

	private static final ExecutorService READER = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Orbit far map");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	});

	private FarMap() {
	}

	static boolean on() {
		return LOADED && !broken && OrbitClient.get().config().mapFar;
	}

	/** A sheet is being drawn this far around a block, in tiles of a level. Render thread. */
	static void looking(MapLayer layer, int level, double x, double z, double reachX, double reachZ) {
		if (layer.far) {
			middleX = x;
			middleZ = z;
		}
		Now now = playing;
		if (now == null || layer != now.layer || level > MapTiles.PLAIN && FarSource.coarse()) {
			return;
		}
		View view = new View(x, z, region(x - reachX), region(z - reachZ), region(x + reachX), region(z + reachZ), System.currentTimeMillis());
		VIEWS.put(32 - Integer.numberOfLeadingZeros(view.x1 - view.x0), view);
	}

	/** How far a block is from the middle of what is being drawn. Render thread. */
	static double distance(double x, double z) {
		return Math.hypot(x - middleX, z - middleZ);
	}

	private static int region(double block) {
		return (int) Math.floor(block / 256);
	}

	static void tick(ClientLevel level, WorldMap.@Nullable Dimension here) {
		MapLayer layer = here != null && here.showsFar() ? here.far : null;
		Now now = playing;
		if (now == null ? layer != null : now.layer != layer || now.level != level) {
			VIEWS.clear();
			NEXT.clear();
			KNOWN.clear();
			int bottom = WorldMap.bottom(level);
			playing = now = layer == null ? null : new Now(level, layer, bottom, level.dimensionType().hasCeiling() ? bottom + level.dimensionType().logicalHeight() - 1 : null);
		}
		long time = System.currentTimeMillis();
		VIEWS.values().removeIf(view -> time - view.at > 1000);
		if (now == null || busy || VIEWS.isEmpty() || time < notBefore) {
			return;
		}
		Now of = now;
		busy = true;
		READER.execute(() -> {
			try {
				read(of);
			} catch (FarSource.NotNow e) {
				notBefore = System.currentTimeMillis() + 2000;
			} catch (LinkageError | RuntimeException e) {
				failed(e);
			} finally {
				busy = false;
			}
		});
	}

	/** Out of the world. */
	static void leave() {
		playing = null;
		VIEWS.clear();
	}

	static boolean playing(Now now) {
		return playing == now;
	}

	private static void failed(Throwable e) {
		broken = true;
		OrbitClient.LOGGER.warn("Map: this version of Distant Horizons cannot be read", e);
	}

	// ---------------------------------------------------------------- which land it knows, for the outline

	/** Whether there is far land in a chunk. Not on the game's thread. */
	static boolean knows(MapLayer far, int x, int z, boolean small) {
		Now now = playing;
		BitSet bits = now == null || now.layer != far ? null : KNOWN.get(MapLayer.key(x >> 4, z >> 4));
		return bits != null && bits.get((z & 15) << 4 | x & 15) || far.has(x, z, small);
	}

	/** Whether there is anything in a part of a square. */
	private static boolean any(MapChunk square, int x0, int z0, int size) {
		for (int i = 0; i < size * size; i++) {
			if (square.top(x0 + i % size, z0 + i / size) != 0) {
				return true;
			}
		}
		return false;
	}

	/** Notes what was read: 16 by 16 squares, each {@code wide} chunks wide; (x, z) counts such groups. */
	private static void note(Now now, @Nullable MapChunk[] squares, int wide, int x, int z) {
		boolean more = false;
		for (int i = 0; i < squares.length; i++) {
			MapChunk square = squares[i];
			if (square == null) {
				continue;
			}
			int cx = (x * 16 + (i & 15)) * wide;
			int cz = (z * 16 + (i >> 4)) * wide;
			BitSet bits = KNOWN.get(MapLayer.key(cx >> 4, cz >> 4));
			BitSet all = bits == null ? new BitSet(256) : (BitSet) bits.clone();
			for (int row = 0; row < wide; row++) {
				for (int column = 0; column < wide; column++) {
					// (Zoomed out a square is many chunks, and there may be land in one corner only.)
					if (wide == 1 || any(square, column * 16 / wide, row * 16 / wide, 16 / wide)) {
						all.set((cz & 15) + row << 4 | (cx & 15) + column);
					}
				}
			}
			if (!all.equals(bits)) {
				KNOWN.merge(MapLayer.key(cx >> 4, cz >> 4), all, (one, two) -> {
					BitSet both = (BitSet) one.clone();
					both.or(two);
					return both;
				});
				more = true;
			}
		}
		if (more && playing == now) {
			MapTiles.outlineChanged(now.layer, x * 256 * wide, z * 256 * wide, 256 * wide);
		}
	}

	// ---------------------------------------------------------------- pictures of the land zoomed out

	/** The land of a tile larger than a region: 16 by 16 "chunks" of which each "block" is a pixel of it. */
	private record Land(int x, int z, @Nullable MapChunk[] chunks) implements MapPainter.Chunks {
		@Override
		public @Nullable MapChunk chunk(int chunkX, int chunkZ) {
			int cx = chunkX - x * 16;
			int cz = chunkZ - z * 16;
			return cx < 0 || cz < 0 || cx > 15 || cz > 15 ? null : chunks[cz << 4 | cx];
		}
	}

	/** What is being read, or was a moment ago: the map and the darkness over it are painted from the same. */
	private record Reading(Now now, int level, int x, int z, long at, FutureTask<Land> land) {
	}

	private static final ArrayDeque<Reading> READINGS = new ArrayDeque<>();

	/** Whether {@link #picture} can paint a sheet's tiles of a level. */
	static boolean paints(MapLayer layer, int level) {
		Now now = playing;
		return level > MapTiles.PLAIN && now != null && now.layer == layer && FarSource.coarse();
	}

	/**
	 * Paints a tile larger than a region (no style: how dark it is there). Null where it knows nothing. Not on the
	 * game's thread.
	 */
	static MapTiles.@Nullable Picture picture(MapLayer layer, @Nullable MapStyle style, int level, int x, int z) throws FarSource.NotNow {
		Now now = playing;
		if (now == null || now.layer != layer) {
			throw new FarSource.NotNow();
		}
		int pixel = MapTiles.BLOCKS[level] / MapTiles.PIXELS;
		Reading reading = null;
		synchronized (READINGS) {
			long time = System.currentTimeMillis();
			READINGS.removeIf(old -> old.now != now || time - old.at > 5000 && old.land.isDone());
			for (Reading one : READINGS) {
				reading = one.level == level && one.x == x && one.z == z ? one : reading;
			}
			if (reading == null) {
				reading = new Reading(now, level, x, z, time, new FutureTask<>(() -> {
					Land read = new Land(x, z, FarSource.chunks(now, FarSource.ask(now, Integer.numberOfTrailingZeros(pixel), x, z)));
					note(now, read.chunks, pixel, x, z);
					return read;
				}));
				READINGS.addLast(reading);
				if (READINGS.size() > 12) {
					READINGS.removeFirst();
				}
			}
		}
		// (By the first who wants it; the others wait.)
		reading.land.run();
		Land land;
		try {
			land = reading.land.get();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new FarSource.NotNow();
		} catch (ExecutionException e) {
			synchronized (READINGS) {
				READINGS.remove(reading);
			}
			if (!(e.getCause() instanceof FarSource.NotNow)) {
				failed(e.getCause());
			}
			throw new FarSource.NotNow();
		}
		int known = 0;
		for (MapChunk chunk : land.chunks) {
			known += chunk == null ? 0 : 1;
		}
		if (known == 0) {
			return null;
		}
		int side = MapTiles.PIXELS;
		int[] pixels = style == null ? MapPainter.dark(land, false, x * side, z * side, side) : MapPainter.paint(land, MapLooks.INSTANCE, style, x * side, z * side, side, 1, pixel);
		return new MapTiles.Picture(pixels, known == land.chunks.length);
	}

	// ---------------------------------------------------------------- the sheet, on the reader's thread

	private static void read(Now now) throws FarSource.NotNow {
		List<Place> places = due(now.layer);
		if (places.isEmpty()) {
			notBefore = System.currentTimeMillis() + 500;
			return;
		}
		long began = System.nanoTime();
		for (int i = 0; i < places.size() && System.nanoTime() - began < TURN_NS; i += TOGETHER) {
			List<Place> some = places.subList(i, Math.min(places.size(), i + TOGETHER));
			List<List<Future<?>>> asked = new ArrayList<>();
			for (Place place : some) {
				asked.add(FarSource.ask(now, 0, place.x, place.z));
			}
			for (int j = 0; j < some.size(); j++) {
				Place place = some.get(j);
				MapChunk[] chunks = FarSource.chunks(now, asked.get(j));
				note(now, chunks, 1, place.x, place.z);
				int found = keep(now.layer, place, chunks);
				NEXT.put(MapLayer.key(place.x, place.z), System.currentTimeMillis() + (found == REGION * REGION ? WHOLE_MS : found > 0 ? GAPS_MS : NOTHING_MS));
			}
		}
	}

	/** Puts a region on the sheet; how many of its chunks there are. */
	private static int keep(MapLayer layer, Place place, @Nullable MapChunk[] chunks) {
		int found = 0;
		for (MapChunk chunk : chunks) {
			found += chunk == null ? 0 : 1;
		}
		if (found > 0) {
			WorldMap.later(() -> {
				boolean other = false;
				for (int i = 0; i < chunks.length; i++) {
					other |= chunks[i] != null && layer.put(place.x * REGION + (i & 15), place.z * REGION + (i >> 4), chunks[i], false);
				}
				if (other) {
					MapTiles.changed(layer, place.x * 256, place.z * 256, 256);
				}
			});
		}
		return found;
	}

	/** The regions on the screen to be read now: first those nothing is known of, the nearest to the middle first. */
	private static List<Place> due(MapLayer layer) {
		long now = System.currentTimeMillis();
		List<Place> out = new ArrayList<>();
		for (View view : VIEWS.values()) {
			for (int z = view.z0; z <= view.z1; z++) {
				for (int x = view.x0; x <= view.x1; x++) {
					long key = MapLayer.key(x, z);
					Long next = NEXT.get(key);
					if (next == null || next <= now) {
						out.add(new Place(x, z, layer.known().contains(key), Math.hypot(x + 0.5 - view.x / 256, z + 0.5 - view.z / 256)));
					}
				}
			}
		}
		out.sort(Comparator.comparing(Place::known).thenComparingDouble(Place::distance));
		return out;
	}
}
