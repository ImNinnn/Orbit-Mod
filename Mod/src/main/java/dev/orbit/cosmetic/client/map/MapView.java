package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.map.MapStyle;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * A window onto the map: which block is in its middle and how large blocks are, and drawing it. Shared by the world
 * map and the minimap.
 */
final class MapView {
	/** Real pixels a block, so the map is as sharp as the screen whatever the GUI's scale is. */
	static final double SMALLEST = 1 / 32.0;
	static final double LARGEST = 48;
	private static final Identifier END_SKY = Identifier.withDefaultNamespace("textures/environment/end_sky.png");

	/** The block in the middle. */
	double x;
	double z;
	/** Real pixels a block. */
	double scale = 4;
	/** How strongly what no light reaches is darkened (see {@link WorldMap#shade}). */
	float shade;
	/** Where it is on the screen (GUI pixels). */
	int left;
	int top;
	int width;
	int height;

	void place(int left, int top, int width, int height) {
		this.left = left;
		this.top = top;
		this.width = width;
		this.height = height;
	}

	/** GUI pixels a block. */
	double unit() {
		return scale / Minecraft.getInstance().getWindow().getGuiScale();
	}

	double screenX(double blockX) {
		return left + width / 2.0 + (blockX - x) * unit();
	}

	double screenY(double blockZ) {
		return top + height / 2.0 + (blockZ - z) * unit();
	}

	double blockX(double screenX) {
		return x + (screenX - left - width / 2.0) / unit();
	}

	double blockZ(double screenY) {
		return z + (screenY - top - height / 2.0) / unit();
	}

	static final int DAY_TOP = 0xFF78A7FF;
	static final int DAY_BOTTOM = 0xFFC0D8FF;
	static final int NIGHT_TOP = 0xFF05070F;
	static final int NIGHT_BOTTOM = 0xFF151D38;
	static final int GLOW_TOP = 0xFF51508F;
	static final int GLOW_BOTTOM = 0xFFF0935A;
	/** How much of the sky dawn and dusk take at their brightest. */
	static final float GLOW = 0.8F;
	static final int CAVE_TOP = 0xFF0E0F13;
	static final int CAVE_BOTTOM = 0xFF1B1D24;

	/** The sky where nothing is known (dark in a cave), with Orbit's grid over it, as behind the main menu's lobby. */
	static void sky(OrbitGraphics graphics, String dimension, boolean cave, int x0, int y0, int x1, int y1) {
		if (dimension.equals("minecraft:the_end")) {
			int tile = 128;
			graphics.enableScissor(x0, y0, x1, y1);
			for (int x = x0; x < x1; x += tile) {
				for (int y = y0; y < y1; y += tile) {
					graphics.texture(END_SKY, x, y, 0, 0, tile, tile, tile, tile, 0xFF282828);
				}
			}
			graphics.disableScissor();
		} else if (dimension.equals("minecraft:the_nether")) {
			graphics.fill(x0, y0, x1, y1, 0xFF330808);
		} else {
			WorldMap.Sky sky = WorldMap.sky(dimension);
			graphics.fillGradient(x0, y0, x1, y1, cave ? CAVE_TOP : at(sky, DAY_TOP, NIGHT_TOP, GLOW_TOP), cave ? CAVE_BOTTOM : at(sky, DAY_BOTTOM, NIGHT_BOTTOM, GLOW_BOTTOM));
		}
		Theme.grid(graphics, x0, y0, x1, y1, OrbitClient.get().config().gridStyle);
	}

	private static int at(WorldMap.Sky sky, int day, int night, int glow) {
		return Theme.mix(Theme.mix(day, night, sky.night()), glow, sky.glow() * GLOW);
	}

	/** Draws the map inside its place. */
	void draw(OrbitGraphics graphics, java.util.List<MapLayer> layers, MapStyle style) {
		graphics.enableScissor(left, top, left + width, top + height);
		for (MapLayer layer : layers) {
			tiles(graphics, layer, style, width / 2.0 / unit(), height / 2.0 / unit(), 0);
		}
		graphics.disableScissor();
	}

