package dev.orbit.cosmetic.client.map;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataRepo;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.map.MapChunk;
import dev.orbit.cosmetic.common.map.MapPalette;
import dev.orbit.cosmetic.common.map.MapScan;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/**
 * Reads the land from Distant Horizons. It keeps it in squares of 64 by 64 columns, in several copies: of every block
 * (detail 0), of every second one (1), every fourth (2) and so on. What it offers other mods only gives every block,
 * hundreds of times too much for a map zoomed out, so its own classes are asked where they are as known; where they
 * are not, only every block can be read.
 */
final class FarSource {
	/** Squares side by side in what is asked for at once: 16 by 16 chunks, or a tile of the map. */
	private static final int SQUARES = 4;
	/** So long an answer may take: its threads stop without one when the world is left. */
	private static final long PATIENCE_MS = 30_000;
	private static final Pattern BIOME = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
	private static final char AIR = MapPalette.STATES.of("minecraft:air");

	/** It is not ready, or the world was left: worth another try later. */
	static final class NotNow extends Exception {
		NotNow() {
			super("Not now", null, false, false);
		}
	}

	/** Its own classes, as they are in 3.4 and 3.5. */
	private record Inside(Method world, Method level, Method provider, Method get, Method position, Field names, Method column, Method point, Method close) {
		static @Nullable Inside find() {
			try {
				String core = "com.seibel.distanthorizons.core.";
				Class<?> source = Class.forName(core + "dataObjects.fullData.sources.FullDataSourceV2");
				Class<?> wrapper = Class.forName(core + "wrapperInterfaces.world.ILevelWrapper");
				Class<?> mapping = Class.forName(core + "dataObjects.fullData.FullDataPointIdMap");
				return new Inside(Class.forName(core + "api.internal.SharedApi").getMethod("getAbstractDhWorld"),
					Class.forName(core + "world.IDhWorld").getMethod("getLevel", wrapper),
					Class.forName(core + "level.IDhLevel").getMethod("getFullDataProvider"),
					Class.forName(core + "file.fullDatafile.V2.FullDataSourceProviderV2").getMethod("getAsync", long.class),
					Class.forName(core + "pos.DhSectionPos").getMethod("encode", byte.class, int.class, int.class),
					source.getField("mapping"), source.getMethod("getColumnAtRelPos", int.class, int.class),
					Class.forName(core + "util.DhApiTerrainDataPointUtil").getMethod("createApiDatapoint", int.class, mapping, byte.class, long.class),
					source.getMethod("close"));
			} catch (ReflectiveOperationException | LinkageError e) {
				OrbitClient.LOGGER.info("Map: only every block can be read from this version of Distant Horizons ({})", e.toString());
				return null;
			}
		}
	}

	private static volatile @Nullable Inside inside = FarMap.LOADED ? Inside.find() : null;

