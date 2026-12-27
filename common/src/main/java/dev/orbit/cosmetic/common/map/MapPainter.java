package dev.orbit.cosmetic.common.map;

import org.jspecify.annotations.Nullable;

/** Draws parts of the map into pixels (ARGB, see-through where nothing is known). Any thread. */
public final class MapPainter {
	public interface Chunks {
		@Nullable MapChunk chunk(int x, int z);
	}

	/** How blocks look and which colours biomes give them. */
	public interface Looks {
		BlockLook look(char state);

		/** RGB. */
		int biomeTint(char biome, BlockLook.Tint tint, int x, int z);
	}

	private static final int UNKNOWN = 1;
	private static final BlockLook.Tint[] TINTS = BlockLook.Tint.values();

	private final Chunks chunks;
	private final Looks looks;
	private final MapStyle style;
	private final int size;
	/** The chunk last asked for: columns next to each other are nearly always in the same one. */
	private int lastX = Integer.MIN_VALUE;
	private int lastZ;
	private @Nullable MapChunk last;
	/** Biome colours by 4 by 4 columns around what is drawn, 0 where not looked up yet. */
	private final int[][] tints = new int[TINTS.length][];
	private int cellX;
	private int cellZ;
	private int cells;

	/** How many blocks apart the columns are. */
	private final int apart;

	private MapPainter(Chunks chunks, Looks looks, MapStyle style, int size, int apart) {
		this.apart = apart;
		this.chunks = chunks;
		this.looks = looks;
		this.style = style;
		this.size = size;
	}

	/**
	 * A square of the map from block (x0, z0), {@code blocks} wide, each block {@code size} pixels wide (1, 4, 8 or
	 * 16; Minecraft's own style only needs 1).
	 */
	public static int[] paint(Chunks chunks, Looks looks, MapStyle style, int x0, int z0, int blocks, int size) {
		return paint(chunks, looks, style, x0, z0, blocks, size, 1);
	}

	/** The same of land of which only every {@code apart}th column is known: its slopes are not that much steeper. */
	public static int[] paint(Chunks chunks, Looks looks, MapStyle style, int x0, int z0, int blocks, int size, int apart) {
		MapPainter painter = new MapPainter(chunks, looks, style, size, apart);
		painter.cellX = Math.floorDiv(x0, 4) - 1;
		painter.cellZ = Math.floorDiv(z0, 4) - 1;
		painter.cells = blocks / 4 + 3;
		int width = blocks * size;
		int[] out = new int[width * width];
		for (int z = 0; z < blocks; z++) {
			for (int x = 0; x < blocks; x++) {
				MapChunk chunk = painter.chunk(x0 + x, z0 + z);
				if (chunk == null) {
					// Nothing known up to the next chunk.
					x |= 15;
					continue;
				}
				int at = (z0 + z & 15) << 4 | x0 + x & 15;
				if (chunk.top[at] == 0) {
					continue;
				}
				if (style == MapStyle.VANILLA) {
					int color = painter.vanilla(chunk, at, x0 + x, z0 + z);
					for (int j = 0; j < size; j++) {
						java.util.Arrays.fill(out, (z * size + j) * width + x * size, (z * size + j) * width + (x + 1) * size, color);
					}
				} else {
					painter.accurate(chunk, at, x0 + x, z0 + z, out, (z * width + x) * size, width);
				}
			}
		}
		return out;
	}

	/**
	 * How dark the same square is without the sun, a pixel for each block: greys from black (as bright as by day) to
	 * white (no light at all).
	 *
	 * @param sky the sky's light counts too (a cave's mouth; on the surface it comes and goes with the day)
	 */
	public static int[] dark(Chunks chunks, boolean sky, int x0, int z0, int blocks) {
		int[] out = new int[blocks * blocks];
		for (int cz = z0 >> 4; cz <= z0 + blocks - 1 >> 4; cz++) {
			for (int cx = x0 >> 4; cx <= x0 + blocks - 1 >> 4; cx++) {
				MapChunk chunk = chunks.chunk(cx, cz);
				if (chunk == null) {
					continue;
				}
				for (int i = 0; i < MapChunk.COLUMNS; i++) {
					int x = (cx << 4 | i & 15) - x0;
					int z = (cz << 4 | i >> 4) - z0;
					if (chunk.top[i] != 0 && x >= 0 && z >= 0 && x < blocks && z < blocks) {
						int light = chunk.light[i] & 15;
						out[z * blocks + x] = 0xFF000000 | DARK[sky ? Math.max(light, chunk.light[i] >> 4 & 15) : light] * 0x010101;
					}
				}
			}
		}
		return out;
	}

	private static final int[] DARK = new int[16];

	static {
		for (int light = 0; light < 16; light++) {
			DARK[light] = (int) Math.round(255 * Math.pow(1 - light / 15.0, 1.3));
		}
	}

	/** Those greys as what is drawn over the map: night's blue, warm where a little light falls. */
	public static void shade(int[] greys) {
		for (int i = 0; i < greys.length; i++) {
			if (greys[i] != 0) {
				int dark = greys[i] & 255;
				greys[i] = dark << 24 | mix(0x050818, 0x4A2408, Math.min(1, (255 - dark) / 160F)) & 0xFFFFFF;
			}
		}
	}

