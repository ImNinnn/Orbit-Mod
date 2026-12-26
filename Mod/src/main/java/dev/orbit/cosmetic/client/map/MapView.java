package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.map.MapStyle;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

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

	/** The sky where nothing is known, with Orbit's grid over it, as behind the main menu's lobby. */
	static void sky(OrbitGraphics graphics, String dimension, int x0, int y0, int x1, int y1) {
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
			graphics.fillGradient(x0, y0, x1, y1, 0xFF78A7FF, 0xFFC0D8FF);
		}
		Theme.grid(graphics, x0, y0, x1, y1, OrbitClient.get().config().gridStyle);
	}

	/** Draws the map inside its place. */
	void draw(OrbitGraphics graphics, java.util.List<MapLayer> layers, MapStyle style) {
		graphics.enableScissor(left, top, left + width, top + height);
		for (MapLayer layer : layers) {
			tiles(graphics, layer, style, width / 2.0 / unit(), height / 2.0 / unit());
		}
		graphics.disableScissor();
	}

	/** The tiles reaching this many blocks from the middle, with nothing cut off. */
	void tiles(OrbitGraphics graphics, MapLayer layer, MapStyle style, double reachX, double reachZ) {
		int level = MapTiles.level(scale, style);
		int blocks = MapTiles.BLOCKS[level];
		// Whole blocks from a near one: the numbers stay small, so far from the world's middle nothing trembles.
		int baseX = (int) Math.floor(x);
		int baseZ = (int) Math.floor(z);
		float unit = (float) unit();
		graphics.push();
		// On whole pixels of the screen: halfway between two, the tiles' edges would show the row past them.
		double gui = Minecraft.getInstance().getWindow().getGuiScale();
		graphics.translate((float) (Math.round((left + width / 2.0) * gui + (baseX - x) * scale) / gui), (float) (Math.round((top + height / 2.0) * gui + (baseZ - z) * scale) / gui));
		graphics.scale(unit, unit);
		int x1 = Math.floorDiv((int) Math.ceil(x + reachX), blocks);
		int z1 = Math.floorDiv((int) Math.ceil(z + reachZ), blocks);
		for (int tz = Math.floorDiv((int) Math.floor(z - reachZ), blocks); tz <= z1; tz++) {
			for (int tx = Math.floorDiv((int) Math.floor(x - reachX), blocks); tx <= x1; tx++) {
				MapTiles.Tile tile = MapTiles.get(layer, style, level, tx, tz);
				int px = tx * blocks - baseX;
				int pz = tz * blocks - baseZ;
				if (tile.texture() != null) {
					graphics.image(tile.texture(), px, pz, px + blocks, pz + blocks, 0, 1, 0, 1);
				} else if (!tile.known()) {
					coarser(graphics, layer, style, level, tx, tz, px, pz);
				}
			}
		}
		graphics.pop();
	}

	/** Until a tile is painted: its part of a larger one that is. */
	private static void coarser(OrbitGraphics graphics, MapLayer layer, MapStyle style, int level, int tx, int tz, int px, int pz) {
		int blocks = MapTiles.BLOCKS[level];
		for (int up = level + 1; up < MapTiles.BLOCKS.length; up++) {
			int wide = MapTiles.BLOCKS[up];
			int times = wide / blocks;
			MapTiles.Tile tile = MapTiles.peek(layer, style, up, Math.floorDiv(tx, times), Math.floorDiv(tz, times));
			if (tile != null && tile.texture() != null) {
				float u = Math.floorMod(tx, times) / (float) times;
				float v = Math.floorMod(tz, times) / (float) times;
				graphics.image(tile.texture(), px, pz, px + blocks, pz + blocks, u, u + 1F / times, v, v + 1F / times);
				return;
			}
		}
	}

	/** An arrow pointing where a player looks ({@code yaw} as the game has it: 0 is south). */
	static void arrow(OrbitGraphics graphics, double x, double y, float yaw, int color) {
		graphics.push();
		graphics.translate((float) x, (float) y);
		graphics.rotate(yaw + 180);
		graphics.scale(0.5F, 0.5F);
		for (int pass = 0; pass < 2; pass++) {
			int around = pass == 0 ? 2 : 0;
			int fill = pass == 0 ? 0xFF101014 : color;
			for (int row = -9; row < 9; row++) {
				int half = (row + 10) * 7 / 18;
				// The notch at its back.
				int gap = row > 4 ? (row - 4) * 7 / 5 : 0;
				if (gap == 0 || pass == 0 && gap <= half) {
					graphics.fill(-half - around, row - around, half + around, row + 1 + around / 2, fill);
				} else if (gap < half) {
					graphics.fill(-half, row, -gap, row + 1, fill);
					graphics.fill(gap, row, half, row + 1, fill);
				}
			}
		}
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
