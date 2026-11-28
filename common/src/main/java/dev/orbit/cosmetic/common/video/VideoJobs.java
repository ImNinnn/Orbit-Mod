package dev.orbit.cosmetic.common.video;

import org.jspecify.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;

/**
 * Work on finished videos: saving an edit, compressing to a size, a still picture. Each writes to a temporary file
 * beside its target and moves it there once complete, so nothing half-written is ever left under a real name. Blocks:
 * run off the game thread.
 */
public final class VideoJobs {
	/** The work was cancelled. */
	public static final class CancelledException extends IOException {
		CancelledException() {
			super("cancelled");
		}
	}

	private VideoJobs() {
	}

	/** Saves an edit of {@code source} as {@code target} (which may be the source itself). */
	public static void edit(Ffmpeg ffmpeg, boolean graphicsCard, Path source, VideoInfo info, VideoEdit edit, Path target, DoubleConsumer progress, BooleanSupplier cancelled)
		throws IOException {
		VideoEncoder encoder = ffmpeg.encoder(graphicsCard);
		List<String> arguments = new ArrayList<>(encoder.before());
		arguments.addAll(Ffmpeg.INPUT);
		arguments.addAll(edit.before());
		arguments.addAll(List.of("-i", source.toString()));
		arguments.addAll(edit.after());
		List<String> filters = edit.filters();
		arguments.addAll(List.of("-vf", encoder.filter(filters.isEmpty() ? "null" : String.join(",", filters))));
		arguments.addAll(encoder.quality(20, info.width(), info.height(), (int) Math.round(info.fps())));
		arguments.addAll(edit.mute() || !info.sound() ? List.of("-an") : List.of("-c:a", "aac", "-b:a", "160k"));
		write(ffmpeg, arguments, edit.to() - edit.from(), target, progress, cancelled);
	}

	/** Compresses {@code source} to at most {@code maxBytes} as {@code target}. */
	public static void compress(Ffmpeg ffmpeg, boolean graphicsCard, Path source, VideoInfo info, VideoFit fit, long maxBytes, Path target, DoubleConsumer progress,
		BooleanSupplier cancelled) throws IOException {
		// The processor's encoder makes the most of a small size; the graphics card's only when it is the only one.
		VideoEncoder encoder;
		try {
			encoder = ffmpeg.encoder(false);
		} catch (IOException e) {
			encoder = ffmpeg.encoder(graphicsCard);
		}
		int kbps = fit.videoKbps();
		for (int attempt = 0; attempt < 4; attempt++) {
			List<String> arguments = new ArrayList<>(encoder.before());
			arguments.addAll(Ffmpeg.INPUT);
			arguments.addAll(List.of("-i", source.toString(), "-vf", encoder.filter("scale=" + fit.width() + ":" + fit.height() + ":flags=bicubic"), "-r", Integer.toString(fit.fps())));
			arguments.addAll(encoder.bitrate(kbps));
			arguments.addAll(fit.audioKbps() > 0 ? List.of("-c:a", "aac", "-b:a", fit.audioKbps() + "k") : List.of("-an"));
			write(ffmpeg, arguments, info.millis(), target, progress, cancelled);
			long size = Files.size(target);
			if (size <= maxBytes) {
				return;
			}
			// Encoders may go over on short videos: again with less.
			kbps = Math.max(100, (int) (kbps * (maxBytes / (double) size) * 0.93));
		}
		Files.deleteIfExists(target);
		throw new IOException("The video could not be made small enough");
	}

