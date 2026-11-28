package dev.orbit.cosmetic.common.video;

import org.jspecify.annotations.Nullable;

/**
 * Making a video fit a file size: the bit rate its length leaves room for, and the size and frame rate that still
 * look decent at that rate.
 */
public record VideoFit(int width, int height, int fps, int videoKbps, int audioKbps) {
	/** The heights tried, largest first. */
	private static final int[] HEIGHTS = {1080, 720, 540, 480, 360};
	/** Bits per pixel and frame that still look decent for Minecraft's moving picture. */
	private static final double DECENT = 0.045;
	/** Part of the size kept for the container, and for encoders that overshoot. */
	private static final double ROOM = 0.93;

	/** How to compress a video to at most {@code maxBytes}; null when it is too long to look decent. */
	public static @Nullable VideoFit plan(VideoInfo video, long maxBytes) {
		double seconds = video.millis() / 1000.0;
		if (seconds <= 0) {
			return null;
		}
		int audio = video.sound() ? 96 : 0;
		int kbps = (int) (maxBytes * 8 * ROOM / 1000 / seconds) - audio;
		int rate = (int) Math.round(Math.min(60, video.fps()));
		int[] rates = rate > 30 ? new int[] {rate, 30} : new int[] {rate};
		for (int tried : HEIGHTS) {
			int height = even(Math.min(tried, video.height()));
			int width = even((int) Math.round(video.width() * (height / (double) video.height())));
			for (int fps : rates) {
				if (kbps * 1000.0 >= DECENT * width * height * fps) {
					// No more than the picture needs.
					int enough = (int) (0.25 * width * height * fps / 1000);
					return new VideoFit(width, height, fps, Math.min(kbps, enough), audio);
				}
			}
		}
		return null;
	}

	/** The longest part of such a video that could still be compressed to {@code maxBytes}, in milliseconds. */
	public static long longest(VideoInfo video, long maxBytes) {
		long low = 0;
		long high = video.millis();
		if (plan(video, maxBytes) != null) {
			return high;
		}
		while (high - low > 500) {
			long middle = (low + high) / 2;
			if (middle > 0 && plan(new VideoInfo(video.width(), video.height(), middle, video.fps(), video.sound()), maxBytes) != null) {
				low = middle;
			} else {
				high = middle;
			}
		}
		return low;
	}

	/** Encoders want even sizes. */
	public static int even(int size) {
		return Math.max(2, size - size % 2);
	}
}
