package dev.orbit.cosmetic.common.video;

import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What a video file is: its size in pixels (as shown, turned if it says so), length, frame rate, and whether it has sound. */
public record VideoInfo(int width, int height, long millis, double fps, boolean sound) {
	private static final Pattern DURATION = Pattern.compile("Duration: (\\d+):(\\d+):(\\d+)\\.(\\d+)");
	private static final Pattern VIDEO = Pattern.compile("Stream #\\S+.*Video: .*?[ ,](\\d{2,5})x(\\d{2,5})[ ,\\[].*");
	private static final Pattern FPS = Pattern.compile("([\\d.]+) fps");
	private static final Pattern ROTATION = Pattern.compile("rotation of (-?[\\d.]+) degrees");

	/** Read from what {@code ffmpeg -i file} prints (ffprobe is not always installed with it); null when it is no video. */
	public static @Nullable VideoInfo parse(String printed) {
		Matcher duration = DURATION.matcher(printed);
		if (!duration.find()) {
			return null;
		}
		long millis = (Long.parseLong(duration.group(1)) * 3600 + Long.parseLong(duration.group(2)) * 60 + Long.parseLong(duration.group(3))) * 1000
			+ Math.round(Double.parseDouble("0." + duration.group(4)) * 1000);
		int width = 0;
		int height = 0;
		double fps = 30;
		boolean sound = false;
		for (String line : printed.split("\\R")) {
			String text = line.strip();
			if (width == 0) {
				Matcher video = VIDEO.matcher(text);
				if (video.matches()) {
					width = Integer.parseInt(video.group(1));
					height = Integer.parseInt(video.group(2));
					Matcher rate = FPS.matcher(text);
					if (rate.find()) {
						fps = Double.parseDouble(rate.group(1));
					}
				}
			}
			sound |= text.startsWith("Stream #") && text.contains("Audio: ");
		}
		if (width == 0 || millis <= 0) {
			return null;
		}
		Matcher rotation = ROTATION.matcher(printed);
		if (rotation.find() && Math.abs(Math.round(Double.parseDouble(rotation.group(1)))) % 180 == 90) {
			return new VideoInfo(height, width, millis, fps, sound);
		}
		return new VideoInfo(width, height, millis, fps, sound);
	}

	/** A length as players read it: 0:07, 12:34, 1:02:03. */
	public static String clock(long millis) {
		long seconds = Math.max(0, millis) / 1000;
		return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
			: String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
	}
}
