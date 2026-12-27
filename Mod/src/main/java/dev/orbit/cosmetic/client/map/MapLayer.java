package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.map.MapChunk;
import dev.orbit.cosmetic.common.map.MapCodec;
import dev.orbit.cosmetic.common.map.MapPainter;
import dev.orbit.cosmetic.common.map.MapStyle;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * One sheet of the map: a dimension's surface, or its caves at one depth. Kept in a folder as regions of 16 by 16
 * chunks ({@code r.X.Z.map}), read when they are looked at, with small pictures of each ({@code s.X.Z...}) for when
 * the map is zoomed far out. Only the map's own threads read, change and save it; the game's thread never waits.
 */
final class MapLayer implements MapPainter.Chunks {
	static final int REGION = 16;
	private static final int SMALL = 64;
	private static final int KEPT_REGIONS = 72;
	private static final Pattern FILE = Pattern.compile("r\\.(-?\\d{1,7})\\.(-?\\d{1,7})\\.map");

	private static final class Region {
		final AtomicReferenceArray<@Nullable MapChunk> chunks = new AtomicReferenceArray<>(REGION * REGION);
		volatile boolean changed;
		volatile long used = System.currentTimeMillis();
	}

	/** Null for one only in memory (it is not known yet which world this is). */
	private volatile @Nullable Path folder;
	private final Map<Long, Region> regions = new ConcurrentHashMap<>();
	/** The regions there are, read or not. */
	private final Set<Long> known = ConcurrentHashMap.newKeySet();
	private final Map<Long, int[]> smalls = new ConcurrentHashMap<>();

	/** What shows where this one knows nothing (for the cave at a chosen height), or null. */
	private volatile @Nullable MapLayer behind;

	/** A cave's: the sun reaches it only through its mouth, whatever the time. */
	final boolean cave;

	/** What another mod knows (see {@link FarMap}): it waits for what this player saw. */
	final boolean far;

	/** The far sheet shown under this one, or null: where both meet there is an outline. */
	volatile @Nullable MapLayer beneath;

	/** The far sheet's: what this player saw of the same land, or null. Where they saw nothing at all, nothing shows. */
	volatile @Nullable MapLayer above;

	/** In a small picture: seen, and nothing is there (see-through, but not 0 as where nobody was). */
	static final int NOTHING = 1;

	MapLayer(@Nullable Path folder, boolean cave) {
		this(folder, cave, false);
	}

	MapLayer(@Nullable Path folder, boolean cave, boolean far) {
		this.folder = folder;
		this.cave = cave;
		this.far = far;
		if (folder != null && Files.isDirectory(folder)) {
			try (Stream<Path> files = Files.list(folder)) {
				files.forEach(file -> {
					Matcher name = FILE.matcher(file.getFileName().toString());
					if (name.matches()) {
						known.add(key(Integer.parseInt(name.group(1)), Integer.parseInt(name.group(2))));
					}
				});
			} catch (IOException e) {
				OrbitClient.LOGGER.warn("Map: {} cannot be read", folder, e);
			}
		}
	}

	static long key(int x, int z) {
		return (long) x << 32 | z & 0xFFFFFFFFL;
	}

	@Nullable Path folder() {
		return folder;
	}

	boolean hasRegion(int x, int z) {
		MapLayer under = behind;
		return known.contains(key(x, z)) || under != null && under.hasRegion(x, z);
	}

	void behind(@Nullable MapLayer layer) {
		behind = layer;
		smalls.clear();
	}

	/** Takes a chunk's place whatever was there: one with nothing in it hides what is behind. */
	void show(int x, int z, MapChunk chunk) {
		region(x >> 4, z >> 4, true).chunks.set((z & 15) << 4 | x & 15, chunk);
		known.add(key(x >> 4, z >> 4));
		smalls.clear();
	}

	/** Forgets the chunks farther from one than this. */
	void keepNear(int x, int z, int reach) {
		regions.forEach((key, region) -> {
			for (int i = 0; i < REGION * REGION; i++) {
				int cx = ((int) (key >> 32) << 4) + (i & 15);
				int cz = ((int) (long) key << 4) + (i >> 4);
				if (Math.max(Math.abs(cx - x), Math.abs(cz - z)) > reach) {
					region.chunks.set(i, null);
				}
			}
		});
		smalls.clear();
	}

	/** When a region's file last changed (seconds); now for one not saved yet. */
	long changedAt(int x, int z) {
		Path in = folder;
		try {
			return in == null ? 0 : Files.getLastModifiedTime(file(in, x, z)).toMillis() / 1000;
		} catch (IOException e) {
			return System.currentTimeMillis() / 1000;
		}
	}