	/** The tiles reaching this many blocks from the middle, with nothing cut off; {@code turned} clockwise (degrees). */
	void tiles(OrbitGraphics graphics, MapLayer layer, MapStyle style, double reachX, double reachZ, float turned) {
		int level = MapTiles.level(scale, style);
		FarMap.looking(layer, level, x, z, reachX, reachZ);
		int blocks = MapTiles.BLOCKS[level];
		// Whole blocks from a near one: the numbers stay small, so far from the world's middle nothing trembles.
		int baseX = (int) Math.floor(x);
		int baseZ = (int) Math.floor(z);
		graphics.push();
		// Upright, every tile's edge is on a whole pixel of the screen. Where one falls halfway between two (at half a
		// pixel a block, on every other block), the row or column there would be the tile's opposite edge.
		boolean upright = turned == 0;
		if (upright) {
			double gui = Minecraft.getInstance().getWindow().getGuiScale();
			graphics.translate((float) (Math.round((left + width / 2.0) * gui) / gui), (float) (Math.round((top + height / 2.0) * gui) / gui));
			graphics.scale((float) (1 / gui), (float) (1 / gui));
		} else {
			graphics.translate(left + width / 2F, top + height / 2F);
			graphics.rotate(turned);
			graphics.scale((float) unit(), (float) unit());
			graphics.translate((float) (baseX - x), (float) (baseZ - z));
		}
		int x1 = Math.floorDiv((int) Math.ceil(x + reachX), blocks);
		int z1 = Math.floorDiv((int) Math.ceil(z + reachZ), blocks);
		for (int tz = Math.floorDiv((int) Math.floor(z - reachZ), blocks); tz <= z1; tz++) {
			int pz0 = upright ? pixel(tz, blocks, z) : tz * blocks - baseZ;
			int pz1 = upright ? pixel(tz + 1, blocks, z) : pz0 + blocks;
			for (int tx = Math.floorDiv((int) Math.floor(x - reachX), blocks); tx <= x1; tx++) {
				int px0 = upright ? pixel(tx, blocks, x) : tx * blocks - baseX;
				int px1 = upright ? pixel(tx + 1, blocks, x) : px0 + blocks;
				MapTiles.Tile tile = MapTiles.get(layer, style, level, tx, tz);
				if (!shaded(layer, level, tx, tz) || !tile.known() || layer.far && tile.texture() == null) {
					coarser(graphics, layer, style, level, tx, tz, px0, pz0, px1, pz1, 0xFFFFFFFF);
				} else if (tile.texture() != null) {
					graphics.image(tile.texture(), px0, pz0, px1, pz1, INSIDE, 1 - INSIDE, INSIDE, 1 - INSIDE);
				}
			}
		}
		if (shade > 0) {
			int dark = Math.max(level, MapTiles.PLAIN);
			int wide = MapTiles.BLOCKS[dark];
			for (int tz = Math.floorDiv((int) Math.floor(z - reachZ), wide); tz <= Math.floorDiv((int) Math.ceil(z + reachZ), wide); tz++) {
				int pz0 = upright ? pixel(tz, wide, z) : tz * wide - baseZ;
				int pz1 = upright ? pixel(tz + 1, wide, z) : pz0 + wide;
				for (int tx = Math.floorDiv((int) Math.floor(x - reachX), wide); tx <= Math.floorDiv((int) Math.ceil(x + reachX), wide); tx++) {
					int px0 = upright ? pixel(tx, wide, x) : tx * wide - baseX;
					int px1 = upright ? pixel(tx + 1, wide, x) : px0 + wide;
					MapTiles.Tile tile = MapTiles.get(layer, null, dark, tx, tz);
					if (!tile.known() || layer.far && tile.texture() == null) {
						coarser(graphics, layer, null, dark, tx, tz, px0, pz0, px1, pz1, shadeColor(1));
					} else if (tile.texture() != null) {
						graphics.texture(tile.texture(), px0, pz0, 0, 0, px1 - px0, pz1 - pz0, px1 - px0, pz1 - pz0, shadeColor(1));
					}
				}
			}
		}
		if (outlined(layer)) {
			for (int tz = Math.floorDiv((int) Math.floor(z - reachZ), blocks); tz <= z1; tz++) {
				int pz0 = upright ? pixel(tz, blocks, z) : tz * blocks - baseZ;
				int pz1 = upright ? pixel(tz + 1, blocks, z) : pz0 + blocks;
				for (int tx = Math.floorDiv((int) Math.floor(x - reachX), blocks); tx <= x1; tx++) {
					int px0 = upright ? pixel(tx, blocks, x) : tx * blocks - baseX;
					int px1 = upright ? pixel(tx + 1, blocks, x) : px0 + blocks;
					Identifier outline = MapTiles.outline(layer, level, tx, tz, scale).texture();
					if (outline != null) {
						graphics.image(outline, px0, pz0, px1, pz1, INSIDE, 1 - INSIDE, INSIDE, 1 - INSIDE);
					}
				}
			}
		}
		graphics.pop();
	}

