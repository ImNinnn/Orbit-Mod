package dev.orbit.cosmetic.common.map;

import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Reads the chunks of a singleplayer world from its save files (region/r.X.Z.mca), so its map is not empty the first
 * time. Only what the map needs, in the format since 1.18; older chunks are left out (the game converts them when
 * they are next loaded). Read directly, as every Minecraft version has other classes for it. Never writes.
 */
public final class SavedChunks implements AutoCloseable {
	private static final int SECTOR = 4096;
	private static final int MOST_BYTES = 8 << 20;

	private final RandomAccessFile file;
	private final int[] places = new int[1024];
	private final int[] times = new int[1024];

	public SavedChunks(Path region) throws IOException {
		file = new RandomAccessFile(region.toFile(), "r");
		try {
			byte[] head = new byte[2 * SECTOR];
			file.readFully(head);
			DataInputStream in = new DataInputStream(new ByteArrayInputStream(head));
			for (int i = 0; i < 1024; i++) {
				places[i] = in.readInt();
			}
			for (int i = 0; i < 1024; i++) {
				times[i] = in.readInt();
			}
		} catch (IOException e) {
			file.close();
			throw e;
		}
	}

	@Override
	public void close() throws IOException {
		file.close();
	}

	public boolean has(int x, int z) {
		return places[(z & 31) << 5 | x & 31] != 0;
	}

	/** When the chunk was saved (milliseconds). */
	public long time(int x, int z) {
		return times[(z & 31) << 5 | x & 31] * 1000L;
	}

	/** The chunk's blocks, or null when it is not there, not finished or in a format not known. */
	public MapScan.@Nullable Blocks read(int x, int z) throws IOException {
		int place = places[(z & 31) << 5 | x & 31];
		if (place == 0) {
			return null;
		}
		file.seek((long) (place >>> 8) * SECTOR);
		int length = file.readInt();
		int packing = file.readUnsignedByte();
		if (length <= 1 || length > MOST_BYTES) {
			return null;
		}
		byte[] bytes = new byte[length - 1];
		file.readFully(bytes);
		InputStream raw = new ByteArrayInputStream(bytes);
		InputStream in = switch (packing) {
			case 1 -> new GZIPInputStream(raw);
			case 2 -> new InflaterInputStream(raw);
			case 3 -> raw;
			default -> null;
		};
		if (in == null) {
			return null;
		}
		try (DataInputStream data = new DataInputStream(new java.io.BufferedInputStream(in))) {
			if (data.readByte() != 10) {
				return null;
			}
			data.readUTF();
			return blocks(compound(data, 0));
		} catch (ClassCastException | IllegalStateException e) {
			throw new IOException("Not a chunk", e);
		}
	}

	// ---------------------------------------------------------------- the chunk

	private record Section(char[] states, long @Nullable [] stateData, char[] biomes, long @Nullable [] biomeData,
		byte @Nullable [] blockLight, byte @Nullable [] skyLight) {
		private static int light(byte @Nullable [] data, int index) {
			return data == null || data.length != 2048 ? 0 : data[index >> 1] >> ((index & 1) << 2) & 15;
		}

		private static int at(long @Nullable [] data, int least, int names, int index) {
			if (data == null || names <= 1) {
				return 0;
			}
			int bits = Math.max(least, 32 - Integer.numberOfLeadingZeros(names - 1));
			int each = 64 / bits;
			int in = index / each;
			return in >= data.length ? 0 : (int) (data[in] >>> index % each * bits & (1L << bits) - 1);
		}

		char state(int x, int y, int z) {
			int i = at(stateData, 4, states.length, y << 8 | z << 4 | x);
			return i < states.length ? states[i] : 0;
		}

		char biome(int x, int y, int z) {
			int i = at(biomeData, 1, biomes.length, y >> 2 << 4 | z >> 2 << 2 | x >> 2);
			return i < biomes.length ? biomes[i] : 0;
		}
	}

	private static final char AIR = MapPalette.STATES.of("minecraft:air");