	Set<Long> known() {
		return known;
	}

	@Override
	public @Nullable MapChunk chunk(int x, int z) {
		Region region = region(x >> 4, z >> 4, false);
		MapChunk chunk = region == null ? null : region.chunks.get((z & 15) << 4 | x & 15);
		MapLayer under = behind;
		return chunk == null && under != null ? under.chunk(x, z) : chunk;
	}

	/** Whether a chunk is known; {@code small}: told by its region's small picture, for many regions at once. */
	boolean has(int x, int z, boolean small) {
		if (!small) {
			return chunk(x, z) != null;
		}
		int[] picture = small(x >> 4, z >> 4, OrbitClient.get().config().mapStyle);
		return picture != null && picture[((z & 15) * 4 + 1) * SMALL + (x & 15) * 4 + 1] != 0;
	}

	/** The chunk if its region is in memory, for the game's thread: never reads a file. */
	@Nullable MapChunk peek(int x, int z) {
		Region region = regions.get(key(x >> 4, z >> 4));
		MapChunk chunk = region == null ? null : region.chunks.get((z & 15) << 4 | x & 15);
		MapLayer under = behind;
		return chunk == null && under != null ? under.peek(x, z) : chunk;
	}

	private @Nullable Region region(int x, int z, boolean make) {
		long key = key(x, z);
		Region region = regions.get(key);
		if (region == null) {
			if (!make && !known.contains(key)) {
				return null;
			}
			region = regions.computeIfAbsent(key, k -> read(x, z));
		}
		region.used = System.currentTimeMillis();
		return region;
	}

	private Path file(Path folder, int x, int z) {
		return folder.resolve("r." + x + "." + z + ".map");
	}

	private Region read(int x, int z) {
		Region region = new Region();
		Path in = folder;
		Path file = in == null ? null : file(in, x, z);
		if (file != null && Files.isRegularFile(file)) {
			try (BufferedInputStream stream = new BufferedInputStream(Files.newInputStream(file))) {
				for (MapCodec.Placed placed : MapCodec.read(stream)) {
					region.chunks.set((placed.z() & 15) << 4 | placed.x() & 15, placed.chunk());
				}
			} catch (IOException e) {
				OrbitClient.LOGGER.warn("Map: {} is damaged; that part starts again", file, e);
				try {
					// Kept aside, not written over.
					Files.move(file, file.resolveSibling(file.getFileName() + ".damaged"), StandardCopyOption.REPLACE_EXISTING);
				} catch (IOException again) {
					OrbitClient.LOGGER.debug("Map: {} stays", file, again);
				}
			}
		}
		return region;
	}

	/**
	 * Keeps what a chunk looks like now. False when it was known like that already.
	 *
	 * @param fill what is known of the columns the new one leaves out stays
	 */
	boolean put(int x, int z, MapChunk chunk, boolean fill) {
		Region region = region(x >> 4, z >> 4, true);
		int at = (z & 15) << 4 | x & 15;
		MapChunk old = region.chunks.get(at);
		if (old != null) {
			chunk = fill ? chunk.over(old) : chunk;
			if (chunk.same(old)) {
				return false;
			}
		} else if (chunk.isEmpty() && (cave || far)) {
			// (On the surface it is worth knowing: what was there is gone.)
			return false;
		}
		region.chunks.set(at, chunk);
		region.changed = true;
		known.add(key(x >> 4, z >> 4));
		for (MapStyle style : MapStyle.values()) {
			smalls.remove(smallKey(x >> 4, z >> 4, style));
		}
		smalls.remove(smallKey(x >> 4, z >> 4, null));
		return true;
	}

	/** Everything known, for a sheet of which the folder was not known yet. */
	List<MapCodec.Placed> all() {
		List<MapCodec.Placed> out = new ArrayList<>();
		regions.forEach((key, region) -> collect(key, region, out));
		return out;
	}

	private static void collect(long key, Region region, List<MapCodec.Placed> out) {
		int x = (int) (key >> 32) << 4;
		int z = (int) key << 4;
		for (int i = 0; i < region.chunks.length(); i++) {
			MapChunk chunk = region.chunks.get(i);
			if (chunk != null) {
				out.add(new MapCodec.Placed(x + (i & 15), z + (i >> 4), chunk));
			}
		}
	}