	/** Whether what was seen has an outline, apart from what is only known from afar. */
	private static boolean outlined(MapLayer layer) {
		return layer.beneath != null && FarMap.on();
	}

	/** Turned, a tile's outermost pixels are looked up this far inside it: on its very edge they would be the opposite one's. */
	private static final float INSIDE = 1 / 4096F;

	/** Where a tile begins, in whole pixels of the screen from the middle. */
	private int pixel(int tile, int blocks, double middle) {
		return (int) Math.round(((double) tile * blocks - middle) * scale);
	}

	/** What the darkness is tinted with: nothing but how strong it is, {@code shown} of it. */
	private int shadeColor(float shown) {
		return Math.round(255 * shade * shown) << 24 | 0xFFFFFF;
	}

	/** Whether how dark a tile is is known, if that matters now: it is not shown before, bright for a moment. */
	private boolean shaded(MapLayer layer, int level, int tx, int tz) {
		if (shade <= 0) {
			return true;
		}
		int dark = Math.max(level, MapTiles.PLAIN);
		int times = MapTiles.BLOCKS[dark] / MapTiles.BLOCKS[level];
		return MapTiles.get(layer, null, dark, Math.floorDiv(tx, times), Math.floorDiv(tz, times)).known();
	}

	/**
	 * A round piece of it: the tiles cut into strips along the map's own rows, which the ring drawn over the edge
	 * hides (clipping each strip on the screen instead costs a draw for every one).
	 */
	void disc(OrbitGraphics graphics, MapLayer layer, MapStyle style, float turned) {
		int level = MapTiles.level(scale, style);
		FarMap.looking(layer, level, x, z, width / 2.0 / unit(), height / 2.0 / unit());
		disc(graphics, layer, style, level, turned, 0xFFFFFFFF, false);
		if (shade > 0) {
			disc(graphics, layer, null, Math.max(level, MapTiles.PLAIN), turned, shadeColor(1), false);
		}
		if (outlined(layer)) {
			disc(graphics, layer, null, level, turned, 0xFFFFFFFF, true);
		}
	}

	private void disc(OrbitGraphics graphics, MapLayer layer, @Nullable MapStyle style, int level, float turned, int color, boolean outline) {
		int blocks = MapTiles.BLOCKS[level];
		double gui = Minecraft.getInstance().getWindow().getGuiScale();
		// In real pixels from the middle.
		int radius = (int) Math.floor(width / 2.0 * gui) - 1;
		int step = Math.max(2, (int) Math.round(gui * 1.5));
		int square = (int) (radius * Math.sqrt(0.5));
		graphics.push();
		graphics.translate((float) (Math.round((left + width / 2.0) * gui) / gui), (float) (Math.round((top + height / 2.0) * gui) / gui));
		graphics.rotate(turned);
		graphics.scale((float) (1 / gui), (float) (1 / gui));
		double reach = radius / scale;
		int tx1 = (int) Math.floor((x + reach) / blocks);
		int tz1 = (int) Math.floor((z + reach) / blocks);
		for (int tz = (int) Math.floor((z - reach) / blocks); tz <= tz1; tz++) {
			int py0 = pixel(tz, blocks, z);
			int py1 = pixel(tz + 1, blocks, z);
			for (int tx = (int) Math.floor((x - reach) / blocks); tx <= tx1; tx++) {
				MapTiles.Tile tile = outline ? MapTiles.outline(layer, level, tx, tz, scale) : MapTiles.get(layer, style, level, tx, tz);
				if (tile.texture() == null || style != null && !shaded(layer, level, tx, tz)) {
					continue;
				}
				int px0 = pixel(tx, blocks, x);
				int px1 = pixel(tx + 1, blocks, x);
				// The square inside the circle whole, and the four caps around it in strips.
				cut(graphics, tile.texture(), px0, py0, px1, py1, -square, -square, square, square, color);
				for (int from = square; from < radius; from += step) {
					int far = Math.min(radius, from + step);
					int half = (int) Math.sqrt((double) radius * radius - (double) far * far);
					cut(graphics, tile.texture(), px0, py0, px1, py1, -half, -far, half, -from, color);
					cut(graphics, tile.texture(), px0, py0, px1, py1, -half, from, half, far, color);
					cut(graphics, tile.texture(), px0, py0, px1, py1, -far, -half, -from, half, color);
					cut(graphics, tile.texture(), px0, py0, px1, py1, from, -half, far, half, color);
				}
			}
		}
		graphics.pop();
	}

