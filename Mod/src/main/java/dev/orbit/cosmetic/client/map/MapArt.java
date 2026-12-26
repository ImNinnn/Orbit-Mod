package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Theme;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The maps' small shapes (the round minimap's ring and sky, the arrow, the dots) as pictures made once for each size:
 * drawn in rows every frame they would cost more than the map itself.
 */
final class MapArt {
	/** The colour (ARGB) at a place of a picture. */
	private interface Painter {
		int at(double x, double y);
	}

	private static final int MOST = 48;
	private static final Map<String, Identifier> MADE = new LinkedHashMap<>(16, 0.75F, true);
	private static int names;

	private MapArt() {
	}

	/** Four samples a pixel, so edges are smooth. */
	private static Identifier get(String key, int size, Painter painter) {
		Identifier have = MADE.get(key + size);
		if (have != null) {
			return have;
		}
		OrbitImage image = OrbitImage.create(size, size);
		double[] offsets = {0.25, 0.75};
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				int a = 0, r = 0, g = 0, b = 0;
				for (double dy : offsets) {
					for (double dx : offsets) {
						int color = painter.at(x + dx, y + dy);
						int alpha = color >>> 24;
						a += alpha;
						r += (color >> 16 & 255) * alpha;
						g += (color >> 8 & 255) * alpha;
						b += (color & 255) * alpha;
					}
				}
				image.setPixel(x, y, a == 0 ? 0 : a / 4 << 24 | r / a << 16 | g / a << 8 | b / a);
			}
		}
		Identifier id = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "map_art/" + names++);
		OrbitTextures.register(id, "Orbit map shape", image);
		MADE.put(key + size, id);
		if (MADE.size() > MOST) {
			// (The one not used for longest.)
			var oldest = MADE.entrySet().iterator();
			OrbitTextures.release(oldest.next().getValue());
			oldest.remove();
		}
		return id;
	}

	/** The sky with its grid, round; {@code size} and the place in the screen's real pixels, as {@code gui} of them make one. */
	static void sky(OrbitGraphics graphics, String dimension, boolean cave, int size, int gui) {
		int kind = dimension.equals("minecraft:the_nether") ? 1 : dimension.equals("minecraft:the_end") ? 2 : cave ? 3 : 0;
		sky(graphics, kind, size, gui, 1);
		if (kind == 0) {
			// Night over the day, dawn and dusk over both: one picture each, however the time goes by.
			WorldMap.Sky sky = WorldMap.sky(dimension);
			sky(graphics, 4, size, gui, sky.night());
			sky(graphics, 5, size, gui, sky.glow() * MapView.GLOW);
		}
	}

	private static final int[][] SKIES = {{MapView.DAY_TOP, MapView.DAY_BOTTOM}, {0xFF330808, 0xFF330808}, {0xFF100C16, 0xFF100C16}, {MapView.CAVE_TOP, MapView.CAVE_BOTTOM},
		{MapView.NIGHT_TOP, MapView.NIGHT_BOTTOM}, {MapView.GLOW_TOP, MapView.GLOW_BOTTOM}};

	private static void sky(OrbitGraphics graphics, int kind, int size, int gui, float shown) {
		if (shown <= 0) {
			return;
		}
		double middle = size / 2.0;
		int grid = Theme.GRID_SIZE * gui;
		Identifier id = get("sky" + kind + "/" + gui, size, (x, y) -> {
			if (Math.hypot(x - middle, y - middle) > middle - 1) {
				return 0;
			}
			int color = Theme.mix(SKIES[kind][0], SKIES[kind][1], (float) (y / size));
			return x % grid < gui || y % grid < gui ? Theme.mix(color, 0xFFFFFFFF, kind == 0 || kind == 5 ? 0.12F : 0.05F) : color;
		});
		graphics.texture(id, -size / 2, -size / 2, 0, 0, size, size, size, size, Math.round(255 * shown) << 24 | 0xFFFFFF);
	}

	static void ring(OrbitGraphics graphics, int size, int gui, boolean frame) {
		double middle = size / 2.0;
		Identifier id = get("ring" + frame + "/" + gui, size, (x, y) -> {
			double in = middle - Math.hypot(x - middle, y - middle);
			return in < 0 || in > 3 * gui ? 0 : frame && in < gui ? 0xFF45454F : 0xFF141416;
		});
		graphics.image(id, -size / 2, -size / 2, size - size / 2, size - size / 2, 0, 1, 0, 1);
	}

	/** An arrow around the pose's middle, pointing up, 12 pixels tall. */
	static void arrow(OrbitGraphics graphics, int color) {
		Identifier id = get("arrow", 64, (x, y) -> {
			double px = Math.abs(x - 32) / 5;
			double py = (y - 32) / 5;
			return inArrow(px, py) ? 0xFFFFFFFF : near(px, py) ? 0xFF101014 : 0;
		});
		graphics.texture(id, -6, -6, 0, 0, 13, 13, 13, 13, color);
	}

	/** Pointing up from (0, -5), 7 wide at 4, with a notch up to 1.5 in its back ({@code x} is from the middle). */
	private static boolean inArrow(double x, double y) {
		return y >= -5 && x <= (y + 5) * 3.5 / 9 && y <= 1.5 + x * 2.5 / 3.5;
	}

	private static boolean near(double x, double y) {
		for (int side = 0; side < 12; side++) {
			double angle = Math.PI * side / 6;
			if (inArrow(Math.abs(x + Math.cos(angle) * 0.95), y + Math.sin(angle) * 0.95)) {
				return true;
			}
		}
		return false;
	}

	/** A dot with a dark edge around the pose's middle. */
	static void dot(OrbitGraphics graphics, int color, boolean large) {
		int size = large ? 11 : 7;
		Identifier id = get("dot", size, (x, y) -> x < 1 || y < 1 || x > size - 1 || y > size - 1 ? 0xE0101014 : 0xFFFFFFFF);
		graphics.texture(id, -size / 2, -size / 2, 0, 0, size, size, size, size, color);
	}
}