	/** They only wait for answers (where its own classes are not as known). */
	private static final ThreadPoolExecutor ASKERS = new ThreadPoolExecutor(16, 16, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
		Thread thread = new Thread(task, "Orbit far map (waiting)");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	});

	static {
		ASKERS.allowCoreThreadTimeOut(true);
	}

	private FarSource() {
	}

	/** Whether its coarser copies can be read. */
	static boolean coarse() {
		return inside != null;
	}

	/**
	 * Asks for 4 by 4 squares of a detail; (x, z) counts such groups of 16. All at once: it answers in order, and
	 * whoever waits for each before asking for the next waits long while it loads the land around.
	 */
	static List<Future<?>> ask(FarMap.Now now, int detail, int x, int z) throws NotNow {
		IDhApiLevelWrapper world = world(now.level());
		if (world == null) {
			throw new NotNow();
		}
		List<Future<?>> out = new ArrayList<>();
		Inside in = inside;
		try {
			Object provider = null;
			if (in != null) {
				Object all = in.world.invoke(null);
				Object level = all == null ? null : in.level.invoke(all, world);
				provider = level == null ? null : in.provider.invoke(level);
				if (provider == null) {
					throw new NotNow();
				}
			}
			for (int i = 0; i < SQUARES * SQUARES; i++) {
				int sx = x * SQUARES + i % SQUARES;
				int sz = z * SQUARES + i / SQUARES;
				if (in != null) {
					out.add((Future<?>) in.get.invoke(provider, (long) in.position.invoke(null, (byte) (6 + detail), sx, sz)));
				} else {
					out.add(ASKERS.submit(() -> everyBlock(world, sx, sz)));
				}
			}
		} catch (ReflectiveOperationException e) {
			throw changed(e);
		}
		return out;
	}

	private static DhApiTerrainDataPoint @Nullable [][][] everyBlock(IDhApiLevelWrapper world, int x, int z) {
		IDhApiTerrainDataRepo repo = DhApi.Delayed.terrainRepo;
		try (IDhApiTerrainDataCache cache = repo.createSoftCache()) {
			DhApiResult<DhApiTerrainDataPoint[][][]> result = repo.getAllTerrainDataAtDetailLevelAndPos(world, (byte) 6, x, z, cache);
			return result.success ? result.payload : null;
		}
	}

	/** Its own classes are not as known after all: without them from now on. */
	private static NotNow changed(ReflectiveOperationException e) {
		if (e instanceof InvocationTargetException) {
			// (It failed itself, as when the world is being left.)
			OrbitClient.LOGGER.debug("Map: Distant Horizons has no answer", e);
		} else {
			inside = null;
			OrbitClient.LOGGER.warn("Map: only every block can be read from this version of Distant Horizons", e);
		}
		return new NotNow();
	}

	/** The 16 by 16 chunks of what was asked for, null where it knows nothing. Waits for the answers. */
	static @Nullable MapChunk[] chunks(FarMap.Now now, List<Future<?>> asked) throws NotNow {
		MapChunk[] out = new MapChunk[256];
		Inside in = inside;
		IDhApiLevelWrapper world = world(now.level());
		if (world == null) {
			throw new NotNow();
		}
		long time = System.currentTimeMillis();
		for (int i = 0; i < asked.size(); i++) {
			Object answer = answer(now, asked.get(i));
			DhApiTerrainDataPoint[][][] square = answer instanceof DhApiTerrainDataPoint[][][] points ? points : answer == null || in == null ? null : square(in, answer, world.getMinHeight());
			if (answer == null) {
				throw new NotNow();
			}
			for (int j = 0; square != null && j < 16; j++) {
				MapScan.Blocks blocks = new Columns(square, (j & 3) * 16, (j >> 2) * 16, now.bottom());
				MapChunk chunk = MapScan.scan(now.roof() == null ? blocks : WorldMap.under(blocks, now.roof()), MapLooks.INSTANCE, 5000, now.roof() != null, time);
				if (!chunk.isEmpty()) {
					out[(i / SQUARES * 4 + (j >> 2)) * 16 + i % SQUARES * 4 + (j & 3)] = chunk;
				}
			}
		}
		return out;
	}

	private static @Nullable Object answer(FarMap.Now now, Future<?> future) throws NotNow {
		long until = System.currentTimeMillis() + PATIENCE_MS;
		while (FarMap.playing(now) && System.currentTimeMillis() < until) {
			try {
				return future.get(250, TimeUnit.MILLISECONDS);
			} catch (TimeoutException e) {
				// Is the world still there?
				continue;
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				break;
			} catch (ExecutionException | CancellationException e) {
				OrbitClient.LOGGER.debug("Map: Distant Horizons has no answer", e);
				break;
			}
		}
		throw new NotNow();
	}

	/** A square's columns, null when it has none. */
	private static DhApiTerrainDataPoint @Nullable [][][] square(Inside in, Object source, int bottom) throws NotNow {
		DhApiTerrainDataPoint[][][] out = null;
		try {
			Object names = in.names.get(source);
			for (int x = 0; x < 64; x++) {
				for (int z = 0; z < 64; z++) {
					List<?> column = (List<?>) in.column.invoke(source, x, z);
					if (column == null || column.isEmpty()) {
						continue;
					}
					DhApiTerrainDataPoint[] points = new DhApiTerrainDataPoint[column.size()];
					for (int i = 0; i < points.length; i++) {
						long point = (Long) column.get(i);
						// (0 is a gap.)
						points[i] = point == 0 ? null : (DhApiTerrainDataPoint) in.point.invoke(null, bottom, names, (byte) 0, point);
					}
					out = out == null ? new DhApiTerrainDataPoint[64][64][] : out;
					out[x][z] = points;
				}
			}
			in.close.invoke(source);
		} catch (ReflectiveOperationException e) {
			throw changed(e);
		}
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

	/** A chunk as it has it: for each column, stretches of the same block. */
	private static final class Columns implements MapScan.Blocks {
		private final DhApiTerrainDataPoint [][][] data;
		private final int x0;
		private final int z0;
		private final int bottom;
		/** The one last asked for: the next is nearly always in it too. */
		private @Nullable DhApiTerrainDataPoint last;
		private int lastColumn = -1;

		Columns(DhApiTerrainDataPoint[][][] data, int x0, int z0, int bottom) {
			this.data = data;
			this.x0 = x0;
			this.z0 = z0;
			this.bottom = bottom;
		}

		private @Nullable DhApiTerrainDataPoint at(int x, int y, int z) {
			int column = z << 4 | x;
			DhApiTerrainDataPoint known = last;
			if (known != null && column == lastColumn && y >= known.bottomYBlockPos && y < known.topYBlockPos) {
				return known;
			}
			if (data[x0 + x][z0 + z] != null) {
				for (DhApiTerrainDataPoint point : data[x0 + x][z0 + z]) {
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
			if (data[x0 + x][z0 + z] != null) {
				for (DhApiTerrainDataPoint point : data[x0 + x][z0 + z]) {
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
		public char biome(int x, int y, int z) {
			DhApiTerrainDataPoint point = at(x, y, z);
			// (Its text: the game's own object it holds has lost its name.)
			String name = point == null || point.biomeWrapper == null ? null : point.biomeWrapper.toString();
			return name != null && BIOME.matcher(name).matches() ? MapPalette.BIOMES.of(name) : 0;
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