	/** How much of the map shows at a place from the middle (GUI pixels), 0 to 1. */
	interface Shown {
		float at(double x, double y);
	}

	/** Whether the middle is painted. */
	boolean ready(java.util.List<MapLayer> layers, MapStyle style) {
		int level = MapTiles.level(scale, style);
		int tx = Math.floorDiv((int) Math.floor(x), MapTiles.BLOCKS[level]);
		int tz = Math.floorDiv((int) Math.floor(z), MapTiles.BLOCKS[level]);
		boolean ready = true;
		for (MapLayer layer : layers) {
			// (What is known from afar comes when it comes.)
			ready &= layer.far || shaded(layer, level, tx, tz) & MapTiles.get(layer, style, level, tx, tz).known();
		}
		return ready;
	}

	/** The map as it opens: in small squares, each as see-through as its distance from the middle says. */
	void opening(OrbitGraphics graphics, java.util.List<MapLayer> layers, MapStyle style, Shown shown) {
		int level = MapTiles.level(scale, style);
		for (MapLayer layer : layers) {
			opening(graphics, layer, style, level, shown, false);
			if (shade > 0) {
				opening(graphics, layer, null, Math.max(level, MapTiles.PLAIN), (x, y) -> shade * shown.at(x, y), false);
			}
			if (outlined(layer)) {
				opening(graphics, layer, null, level, shown, true);
			}
		}
	}

	private void opening(OrbitGraphics graphics, MapLayer layer, @Nullable MapStyle style, int level, Shown shown, boolean outline) {
		int blocks = MapTiles.BLOCKS[level];
		double gui = Minecraft.getInstance().getWindow().getGuiScale();
		// In real pixels from the middle.
		int halfW = (int) Math.ceil(width / 2.0 * gui);
		int halfH = (int) Math.ceil(height / 2.0 * gui);
		int square = Math.max(8, (int) Math.sqrt(4.0 * halfW * halfH / 1600));
		graphics.push();
		graphics.translate((float) (Math.round((left + width / 2.0) * gui) / gui), (float) (Math.round((top + height / 2.0) * gui) / gui));
		graphics.scale((float) (1 / gui), (float) (1 / gui));
		for (int tz = (int) Math.floor((z - halfH / scale) / blocks); tz <= (int) Math.floor((z + halfH / scale) / blocks); tz++) {
			int py0 = pixel(tz, blocks, z);
			int py1 = pixel(tz + 1, blocks, z);
			for (int tx = (int) Math.floor((x - halfW / scale) / blocks); tx <= (int) Math.floor((x + halfW / scale) / blocks); tx++) {
				Identifier texture = (outline ? MapTiles.outline(layer, level, tx, tz, scale) : MapTiles.get(layer, style, level, tx, tz)).texture();
				if (texture == null || style != null && !shaded(layer, level, tx, tz)) {
					continue;
				}
				int px0 = pixel(tx, blocks, x);
				int px1 = pixel(tx + 1, blocks, x);
				for (int sy = Math.floorDiv(Math.max(py0, -halfH), square); sy * square < Math.min(py1, halfH); sy++) {
					for (int sx = Math.floorDiv(Math.max(px0, -halfW), square); sx * square < Math.min(px1, halfW); sx++) {
						int alpha = Math.round(255 * shown.at((sx + 0.5) * square / gui, (sy + 0.5) * square / gui));
						int x0 = Math.max(px0, sx * square);
						int y0 = Math.max(py0, sy * square);
						int x1 = Math.min(px1, (sx + 1) * square);
						int y1 = Math.min(py1, (sy + 1) * square);
						if (alpha > 0 && x0 < x1 && y0 < y1) {
							graphics.texture(texture, x0, y0, x0 - px0, y0 - py0, x1 - x0, y1 - y0, px1 - px0, py1 - py0, alpha << 24 | 0xFFFFFF);
						}
					}
				}
			}
		}
		graphics.pop();
	}

