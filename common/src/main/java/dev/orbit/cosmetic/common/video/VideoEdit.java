package dev.orbit.cosmetic.common.video;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * An edit of a video: the part kept (milliseconds), the rectangle kept (x, y, width, height in the turned picture;
 * null for all of it), quarter turns clockwise, and whether the sound goes.
 */
public record VideoEdit(long from, long to, int @Nullable [] crop, int turns, boolean mute) {
	/** The video filters of this edit, in the order they apply; empty for none. */
	public List<String> filters() {
		List<String> filters = new ArrayList<>();
		for (int i = 0; i < Math.floorMod(turns, 4); i++) {
			filters.add("transpose=1");
		}
		if (crop != null) {
			filters.add(String.format(Locale.ROOT, "crop=%d:%d:%d:%d", VideoFit.even(crop[2]), VideoFit.even(crop[3]), crop[0], crop[1]));
		} else if (!filters.isEmpty()) {
			// Turned pictures of an odd size.
			filters.add("crop=trunc(iw/2)*2:trunc(ih/2)*2");
		}
		return filters;
	}

	/** The options that read only the kept part of the file, to put before and after its {@code -i}. */
	public List<String> before() {
		return from > 0 ? List.of("-ss", seconds(from)) : List.of();
	}

	public List<String> after() {
		return List.of("-t", seconds(to - from));
	}

	public static String seconds(long millis) {
		return String.format(Locale.ROOT, "%.3f", millis / 1000.0);
	}
}
