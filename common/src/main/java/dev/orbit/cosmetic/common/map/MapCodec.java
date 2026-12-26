package dev.orbit.cosmetic.common.map;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Chunks of the map as bytes: a region's file, and what party members send each other. Names go along, numbers do not. */
public final class MapCodec {
	private static final int MAGIC = 0x4F4D4150;
	private static final int VERSION = 1;
	/** No more than a region's. */
	private static final int MOST = 256;

	/** A chunk with its place in the world (chunk coordinates). */
	public record Placed(int x, int z, MapChunk chunk) {
	}

	private MapCodec() {
	}

	/** The names used, by the order they come in the file. */
	private static final class Names {
		private final MapPalette palette;
		private final char[] local = new char[0x10000];
		private final List<String> names = new ArrayList<>();

		Names(MapPalette palette) {
			this.palette = palette;
		}

		void add(char[] numbers) {
			for (char number : numbers) {
				if (number != 0 && local[number] == 0) {
					names.add(palette.name(number));
					local[number] = (char) names.size();
				}
			}
		}

		void write(DataOutputStream out) throws IOException {
			out.writeShort(names.size());
			for (String name : names) {
				out.writeUTF(name);
			}
		}

		void write(DataOutputStream out, char[] numbers) throws IOException {
			for (char number : numbers) {
				out.writeShort(local[number]);
			}
		}
	}

	public static void write(OutputStream to, List<Placed> chunks) throws IOException {
		Names states = new Names(MapPalette.STATES);
		Names biomes = new Names(MapPalette.BIOMES);
		for (Placed placed : chunks) {
			states.add(placed.chunk().top);
			states.add(placed.chunk().over);
			states.add(placed.chunk().floor);
			biomes.add(placed.chunk().biomes);
		}
		DataOutputStream head = new DataOutputStream(to);
		head.writeInt(MAGIC);
		head.writeByte(VERSION);
		head.flush();
		Deflater deflater = new Deflater(6);
		try {
			DeflaterOutputStream packed = new DeflaterOutputStream(to, deflater, 1 << 14);
			DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(packed, 1 << 14));
			states.write(out);
			biomes.write(out);
			out.writeShort(chunks.size());
			for (Placed placed : chunks) {
				MapChunk chunk = placed.chunk();
				out.writeInt(placed.x());
				out.writeInt(placed.z());
				out.writeLong(chunk.time);
				states.write(out, chunk.top);
				states.write(out, chunk.over);
				states.write(out, chunk.floor);
				for (short height : chunk.height) {
					out.writeShort(height);
				}
				out.write(chunk.depth);
				biomes.write(out, chunk.biomes);
			}
			out.flush();
			packed.finish();
		} finally {
			deflater.end();
		}
	}

	/** Reads what {@link #write} wrote; anything out of place (it may come from another player) is an exception. */
	public static List<Placed> read(InputStream from) throws IOException {
		DataInputStream head = new DataInputStream(from);
		if (head.readInt() != MAGIC || head.readByte() != VERSION) {
			throw new IOException("Not a map of this version");
		}
		DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(new InflaterInputStream(from), 1 << 14));
		char[] states = names(in, MapPalette.STATES);
		char[] biomes = names(in, MapPalette.BIOMES);
		int count = in.readUnsignedShort();
		if (count > MOST) {
			throw new IOException("Too many chunks");
		}
		List<Placed> out = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			int x = in.readInt();
			int z = in.readInt();
			long time = in.readLong();
			char[] top = numbers(in, states, MapChunk.COLUMNS);
			char[] over = numbers(in, states, MapChunk.COLUMNS);
			char[] floor = numbers(in, states, MapChunk.COLUMNS);
			short[] height = new short[MapChunk.COLUMNS];
			for (int c = 0; c < height.length; c++) {
				height[c] = in.readShort();
			}
			byte[] depth = new byte[MapChunk.COLUMNS];
			in.readFully(depth);
			out.add(new Placed(x, z, new MapChunk(time, top, over, floor, height, depth, numbers(in, biomes, 16))));
		}
		return out;
	}

	private static char[] names(DataInputStream in, MapPalette palette) throws IOException {
		char[] numbers = new char[in.readUnsignedShort() + 1];
		for (int i = 1; i < numbers.length; i++) {
			numbers[i] = palette.of(in.readUTF());
		}
		return numbers;
	}

	private static char[] numbers(DataInputStream in, char[] names, int count) throws IOException {
		char[] out = new char[count];
		for (int i = 0; i < count; i++) {
			int local = in.readUnsignedShort();
			if (local >= names.length) {
				throw new IOException("Unknown name");
			}
			out[i] = names[local];
		}
		return out;
	}
}