	/** A picture made {@code by} times smaller, each pixel the mean of the known ones it stands for. */
	public static int[] shrink(int[] pixels, int width, int by) {
		int small = width / by;
		int[] out = new int[small * small];
		for (int y = 0; y < small; y++) {
			for (int x = 0; x < small; x++) {
				int n = 0, r = 0, g = 0, b = 0;
				for (int j = 0; j < by; j++) {
					for (int i = 0; i < by; i++) {
						int color = pixels[(y * by + j) * width + x * by + i];
						if (color >>> 24 != 0) {
							n++;
							r += color >> 16 & 255;
							g += color >> 8 & 255;
							b += color & 255;
						}
					}
				}
				if (n * 3 >= by * by) {
					out[y * small + x] = 0xFF000000 | r / n << 16 | g / n << 8 | b / n;
				}
			}
		}
		return out;
	}

	private @Nullable MapChunk chunk(int x, int z) {
		int cx = x >> 4;
		int cz = z >> 4;
		if (cx != lastX || cz != lastZ) {
			last = chunks.chunk(cx, cz);
			lastX = cx;
			lastZ = cz;
		}
		return last;
	}

	/** A column's height, or {@code otherwise} where it is not known. */
	private int height(int x, int z, int otherwise) {
		MapChunk chunk = chunk(x, z);
		int at = (z & 15) << 4 | x & 15;
		return chunk == null || chunk.top[at] == 0 ? otherwise : chunk.height[at];
	}

	// ---------------------------------------------------------------- as Minecraft's maps

	private int vanilla(MapChunk chunk, int at, int x, int z) {
		int height = chunk.height[at];
		BlockLook over = chunk.over[at] == 0 ? null : looks.look(chunk.over[at]);
		// (Minecraft's maps show the water over what stands in it.)
		boolean inWater = over != null && chunk.depth[at] != 0 && MapPalette.STATES.name(chunk.over[at]).contains("waterlogged=true");
		int color = over == null || over.unknown || inWater ? 0 : over.mapColor;
		if (color == 0) {
			color = looks.look(chunk.top[at]).mapColor;
		}
		int checker = x + z & 1;
		int light = 220;
		int depth = chunk.depth[at] & 255;
		if (depth > 0 && (over == null || inWater)) {
			double shade = depth * 0.1 + checker * 0.2;
			light = shade < 0.5 ? 255 : shade > 0.9 ? 180 : 220;
		} else {
			double slope = (height - height(x, z - 1, height)) * 4.0 / 5.0 / apart + (checker - 0.5) * 0.4;
			light = slope > 0.6 ? 255 : slope < -0.6 ? 180 : 220;
		}
		return 0xFF000000 | scale(color, light);
	}