	private static MapScan.@Nullable Blocks blocks(Map<String, Object> chunk) {
		if (!(chunk.get("sections") instanceof List<?> list) || chunk.get("Status") instanceof String status && !status.endsWith("full")) {
			return null;
		}
		TreeMap<Integer, Section> sections = new TreeMap<>();
		int highest = Integer.MIN_VALUE;
		for (Object entry : list) {
			if (!(entry instanceof Map<?, ?> section) || !(section.get("Y") instanceof Number y) || !(section.get("block_states") instanceof Map<?, ?> states)) {
				continue;
			}
			char[] names = states(states.get("palette"));
			char[] biomes = {0};
			long[] biomeData = null;
			if (section.get("biomes") instanceof Map<?, ?> in) {
				biomes = biomes(in.get("palette"));
				biomeData = in.get("data") instanceof long[] data ? data : null;
			}
			if (names.length == 0) {
				continue;
			}
			sections.put(y.intValue(), new Section(names, states.get("data") instanceof long[] data ? data : null, biomes, biomeData,
				section.get("BlockLight") instanceof byte[] light ? light : null, section.get("SkyLight") instanceof byte[] light ? light : null));
			if (names.length > 1 || names[0] != AIR) {
				highest = Math.max(highest, y.intValue());
			}
		}
		if (sections.isEmpty()) {
			return null;
		}
		int bottom = sections.firstKey() * 16;
		int start = Math.max(bottom, highest == Integer.MIN_VALUE ? bottom : highest * 16 + 15);
		return new MapScan.Blocks() {
			@Override
			public int bottom() {
				return bottom;
			}

			@Override
			public int start(int x, int z) {
				return start;
			}

			@Override
			public char state(int x, int y, int z) {
				Section section = sections.get(y >> 4);
				return section == null ? AIR : section.state(x, y & 15, z);
			}

			@Override
			public char biome(int x, int y, int z) {
				Section section = sections.get(y >> 4);
				return section == null ? 0 : section.biome(x, y & 15, z);
			}

			@Override
			public byte light(int x, int y, int z) {
				Section section = sections.get(y >> 4);
				int index = (y & 15) << 8 | z << 4 | x;
				return section == null ? 0 : (byte) (Section.light(section.skyLight, index) << 4 | Section.light(section.blockLight, index));
			}
		};
	}

	private static char[] states(@Nullable Object palette) {
		if (!(palette instanceof List<?> list)) {
			return new char[0];
		}
		char[] out = new char[list.size()];
		for (int i = 0; i < out.length; i++) {
			if (list.get(i) instanceof Map<?, ?> state && state.get("Name") instanceof String name) {
				StringBuilder text = new StringBuilder(name);
				if (state.get("Properties") instanceof Map<?, ?> properties && !properties.isEmpty()) {
					// By name, as the game's own states are written for the map.
					TreeMap<String, String> sorted = new TreeMap<>();
					properties.forEach((key, value) -> sorted.put(String.valueOf(key), String.valueOf(value)));
					text.append('[');
					sorted.forEach((key, value) -> text.append(text.charAt(text.length() - 1) == '[' ? "" : ",").append(key).append('=').append(value));
					text.append(']');
				}
				out[i] = MapPalette.STATES.of(text.toString());
			}
		}
		return out;
	}

	private static char[] biomes(@Nullable Object palette) {
		if (!(palette instanceof List<?> list) || list.isEmpty()) {
			return new char[] {0};
		}
		char[] out = new char[list.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = list.get(i) instanceof String name ? MapPalette.BIOMES.of(name) : 0;
		}
		return out;
	}

	// ---------------------------------------------------------------- Minecraft's data format (NBT)

	private static Map<String, Object> compound(DataInputStream in, int depth) throws IOException {
		Map<String, Object> out = new HashMap<>();
		for (byte type = in.readByte(); type != 0; type = in.readByte()) {
			String name = in.readUTF();
			out.put(name, value(in, type, depth + 1));
		}
		return out;
	}

	private static Object value(DataInputStream in, byte type, int depth) throws IOException {
		if (depth > 512) {
			throw new IOException("Too deep");
		}
		switch (type) {
			case 1:
				return in.readByte();
			case 2:
				return in.readShort();
			case 3:
				return in.readInt();
			case 4:
				return in.readLong();
			case 5:
				return in.readFloat();
			case 6:
				return in.readDouble();
			case 7:
				return in.readNBytes(size(in));
			case 8:
				return in.readUTF();
			case 9:
				byte of = in.readByte();
				int count = in.readInt();
				if (count > 0 && of == 0) {
					throw new IOException("A list of nothing");
				}
				List<Object> list = new ArrayList<>();
				for (int i = 0; i < count; i++) {
					list.add(value(in, of, depth + 1));
				}
				return list;
			case 10:
				return compound(in, depth);
			case 11:
				int[] ints = new int[size(in)];
				for (int i = 0; i < ints.length; i++) {
					ints[i] = in.readInt();
				}
				return ints;
			case 12:
				long[] longs = new long[size(in)];
				for (int i = 0; i < longs.length; i++) {
					longs[i] = in.readLong();
				}
				return longs;
			default:
				throw new IOException("Unknown tag " + type);
		}
	}

	private static int size(DataInputStream in) throws IOException {
		int size = in.readInt();
		if (size < 0 || size > MOST_BYTES) {
			throw new IOException("Too large");
		}
		return size;
	}
}