	/** A still picture of a video as a PNG no larger than {@code maxSize}, at a time (milliseconds). */
	public static byte[] still(Ffmpeg ffmpeg, Path video, long millis, int maxSize) throws IOException {
		Path picture = Files.createTempFile("orbit-still", ".png");
		try {
			List<String> arguments = new ArrayList<>(Ffmpeg.INPUT);
			arguments.addAll(List.of("-ss", VideoEdit.seconds(millis), "-i", video.toString(), "-frames:v", "1", "-an", "-vf",
				"scale='min(" + maxSize + ",iw)':'min(" + maxSize + ",ih)':force_original_aspect_ratio=decrease", "-f", "image2", "-update", "1", "-c:v", "png", "-y",
				picture.toString()));
			ffmpeg.runOrThrow(arguments, 20);
			return Files.readAllBytes(picture);
		} finally {
			Files.deleteIfExists(picture);
		}
	}

	/** A small JPEG of a video's beginning, sent with it. */
	public static byte[] poster(Ffmpeg ffmpeg, Path video) throws IOException {
		Path picture = Files.createTempFile("orbit-poster", ".jpg");
		try {
			List<String> arguments = new ArrayList<>(Ffmpeg.INPUT);
			arguments.addAll(List.of("-i", video.toString(), "-frames:v", "1", "-an", "-vf", "scale=320:320:force_original_aspect_ratio=decrease,format=yuvj420p", "-f", "image2", "-update",
				"1", "-c:v", "mjpeg", "-q:v", "8", "-y", picture.toString()));
			ffmpeg.runOrThrow(arguments, 20);
			return Files.readAllBytes(picture);
		} finally {
			Files.deleteIfExists(picture);
		}
	}

	/** Whether a file's bytes are an MP4's. */
	public static boolean isMp4(byte[] bytes) {
		return bytes.length > 12 && bytes[4] == 'f' && bytes[5] == 't' && bytes[6] == 'y' && bytes[7] == 'p';
	}

	/**
	 * Joins a recording's picture and its sound (raw 48 kHz stereo, null for none) into an MP4 that starts playing
	 * before it is all read. The picture is not encoded again.
	 */
	public static void join(Ffmpeg ffmpeg, Path picture, @Nullable Path sound, long millis, Path target, DoubleConsumer progress) throws IOException {
		List<String> arguments = new ArrayList<>(List.of("-i", picture.toString()));
		if (sound != null) {
			arguments.addAll(List.of("-f", "s16le", "-ar", Integer.toString(SoundMixer.RATE), "-ac", "2", "-i", sound.toString(), "-map", "0:v:0", "-map", "1:a:0", "-c:a", "aac",
				"-b:a", "160k"));
		}
		arguments.addAll(List.of("-c:v", "copy"));
		write(ffmpeg, arguments, millis, target, progress, () -> false);
	}

	private static void write(Ffmpeg ffmpeg, List<String> arguments, long millis, Path target, DoubleConsumer progress, BooleanSupplier cancelled) throws IOException {
		Path part = target.resolveSibling("." + target.getFileName() + ".part");
		Path log = Files.createTempFile("orbit-ffmpeg", ".log");
		List<String> all = new ArrayList<>(List.of("-nostdin", "-v", "error", "-progress", "pipe:1", "-y"));
		all.addAll(arguments);
		all.addAll(List.of("-movflags", "+faststart", "-f", "mp4", part.toString()));
		Process process = ffmpeg.process(all).redirectError(log.toFile()).start();
		try {
			try (BufferedReader lines = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.US_ASCII))) {
				for (String line; (line = lines.readLine()) != null; ) {
					if (cancelled.getAsBoolean()) {
						throw new CancelledException();
					}
					if (line.startsWith("out_time_us=") && millis > 0) {
						try {
							progress.accept(Math.max(0, Math.min(1, Long.parseLong(line.substring(12).strip()) / 1000.0 / millis)));
						} catch (NumberFormatException e) {
							// "N/A" before the first frame
						}
					}
				}
			}
			if (process.waitFor() != 0) {
				throw new IOException("ffmpeg: " + Ffmpeg.lastLine(Files.readString(log, StandardCharsets.ISO_8859_1)));
			}
			Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new CancelledException();
		} finally {
			process.destroyForcibly();
			try {
				process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			Files.deleteIfExists(part);
			Files.deleteIfExists(log);
		}
	}
}
