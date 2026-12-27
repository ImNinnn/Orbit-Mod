package dev.orbit.cosmetic.common.map;

import java.util.Arrays;

/**
 * What the map knows of a chunk: for each column (z * 16 + x) the block seen from above, how high it is, what stands
 * on it, and the ground under water. Never changed once made, so any thread may read it. Numbers are of
 * {@link MapPalette}.
 */
public final class MapChunk {
	public static final int COLUMNS = 256;

	/** When it was seen (milliseconds). */
	public final long time;
	/** The block on top (water where there is water); 0 where nothing is known, or nothing is there. */
	final char[] top;
	/** What one sees through or past on top of it: a flower, glass, snow; 0 for nothing. */
	final char[] over;
	/** The block under the water. */
	final char[] floor;
	final short[] height;
	/** How deep the water is (0 on land). */
	final byte[] depth;
	/** By 4 by 4 columns, as the game has them. */
	final char[] biomes;
	/** The light over it: the sky's (by day) in the high four bits, that of torches and the like in the low ones. */
	final byte[] light;

	MapChunk(long time, char[] top, char[] over, char[] floor, short[] height, byte[] depth, char[] biomes, byte[] light) {
		this.time = time;
		this.top = top;
		this.over = over;
		this.floor = floor;
		this.height = height;
		this.depth = depth;
		this.biomes = biomes;
		this.light = light;
	}

	public char top(int x, int z) {
		return top[z << 4 | x];
	}

	public int height(int x, int z) {
		return height[z << 4 | x];
	}

	public int depth(int x, int z) {
		return depth[z << 4 | x] & 255;
	}

	public char biome(int x, int z) {
		return biomes[z >> 2 << 2 | x >> 2];
	}

	/** Whether some of its columns have nothing in them: one sees past it there. */
	public boolean hasHoles() {
		for (char block : top) {
			if (block == 0) {
				return true;
			}
		}
		return false;
	}

	/** Whether nothing of it is known, or nothing is there. */
	public boolean isEmpty() {
		for (char block : top) {
			if (block != 0) {
				return false;
			}
		}
		return true;
	}

	/** Whether it shows the same, whenever it was seen. */
	public boolean same(MapChunk other) {
		return Arrays.equals(top, other.top) && Arrays.equals(height, other.height) && Arrays.equals(over, other.over) && Arrays.equals(floor, other.floor)
			&& Arrays.equals(depth, other.depth) && Arrays.equals(biomes, other.biomes) && Arrays.equals(light, other.light);
	}

	/** This one, with what an older one knows of the columns it does not (parts of a cave seen earlier). */
	public MapChunk over(MapChunk older) {
		boolean whole = true;
		for (char block : top) {
			whole &= block != 0;
		}
		if (whole) {
			return this;
		}
		char[] newTop = top.clone();
		char[] newOver = over.clone();
		char[] newFloor = floor.clone();
		short[] newHeight = height.clone();
		byte[] newDepth = depth.clone();
		byte[] newLight = light.clone();
		for (int i = 0; i < COLUMNS; i++) {
			if (newTop[i] == 0) {
				newTop[i] = older.top[i];
				newOver[i] = older.over[i];
				newFloor[i] = older.floor[i];
				newHeight[i] = older.height[i];
				newDepth[i] = older.depth[i];
				newLight[i] = older.light[i];
			}
		}
		return new MapChunk(time, newTop, newOver, newFloor, newHeight, newDepth, biomes, newLight);
	}
}