	/** Saves what changed, and lets go of regions not looked at for long. */
	void save() {
		Path to = folder;
		if (to == null) {
			return;
		}
		for (Map.Entry<Long, Region> entry : regions.entrySet()) {
			Region region = entry.getValue();
			if (!region.changed) {
				continue;
			}
			region.changed = false;
			int x = (int) (entry.getKey() >> 32);
			int z = (int) (long) entry.getKey();
			List<MapCodec.Placed> chunks = new ArrayList<>();
			collect(entry.getKey(), region, chunks);
			try {
				Files.createDirectories(to);
				Path file = file(to, x, z);
				Path temp = to.resolve(file.getFileName() + ".new");
				try (BufferedOutputStream out = new BufferedOutputStream(Files.newOutputStream(temp))) {
					MapCodec.write(out, chunks);
				}
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
				forgetSmall(to, x, z);
			} catch (IOException e) {
				region.changed = true;
				OrbitClient.LOGGER.warn("Map: a part cannot be saved in {}", to, e);
				return;
			}
		}
		if (regions.size() > KEPT_REGIONS) {
			regions.entrySet().stream().filter(entry -> !entry.getValue().changed).sorted(java.util.Comparator.comparingLong(entry -> entry.getValue().used))
				.limit(regions.size() - KEPT_REGIONS).map(Map.Entry::getKey).toList().forEach(regions::remove);
		}
	}

	// ---------------------------------------------------------------- small pictures

	private static long smallKey(int x, int z, @Nullable MapStyle style) {
		return key(x, z) * 31 + (style == null ? 7 : style.ordinal());
	}

	private Path smallFile(Path folder, int x, int z, @Nullable MapStyle style) {
		return folder.resolve("s." + x + "." + z + "." + (style == null ? "l" : style == MapStyle.VANILLA ? "v" : "a") + ".pic");
	}

	private void forgetSmall(Path folder, int x, int z) throws IOException {
		for (MapStyle style : MapStyle.values()) {
			Files.deleteIfExists(smallFile(folder, x, z, style));
		}
		Files.deleteIfExists(smallFile(folder, x, z, null));
	}

	/** The blocks look different now (other resource packs). */
	void forgetSmalls() {
		smalls.clear();
		Path in = folder;
		if (in != null) {
			for (long key : known) {
				try {
					Files.deleteIfExists(smallFile(in, (int) (key >> 32), (int) key, MapStyle.ACCURATE));
				} catch (IOException e) {
					OrbitClient.LOGGER.debug("Map: a small picture stays", e);
				}
			}
		}
	}

	/** A region 64 by 64 pixels (4 blocks a pixel), or null for one not known; how dark it is ({@link MapPainter#dark}) for no style. */
	int @Nullable [] small(int x, int z, @Nullable MapStyle style) {
		if (!hasRegion(x, z)) {
			return null;
		}
		// (Several painters may want the same one: its file is written once.)
		synchronized (smalls) {
			return makeSmall(x, z, style);
		}
	}

	private int[] makeSmall(int x, int z, @Nullable MapStyle style) {
		long key = smallKey(x, z, style);
		int[] have = smalls.get(key);
		if (have != null) {
			return have;
		}
		Region loaded = regions.get(key(x, z));
		Path in = folder;
		Path file = in == null ? null : smallFile(in, x, z, style);
		int[] picture = null;
		if (file != null && (loaded == null || !loaded.changed) && Files.isRegularFile(file)) {
			try (DataInputStream stream = new DataInputStream(new InflaterInputStream(new BufferedInputStream(Files.newInputStream(file))))) {
				picture = new int[SMALL * SMALL];
				for (int i = 0; i < picture.length; i++) {
					picture[i] = stream.readInt();
				}
			} catch (IOException e) {
				picture = null;
			}
		}
		if (picture == null) {
			picture = MapPainter.shrink(style == null ? MapPainter.dark(this, cave, x * 256, z * 256, 256) : MapPainter.paint(this, MapLooks.INSTANCE, style, x * 256, z * 256, 256, 1), 256, 4);
			for (int i = 0; style != null && i < picture.length; i++) {
				if (picture[i] == 0 && chunk((x << 4) + (i % SMALL >> 2), (z << 4) + (i / SMALL >> 2)) != null) {
					picture[i] = NOTHING;
				}
			}
			if (file != null && (loaded == null || !loaded.changed)) {
				try (DataOutputStream stream = new DataOutputStream(new DeflaterOutputStream(new BufferedOutputStream(Files.newOutputStream(file))))) {
					for (int color : picture) {
						stream.writeInt(color);
					}
				} catch (IOException e) {
					OrbitClient.LOGGER.debug("Map: a small picture is not kept", e);
				}
			}
		}
		if (smalls.size() > 1500) {
			smalls.clear();
		}
		smalls.put(key, picture);
		return picture;
	}
}
