package dev.orbit.cosmetic.common.map;

/** Makes a {@link MapChunk} of a chunk's blocks, wherever they come from (the game, a save file). */
public final class MapScan {
	/** What a block is to the map. */
	public static final byte SOLID = 0;
	public static final byte AIR = 1;
	/** Water, and everything standing in water. */
	public static final byte WATER = 2;
	/** Shown on top of what is under it: plants, glass, rails, snow. */
	public static final byte OVER = 3;

	/** The blocks of one chunk. */
	public interface Blocks {
		/** The lowest block's height. */
		int bottom();

		/** Where to look down from in a column (x, z: 0 to 15): its highest block, or lower. */
		int start(int x, int z);

		/** The block's number in {@link MapPalette#STATES}. */
		char state(int x, int y, int z);

		/** The biome's number in {@link MapPalette#BIOMES} (any height near). */
		char biome(int x, int y, int z);
	}

	public interface Kinds {
		byte kind(char state);
	}

	private static final char WATER_BLOCK = MapPalette.STATES.of("minecraft:water");

	private MapScan() {
	}

	/**
	 * @param reach how far down to look at most
	 * @param cave  under a roof: a column that starts in rock is looked at from the first hollow under it on, and
	 *              left unknown when there is none
	 */
	public static MapChunk scan(Blocks blocks, Kinds kinds, int reach, boolean cave, long time) {
		char[] top = new char[MapChunk.COLUMNS];
		char[] over = new char[MapChunk.COLUMNS];
		char[] floor = new char[MapChunk.COLUMNS];
		short[] height = new short[MapChunk.COLUMNS];
		byte[] depth = new byte[MapChunk.COLUMNS];
		char[] biomes = new char[16];
		int bottom = blocks.bottom();
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				int i = z << 4 | x;
				int y = blocks.start(x, z);
				int end = Math.max(bottom, y - reach);
				if (cave) {
					while (y >= end && kinds.kind(blocks.state(x, y, z)) == SOLID) {
						y--;
					}
					if (y < end) {
						continue;
					}
				}
				for (; y >= end; y--) {
					char state = blocks.state(x, y, z);
					byte kind = kinds.kind(state);
					if (kind == AIR) {
						continue;
					}
					if (kind == OVER) {
						if (over[i] == 0) {
							over[i] = state;
							height[i] = (short) y;
						}
						continue;
					}
					top[i] = state;
					height[i] = (short) y;
					if (kind == WATER) {
						top[i] = WATER_BLOCK;
						int surface = y;
						while (y > bottom && kinds.kind(blocks.state(x, y, z)) == WATER) {
							y--;
						}
						floor[i] = blocks.state(x, y, z);
						depth[i] = (byte) Math.min(255, surface - y);
					}
					break;
				}
				if (top[i] == 0 && over[i] != 0) {
					// Glass or a plant over nothing.
					top[i] = over[i];
					over[i] = 0;
				}
			}
		}
		for (int i = 0; i < 16; i++) {
			int x = (i & 3) << 2 | 2;
			int z = i >> 2 << 2 | 2;
			biomes[i] = blocks.biome(x, top[z << 4 | x] == 0 ? blocks.start(x, z) : height[z << 4 | x], z);
		}
		return new MapChunk(time, top, over, floor, height, depth, biomes);
	}
}