	private static final int[][] SIDES = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}, {1, 1}, {-1, -1}, {0, 2}, {2, 0}, {0, -2}, {-2, 0}};

	/** The nearest ground nothing shows through, or null. */
	private @Nullable BlockLook beside(int x, int z) {
		for (int[] side : SIDES) {
			MapChunk chunk = chunk(x + side[0], z + side[1]);
			int at = (z + side[1] & 15) << 4 | x + side[0] & 15;
			if (chunk != null && chunk.top[at] != 0 && chunk.depth[at] == 0) {
				BlockLook look = looks.look(chunk.top[at]);
				if (look.opaque && !look.unknown) {
					return look;
				}
			}
		}
		return null;
	}

	private static int scale(int rgb, int by) {
		return (rgb >> 16 & 255) * by / 255 << 16 | (rgb >> 8 & 255) * by / 255 << 8 | (rgb & 255) * by / 255;
	}

	// ---------------------------------------------------------------- as the world looks

	private void accurate(MapChunk chunk, int at, int x, int z, int[] out, int from, int width) {
		int depth = chunk.depth[at] & 255;
		int height = chunk.height[at];
		int level = BlockLook.level(size);
		BlockLook top = looks.look(chunk.top[at]);
		BlockLook floor = depth > 0 && chunk.floor[at] != 0 ? looks.look(chunk.floor[at]) : null;
		BlockLook over = chunk.over[at] == 0 ? null : looks.look(chunk.over[at]);
		// (One not known is left out rather than a grey square over known ground.)
		if (over != null && (over.unknown || over.standing && over.isTinted())) {
			over = null;
		}
		int topTint = tint(top, x, z);
		// Seen through a dripstone or a fence that is all that is known of its column: the ground beside it. (Leaves
		// keep the dark between them.)
		BlockLook beside = top.opaque || floor != null || top.tint == BlockLook.Tint.FOLIAGE || top.tint == BlockLook.Tint.FIXED ? null : beside(x, z);
		int besideTint = beside == null ? 0 : tint(beside, x, z);
		int floorTint = floor == null ? 0 : tint(floor, x, z);
		int overTint = over == null ? 0 : tint(over, x, z);
		// Lit from the north-west, as Minecraft's maps are from the north.
		int north = height(x, z - 1, height);
		int west = height(x - 1, z, height);
		float rise = Math.max(-4, Math.min(4, (height - north) / (float) apart)) * 2 + Math.max(-4, Math.min(4, (height - west) / (float) apart));
		float light = depth > 0 ? 1 : 1 + (rise > 0 ? Math.min(0.16F, rise * 0.03F) : Math.max(-0.3F, rise * 0.045F));
		boolean edges = size >= 8 && depth == 0;
		boolean northWall = edges && north > height;
		boolean westWall = edges && west > height;
		boolean southWall = edges && height(x, z + 1, height) > height;
		boolean eastWall = edges && height(x + 1, z, height) > height;
		// Deep water hides the ground.
		float clear = depth == 0 ? 0 : Math.max(0.08F, 0.62F - depth * 0.045F);
		int shadow = size / 8;
		for (int j = 0; j < size; j++) {
			for (int i = 0; i < size; i++) {
				int pixel = j * size + i;
				int color = tinted(top, level, pixel, topTint);
				if (floor != null) {
					int ground = lit(BlockTops.over(tinted(floor, level, pixel, floorTint), 0xFF000000 | scale(floor.mapColor == 0 ? 0x707070 : floor.mapColor, 160)), 0.8F);
					color = mix(color, ground, clear);
				} else if (color >>> 24 < 255 && beside != null) {
					color = BlockTops.over(color, tinted(beside, level, pixel, besideTint));
				} else if (color >>> 24 < 255) {
					// Past a fence or a slab's gap: dark ground.
					color = BlockTops.over(color, 0xFF000000 | scale(top.mapColor == 0 ? 0x707070 : top.mapColor, 120));
				}
				if (over != null) {
					color = BlockTops.over(tinted(over, level, pixel, overTint), color);
				}
				float here = light;
				if (northWall && j < shadow || westWall && i < shadow || southWall && j >= size - shadow || eastWall && i >= size - shadow) {
					here *= 0.8F;
				}
				out[from + j * width + i] = 0xFF000000 | lit(color, here);
			}
		}
	}

	private static int tinted(BlockLook look, int level, int pixel, int tint) {
		int color = look.pixel(level, pixel);
		return look.tinted(level, pixel) ? color & 0xFF000000 | (color >> 16 & 255) * (tint >> 16 & 255) / 255 << 16
			| (color >> 8 & 255) * (tint >> 8 & 255) / 255 << 8 | (color & 255) * (tint & 255) / 255 : color;
	}

	private static int lit(int color, float by) {
		int r = Math.min(255, Math.round((color >> 16 & 255) * by));
		int g = Math.min(255, Math.round((color >> 8 & 255) * by));
		int b = Math.min(255, Math.round((color & 255) * by));
		return color & 0xFF000000 | r << 16 | g << 8 | b;
	}

	private static int mix(int color, int other, float by) {
		int out = 0xFF000000;
		for (int shift = 0; shift <= 16; shift += 8) {
			int a = color >> shift & 255;
			out |= Math.round(a + ((other >> shift & 255) - a) * by) << shift;
		}
		return out;
	}

	private int tint(BlockLook look, int x, int z) {
		if (!look.isTinted()) {
			return 0xFFFFFF;
		}
		if (look.tint == BlockLook.Tint.FIXED) {
			return look.fixedTint;
		}
		// Between the four nearest biome cells: borders blend softly, as in the game.
		float fx = (x - 1.5F) / 4;
		float fz = (z - 1.5F) / 4;
		int cx = (int) Math.floor(fx);
		int cz = (int) Math.floor(fz);
		int own = cell(look.tint, x >> 2, z >> 2);
		int a = known(cell(look.tint, cx, cz), own);
		int b = known(cell(look.tint, cx + 1, cz), own);
		int c = known(cell(look.tint, cx, cz + 1), own);
		int d = known(cell(look.tint, cx + 1, cz + 1), own);
		return a == b && b == c && c == d ? a : mix(mix(a, b, fx - cx), mix(c, d, fx - cx), fz - cz);
	}

	private static int known(int color, int otherwise) {
		return color == UNKNOWN ? otherwise : color;
	}

	/** The biome's colour (opaque), or {@link #UNKNOWN} outside the known map. */
	private int cell(BlockLook.Tint tint, int cx, int cz) {
		int[] known = tints[tint.ordinal()];
		if (known == null) {
			known = tints[tint.ordinal()] = new int[cells * cells];
		}
		int at = Math.max(0, Math.min(cells - 1, cz - cellZ)) * cells + Math.max(0, Math.min(cells - 1, cx - cellX));
		if (known[at] == 0) {
			int x = cx * 4 + 2;
			int z = cz * 4 + 2;
			MapChunk chunk = chunks.chunk(x >> 4, z >> 4);
			known[at] = chunk == null ? UNKNOWN : 0xFF000000 | looks.biomeTint(chunk.biome(x & 15, z & 15), tint, x, z);
		}
		return known[at];
	}
}