	/** The part of a tile (drawn from (px0, py0) to (px1, py1)) inside a rectangle. */
	private static void cut(OrbitGraphics graphics, Identifier texture, int px0, int py0, int px1, int py1, int x0, int y0, int x1, int y1, int color) {
		x0 = Math.max(x0, px0);
		y0 = Math.max(y0, py0);
		x1 = Math.min(x1, px1);
		y1 = Math.min(y1, py1);
		if (x0 < x1 && y0 < y1 && color != 0xFFFFFFFF) {
			graphics.texture(texture, x0, y0, x0 - px0, y0 - py0, x1 - x0, y1 - y0, px1 - px0, py1 - py0, color);
		} else if (x0 < x1 && y0 < y1) {
			float w = px1 - px0;
			float h = py1 - py0;
			graphics.image(texture, x0, y0, x1, y1, (x0 - px0) / w, (x1 - px0) / w, (y0 - py0) / h, (y1 - py0) / h);
		}
	}

	/**
	 * Until a tile is painted: its part of a larger one that is. From afar the larger ones come first, so they are asked
	 * for (and shown once their darkness is there too).
	 */
	private void coarser(OrbitGraphics graphics, MapLayer layer, @Nullable MapStyle style, int level, int tx, int tz, int px0, int pz0, int px1, int pz1, int color) {
		int blocks = MapTiles.BLOCKS[level];
		for (int up = level + 1; up < MapTiles.BLOCKS.length; up++) {
			int times = MapTiles.BLOCKS[up] / blocks;
			int ux = Math.floorDiv(tx, times);
			int uz = Math.floorDiv(tz, times);
			boolean ask = FarMap.paints(layer, up);
			MapTiles.Tile tile = ask ? MapTiles.get(layer, style, up, ux, uz) : MapTiles.peek(layer, style, up, ux, uz);
			if (ask && (tile.known() && tile.texture() == null || style != null && !shaded(layer, up, ux, uz))) {
				return;
			}
			if (tile != null && tile.texture() != null) {
				int w = px1 - px0;
				int h = pz1 - pz0;
				graphics.texture(tile.texture(), px0, pz0, Math.floorMod(tx, times) * w, Math.floorMod(tz, times) * h, w, h, times * w, times * h, color);
				return;
			}
		}
	}

	/** An arrow pointing where a player looks ({@code yaw} as the game has it: 0 is south). */
	static void arrow(OrbitGraphics graphics, double x, double y, float yaw, int color) {
		graphics.push();
		graphics.translate((float) x, (float) y);
		graphics.rotate(yaw + 180);
		MapArt.arrow(graphics, color);
		graphics.pop();
	}

	/** The compass rose: four points, north in red, with the letters around, {@code turned} clockwise. */
	static void rose(OrbitGraphics graphics, net.minecraft.client.gui.Font font, int x, int y, float turned) {
		int reach = 15;
		for (int side = 3; side >= 0; side--) {
			graphics.push();
			graphics.translate(x, y);
			graphics.rotate(turned + side * 90);
			graphics.scale(0.5F, 0.5F);
			for (int row = 0; row < reach * 2; row++) {
				int half = row < reach * 2 - 8 ? 1 + row * 7 / (reach * 2 - 8) : (reach * 2 - row);
				int light = side == 0 ? 0xFFFF4A4A : 0xFFF2F2F5;
				int dark = side == 0 ? 0xFFB81B1B : 0xFF9A9AA6;
				graphics.fill(-half - 1, row - reach * 2, half + 1, row - reach * 2 + 1, 0xFF101014);
				graphics.fill(-half, row - reach * 2, 0, row - reach * 2 + 1, light);
				graphics.fill(0, row - reach * 2, half, row - reach * 2 + 1, dark);
			}
			graphics.pop();
		}
		String[] letters = {"N", "E", "S", "W"};
		for (int side = 0; side < 4; side++) {
			double angle = Math.toRadians(turned + side * 90);
			int cx = (int) Math.round(x + Math.sin(angle) * (reach + 7));
			int cy = (int) Math.round(y - Math.cos(angle) * (reach + 7));
			graphics.text(font, letters[side], cx - font.width(letters[side]) / 2, cy - 4, side == 0 ? 0xFFFF6A6A : 0xFFFFFFFF, true);
		}
	}
}
