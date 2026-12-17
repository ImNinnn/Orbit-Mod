package dev.orbit.cosmetic.client.render;

import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.common.util.Clamp;

/** Which pixels of a texture can be seen, kept after its image was uploaded (one bit a pixel). */
record AlphaMask(int width, int height, long[] bits) {
	/** @param least the lowest alpha (1-255) that counts as visible */
	static AlphaMask of(OrbitImage image, int least) {
		long[] bits = new long[(image.width() * image.height() + 63) / 64];
		for (int y = 0; y < image.height(); y++) {
			for (int x = 0; x < image.width(); x++) {
				if (image.pixel(x, y) >>> 24 >= least) {
					int i = y * image.width() + x;
					bits[i >> 6] |= 1L << (i & 63);
				}
			}
		}
		return new AlphaMask(image.width(), image.height(), bits);
	}

	/** Whether the pixel at these texture coordinates (0 to 1) can be seen. */
	boolean visible(float u, float v) {
		int x = Clamp.clamp((int) Math.floor(u * width), 0, width - 1);
		int y = Clamp.clamp((int) Math.floor(v * height), 0, height - 1);
		int i = y * width + x;
		return (bits[i >> 6] & 1L << (i & 63)) != 0;
	}
}
