package dev.orbit.cosmetic.common.map;

import org.jspecify.annotations.Nullable;

/** How the map draws a block: its colour on Minecraft's maps, and its picture from above in several sizes. */
public final class BlockLook {
	/** Which colour the tinted parts take: the biome's, or always the same one. */
	public enum Tint {
		GRASS, FOLIAGE, DRY_FOLIAGE, WATER, FIXED
	}

	/** Pictures 16, 8, 4 and 1 pixels wide. */
	private static final int[] SIZES = {16, 8, 4, 1};

	/** RGB on Minecraft's maps; 0 for blocks they leave out. */
	public final int mapColor;
	/** A block this game does not have (a mod's, another version's). */
	public final boolean unknown;
	/** Nothing shows through it. */
	public final boolean opaque;
	public final Tint tint;
	public final int fixedTint;
	/** A plant seen from the side: only drawn when it is a flower (grass would hide the ground). */
	public final boolean standing;
	private final int[][] pixels = new int[SIZES.length][];
	private final byte[][] tints = new byte[SIZES.length][];
	private final boolean tinted;

	public BlockLook(int mapColor, BlockTops.@Nullable Top top, Tint tint, int fixedTint) {
		this(mapColor, top, tint, fixedTint, false);
	}

	public BlockLook(int mapColor, BlockTops.@Nullable Top top, Tint tint, int fixedTint, boolean unknown) {
		this.unknown = unknown;
		this.mapColor = mapColor;
		this.tint = tint;
		this.fixedTint = fixedTint;
		this.standing = top != null && top.standing();
		this.opaque = top == null || top.opaque();
		boolean anyTint = false;
		for (int level = 0; level < SIZES.length; level++) {
			int size = SIZES[level];
			pixels[level] = new int[size * size];
			tints[level] = new byte[size * size];
			for (int i = 0; i < size * size; i++) {
				if (top == null) {
					// Not known from the packs: the map's colour.
					pixels[level][i] = mapColor == 0 ? 0 : 0xFF000000 | mapColor;
				} else {
					shrink(top, size, i % size, i / size, level, i);
					anyTint |= tints[level][i] != 0;
				}
			}
		}
		this.tinted = anyTint;
	}

	/** One pixel of a smaller picture: the mean of the pixels it stands for. */
	private void shrink(BlockTops.Top top, int size, int x, int y, int level, int at) {
		int step = BlockTops.SIZE / size;
		long a = 0, r = 0, g = 0, b = 0, t = 0;
		for (int j = 0; j < step; j++) {
			for (int i = 0; i < step; i++) {
				int from = (y * step + j) * BlockTops.SIZE + x * step + i;
				int color = top.pixels()[from];
				int alpha = color >>> 24;
				a += alpha;
				r += (long) (color >> 16 & 255) * alpha;
				g += (long) (color >> 8 & 255) * alpha;
				b += (long) (color & 255) * alpha;
				t += top.tints()[from] != 0 ? alpha : -alpha;
			}
		}
		if (a > 0) {
			pixels[level][at] = (int) (a / (step * step)) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
			tints[level][at] = (byte) (t > 0 ? 1 : 0);
		}
	}

	public boolean isTinted() {
		return tinted;
	}

	/** Which of the pictures is {@code size} pixels wide. */
	static int level(int size) {
		return size >= 16 ? 0 : size >= 8 ? 1 : size >= 4 ? 2 : 3;
	}

	int pixel(int level, int at) {
		return pixels[level][at];
	}

	boolean tinted(int level, int at) {
		return tints[level][at] != 0;
	}
}
