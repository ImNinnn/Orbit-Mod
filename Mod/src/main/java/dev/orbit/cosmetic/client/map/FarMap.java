package dev.orbit.cosmetic.client.map;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataRepo;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.map.MapChunk;
import dev.orbit.cosmetic.common.map.MapPalette;
import dev.orbit.cosmetic.common.map.MapScan;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Where this player has not been, the map shows what Distant Horizons (another mod, drawing the land far away) knows.
 * It is a sheet of its own under what was seen, so it never hides that and is never sent to the party. Only the parts
 * being looked at are read, the nearest first, on a thread of its own; asking never makes Distant Horizons generate.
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
	private static final char AIR = MapPalette.STATES.of("minecraft:air");

	/** A part of the map on the screen, in regions. */
	private record View(double x, double z, int x0, int z0, int x1, int z1, long at) {
	}

	private record Place(int x, int z, boolean known, double distance) {
	}

	/** By how large they are: the minimap and the world map can be on the screen together. */
	private static final Map<Integer, View> VIEWS = new ConcurrentHashMap<>();
	/** The sheet being filled, and when each of its regions is read next. */
	private static volatile @Nullable MapLayer filling;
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

	/** They only wait for its answers. */
	private static final ThreadPoolExecutor ASKERS = new ThreadPoolExecutor(16, 16, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
		Thread thread = new Thread(task, "Orbit far map (waiting)");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	});

	static {
		ASKERS.allowCoreThreadTimeOut(true);
	}

	private FarMap() {
	}

	static boolean on() {
		return LOADED && !broken && OrbitClient.get().config().mapFar;
	}

	/** A sheet is being drawn this far around a block. Render thread. */
	static void looking(MapLayer layer, double x, double z, double reachX, double reachZ) {
		if (layer != filling) {
			return;
		}
		View view = new View(x, z, region(x - reachX), region(z - reachZ), region(x + reachX), region(z + reachZ), System.currentTimeMillis());
		VIEWS.put(32 - Integer.numberOfLeadingZeros(view.x1 - view.x0), view);
	}

	private static int region(double block) {
		return (int) Math.floor(block / 256);
	}

	static void tick(ClientLevel level, WorldMap.@Nullable Dimension here) {
		if (!on()) {
			filling = null;
			return;
		}
		MapLayer layer = here == null ? null : here.far;
		if (layer != filling) {
			VIEWS.clear();
			NEXT.clear();
			filling = layer;
		}
		long now = System.currentTimeMillis();
		VIEWS.values().removeIf(view -> now - view.at > 1000);
		if (layer == null || busy || VIEWS.isEmpty() || now < notBefore) {
			return;
		}
		int bottom = WorldMap.bottom(level);
		Integer roof = level.dimensionType().hasCeiling() ? bottom + level.dimensionType().logicalHeight() - 1 : null;
		busy = true;
		READER.execute(() -> {
			try {
				read(level, layer, bottom, roof);
			} catch (LinkageError | RuntimeException e) {
				broken = true;
				OrbitClient.LOGGER.warn("Map: this version of Distant Horizons cannot be read", e);
			} finally {
				busy = false;
			}
		});
	}

	// ---------------------------------------------------------------- on the reader's thread

	private static void read(ClientLevel level, MapLayer layer, int bottom, @Nullable Integer roof) {
		IDhApiTerrainDataRepo repo = DhApi.Delayed.terrainRepo;
		IDhApiLevelWrapper world = repo == null ? null : world(level);
		if (world == null) {
			// (Not ready yet, or it has no such world.)
			notBefore = System.currentTimeMillis() + 2000;
			return;
		}
		List<Place> places = due(layer);
		if (places.isEmpty()) {
			notBefore = System.currentTimeMillis() + 500;
			return;
		}
		long began = System.nanoTime();
		for (int i = 0; i < places.size(); i += TOGETHER) {
			if (layer != filling || System.nanoTime() - began > TURN_NS) {
				return;
			}
			List<Place> some = places.subList(i, Math.min(places.size(), i + TOGETHER));
			if (!regions(repo, world, layer, some, bottom, roof)) {
				notBefore = System.currentTimeMillis() + 2000;
				return;
			}
		}
	}

	/** Reads a few regions; false when they cannot be read now. */
	private static boolean regions(IDhApiTerrainDataRepo repo, IDhApiLevelWrapper world, MapLayer layer, List<Place> places, int bottom, @Nullable Integer roof) {
		try (IDhApiTerrainDataCache cache = repo.createSoftCache()) {
			// It loads its data in squares of 64 blocks, and whoever waits for each before asking for the next waits long: asked
			// for all at once, they stand in its queue together (it is long while it loads the land around after joining).
			List<Callable<Boolean>> squares = new ArrayList<>();
			for (Place place : places) {
				for (int i = 0; i < 16; i++) {
					int x = place.x * 256 + (i & 3) * 64;
					int z = place.z * 256 + (i >> 2) * 64;
					squares.add(() -> repo.getColumnDataAtBlockPos(world, x, z, cache).success);
				}
			}
			for (Future<Boolean> square : ASKERS.invokeAll(squares)) {
				if (!square.get()) {
					return false;
				}
			}
			for (Place place : places) {
				int found = region(repo, world, cache, layer, place, bottom, roof);
				if (found < 0) {
					return false;
				}
				NEXT.put(MapLayer.key(place.x, place.z), System.currentTimeMillis() + (found == REGION * REGION ? WHOLE_MS : found > 0 ? GAPS_MS : NOTHING_MS));
			}
			return true;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return false;
		} catch (ExecutionException e) {
			throw new IllegalStateException(e.getCause());
		}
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

	/** Its own name for the world being played. */
	private static @Nullable IDhApiLevelWrapper world(ClientLevel level) {
		if (DhApi.Delayed.worldProxy == null || !DhApi.Delayed.worldProxy.worldLoaded()) {
			return null;
		}
		IDhApiLevelWrapper same = null;
		for (IDhApiLevelWrapper wrapper : DhApi.Delayed.worldProxy.getAllLoadedLevelWrappers()) {
			Object of = wrapper.getWrappedMcObject();
			if (of == level) {
				return wrapper;
			}
			if (of instanceof Level other && other.dimension().equals(level.dimension())) {
				// (Singleplayer: the server's side of it.)
				same = wrapper;
			}
		}
		return same;
	}

	/** Reads one region; how many of its chunks there are, or -1 when it cannot be read now. */
	private static int region(IDhApiTerrainDataRepo repo, IDhApiLevelWrapper world, IDhApiTerrainDataCache cache, MapLayer layer, Place place, int bottom, @Nullable Integer roof) {
		int found = 0;
		long now = System.currentTimeMillis();
		Map<Integer, MapChunk> chunks = new java.util.HashMap<>();
		for (int i = 0; i < REGION * REGION; i++) {
			int x = place.x * REGION + (i & 15);
			int z = place.z * REGION + (i >> 4);
			// One column says whether the chunk is there at all.
			DhApiResult<DhApiTerrainDataPoint[]> first = repo.getColumnDataAtBlockPos(world, x << 4, z << 4, cache);
			if (!first.success) {
				return -1;
			}
			if (first.payload == null || first.payload.length == 0) {
				continue;
			}
			DhApiResult<DhApiTerrainDataPoint[][][]> all = repo.getAllTerrainDataAtChunkPos(world, x, z, cache);
			if (!all.success || all.payload == null) {
				return -1;
			}
			MapScan.Blocks blocks = new Columns(all.payload, bottom);
			MapChunk chunk = MapScan.scan(roof == null ? blocks : WorldMap.under(blocks, roof), MapLooks.INSTANCE, 5000, roof != null, now);
			if (!chunk.isEmpty()) {
				found++;
				chunks.put(i, chunk);
			}
		}
		if (!chunks.isEmpty()) {
			WorldMap.later(() -> {
				boolean other = false;
				for (Map.Entry<Integer, MapChunk> entry : chunks.entrySet()) {
					other |= layer.put(place.x * REGION + (entry.getKey() & 15), place.z * REGION + (entry.getKey() >> 4), entry.getValue(), false);
				}
				if (other) {
					MapTiles.changed(layer, place.x * 256, place.z * 256, 256);
				}
			});
		}
		return found;
	}

	/** A chunk as Distant Horizons has it: for each column, stretches of the same block. */
	private static final class Columns implements MapScan.Blocks {
		private final DhApiTerrainDataPoint[][][] data;
		private final int bottom;
		/** The one last asked for: the next is nearly always in it too. */
		private @Nullable DhApiTerrainDataPoint last;
		private int lastColumn = -1;

		Columns(DhApiTerrainDataPoint[][][] data, int bottom) {
			this.data = data;
			this.bottom = bottom;
		}

		private @Nullable DhApiTerrainDataPoint at(int x, int y, int z) {
			int column = z << 4 | x;
			DhApiTerrainDataPoint known = last;
			if (known != null && column == lastColumn && y >= known.bottomYBlockPos && y < known.topYBlockPos) {
				return known;
			}
			if (data[x][z] != null) {
				for (DhApiTerrainDataPoint point : data[x][z]) {
					if (point != null && y >= point.bottomYBlockPos && y < point.topYBlockPos) {
						last = point;
						lastColumn = column;
						return point;
					}
				}
			}
			return null;
		}

		@Override
		public int bottom() {
			return bottom;
		}

		@Override
		public int start(int x, int z) {
			int highest = bottom;
			if (data[x][z] != null) {
				for (DhApiTerrainDataPoint point : data[x][z]) {
					if (point != null && point.blockStateWrapper != null && !point.blockStateWrapper.isAir()) {
						highest = Math.max(highest, point.topYBlockPos - 1);
					}
				}
			}
			return highest;
		}

		@Override
		public char state(int x, int y, int z) {
			DhApiTerrainDataPoint point = at(x, y, z);
			return point != null && point.blockStateWrapper != null && !point.blockStateWrapper.isAir() && point.blockStateWrapper.getWrappedMcObject() instanceof BlockState state
				? MapLooks.INSTANCE.number(state) : AIR;
		}

		@Override
		@SuppressWarnings("unchecked")
		public char biome(int x, int y, int z) {
			DhApiTerrainDataPoint point = at(x, y, z);
			return point != null && point.biomeWrapper != null && point.biomeWrapper.getWrappedMcObject() instanceof Holder<?> biome && biome.value() instanceof Biome
				? WorldMap.biomeNumber((Holder<Biome>) biome) : 0;
		}

		@Override
		public byte light(int x, int y, int z) {
			// (Over the highest block there may be nothing; a block's own light is that on top of it.)
			DhApiTerrainDataPoint over = at(x, y, z);
			DhApiTerrainDataPoint under = at(x, y - 1, z);
			int block = Math.max(over == null ? 0 : over.blockLightLevel, under == null ? 0 : under.blockLightLevel);
			int sky = Math.max(over == null ? 0 : over.skyLightLevel, under == null ? 0 : under.skyLightLevel);
			return (byte) (Math.min(15, Math.max(0, sky)) << 4 | Math.min(15, Math.max(0, block)));
		}
	}
}
