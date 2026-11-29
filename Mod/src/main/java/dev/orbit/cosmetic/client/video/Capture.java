package dev.orbit.cosmetic.client.video;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.common.audio.AudioSource;
import dev.orbit.cosmetic.common.video.Ffmpeg;
import dev.orbit.cosmetic.common.video.FrameClock;
import dev.orbit.cosmetic.common.video.SoundMixer;
import dev.orbit.cosmetic.common.video.TsSplitter;
import dev.orbit.cosmetic.common.video.VideoEncoder;
import org.jspecify.annotations.Nullable;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The game being encoded: its pictures go to ffmpeg, what ffmpeg makes comes back and is kept for instant replay, and
 * written to a file while recording. The sound is mixed beside it, counted in the same time, so a video can start at
 * any keyframe.
 */
final class Capture {
	/** A video being written: its picture as a transport stream, its sound raw; the two are joined when it is complete. */
	static final class VideoFile {
		final String name;
		final Path picture;
		final @Nullable Path sound;
		private final OutputStream pictureOut;
		private final @Nullable OutputStream soundOut;
		private long soundAt;
		/** The last picture it has (the encoder is behind); -1 while it goes on. */
		private long lastFrame = -1;
		private boolean complete;

		VideoFile(String name, Path folder, boolean withSound) throws IOException {
			this.name = name;
			Files.createDirectories(folder);
			// The process that records is in the name: the files of one that is gone are joined at the next start.
			String prefix = "." + name + "." + ProcessHandle.current().pid();
			picture = folder.resolve(prefix + Recorder.PICTURE);
			sound = withSound ? folder.resolve(prefix + Recorder.SOUND) : null;
			pictureOut = new BufferedOutputStream(Files.newOutputStream(picture), 1 << 16);
			soundOut = sound == null ? null : new BufferedOutputStream(Files.newOutputStream(sound), 1 << 16);
		}

		private void finish() {
			complete = true;
			try {
				pictureOut.close();
				if (soundOut != null) {
					soundOut.close();
				}
			} catch (IOException e) {
				OrbitClient.LOGGER.warn("Recording: {}", e.toString());
			}
		}
	}

	private final Process process;
	private final Path log;
	final int width;
	final int height;
	final int fps;
	final FrameClock clock;
	private final long startNanos;
	final FrameGrabber grabber = new FrameGrabber();
	final LinkedBlockingQueue<FrameGrabber.Frame> frames = new LinkedBlockingQueue<>();
	private final boolean gameSound;
	private final float gameVolume;
	private final @Nullable SoundSources sources;
	private final boolean withSound;
	/** How many seconds are kept for instant replay (0: none). */
	private volatile int keepSeconds;
	private volatile boolean stopping;
	private volatile long stopNanos;
	private volatile @Nullable Throwable broken;
	private final List<Thread> threads = new ArrayList<>();

	// Under this object's lock.
	private final VideoRing ring = new VideoRing();
	private final SoundRing soundRing;
	private final TsSplitter splitter;
	private long encodedFrame = -1;
	private @Nullable VideoFile file;

	Capture(int inWidth, int inHeight, int width, int height, int keepSeconds) throws IOException {
		ClientConfig config = OrbitClient.get().config();
		Ffmpeg ffmpeg = VideoTools.required();
		VideoEncoder encoder = ffmpeg.encoder(VideoTools.graphicsCard());
		this.width = inWidth;
		this.height = inHeight;
		this.fps = config.recordFps;
		this.keepSeconds = keepSeconds;
		this.gameSound = config.recordSound;
		this.gameVolume = config.recordGameVolume;
		List<AudioSource> wanted = config.recordSources.stream().filter(source -> source.on).toList();
		this.withSound = gameSound || !wanted.isEmpty();
		// Enough for the time the encoder is behind, and for the replay.
		this.soundRing = new SoundRing(Math.max(10, keepSeconds + 10));
		this.splitter = new TsSplitter(fps, this::encoded);
		log = Files.createTempFile("orbit-recording", ".log");
		List<String> arguments = new ArrayList<>(List.of("-nostdin", "-y", "-v", "error"));
		arguments.addAll(encoder.before());
		arguments.addAll(List.of("-f", "rawvideo", "-pix_fmt", "rgb0", "-s", inWidth + "x" + inHeight, "-r", Integer.toString(fps), "-i", "pipe:0", "-an", "-vf",
			encoder.filter("vflip,scale=" + width + ":" + height + ":flags=fast_bilinear:out_color_matrix=bt709:out_range=tv"),
			"-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-color_range", "tv"));
		arguments.addAll(encoder.quality(config.recordQuality.level, width, height, fps));
		// A replay can start at any second.
		arguments.addAll(List.of("-g", Integer.toString(keepSeconds > 0 ? fps : fps * 2), "-f", "mpegts", "-muxdelay", "0", "-muxpreload", "0", "-flush_packets", "1", "pipe:1"));
		process = ffmpeg.process(arguments).redirectError(log.toFile()).start();
		sources = wanted.isEmpty() ? null : SoundSources.open(wanted);
		startNanos = System.nanoTime();
		clock = new FrameClock(startNanos, fps);
		OrbitClient.LOGGER.info("Recording: {}x{} at {} with {}{}", width, height, fps, encoder, keepSeconds > 0 ? ", keeping " + keepSeconds + " s" : "");
	}

	boolean hasSound() {
		return withSound;
	}

	private Thread thread(Runnable work, String name) {
		Thread thread = new Thread(work, name);
		thread.setDaemon(true);
		threads.add(thread);
		return thread;
	}

	/** Game thread. */
	void begin() {
		thread(this::write, "Orbit recording").start();
		thread(this::read, "Orbit recording video").start();
		if (withSound) {
			if (gameSound) {
				GameSound.start();
			}
			thread(this::listen, "Orbit recording sound").start();
		}
	}

	boolean isBroken() {
		return broken != null || !process.isAlive() && !stopping;
	}

	private long soundAt(long frame) {
		return frame * SoundMixer.RATE / fps;
	}

	// ---------------------------------------------------------------- files

	/** From now (from the last keyframe) on, what is encoded also goes into this file. */
	synchronized void attach(VideoFile to) throws IOException {
		VideoRing.Piece piece = ring.last();
		to.soundAt = piece == null ? 0 : soundAt(piece.frame);
		if (piece != null) {
			to.pictureOut.write(splitter.header());
			piece.write(to.pictureOut, piece.size());
		}
		file = to;
		writeSound();
	}

	private void writeSound() throws IOException {
		VideoFile to = file;
		if (to != null && to.soundOut != null && to.lastFrame < 0 && soundRing.end() > to.soundAt) {
			to.soundOut.write(soundRing.bytes(to.soundAt, soundRing.end()));
			to.soundAt = soundRing.end();
		}
	}

	/** Ends the file at this moment; the encoder goes on. Returns once the encoder got that far. */
	void detach(VideoFile to) throws InterruptedException {
		long deadline = System.nanoTime() + 8_000_000_000L;
		synchronized (this) {
			to.lastFrame = clock.at(System.nanoTime());
			while (!to.complete && !stopping && System.nanoTime() < deadline) {
				wait(200);
			}
			if (!to.complete) {
				to.finish();
			}
			if (file == to) {
				file = null;
			}
		}
	}

	/** Writes the last seconds into a file. Off the game thread. */
	void saveReplay(VideoFile to, int seconds) throws IOException, InterruptedException {
		long now = clock.at(System.nanoTime());
		List<VideoRing.Piece> pieces;
		int[] sizes;
		byte[] header;
		byte[] sound;
		synchronized (this) {
			long deadline = System.nanoTime() + 5_000_000_000L;
			while (encodedFrame < now && !stopping && System.nanoTime() < deadline) {
				wait(100);
			}
			pieces = ring.from(Math.max(0, now - (long) seconds * fps));
			sizes = pieces.stream().mapToInt(VideoRing.Piece::size).toArray();
			header = splitter.header();
			sound = pieces.isEmpty() ? new byte[0] : soundRing.bytes(soundAt(pieces.get(0).frame), Math.min(soundRing.end(), soundAt(Math.max(now, encodedFrame) + 1)));
		}
		try {
			if (pieces.isEmpty()) {
				throw new IOException("Nothing is encoded yet");
			}
			to.pictureOut.write(header);
			for (int i = 0; i < sizes.length; i++) {
				pieces.get(i).write(to.pictureOut, sizes[i]);
			}
			if (to.soundOut != null) {
				to.soundOut.write(sound);
			}
		} finally {
			pieces.forEach(VideoRing.Piece::release);
			to.finish();
		}
	}

	// ---------------------------------------------------------------- ending

	/** Nothing more is taken (game thread); what is on its way is encoded. */
	void stop() {
		stopNanos = System.nanoTime();
		stopping = true;
		if (gameSound) {
			GameSound.stop();
		}
		if (sources != null) {
			sources.close();
		}
		grabber.close();
		synchronized (this) {
			notifyAll();
		}
	}

	/** After {@link #stop}: waits for the end of what is encoded. Returns what ffmpeg said. */
	String finish() throws IOException {
		try {
			for (Thread thread : List.copyOf(threads)) {
				thread.join(20_000);
			}
			if (!process.waitFor(5, TimeUnit.SECONDS)) {
				process.destroyForcibly();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		synchronized (this) {
			if (file != null) {
				file.finish();
				file = null;
			}
			ring.close();
		}
		String printed = Files.readString(log, StandardCharsets.ISO_8859_1);
		Files.deleteIfExists(log);
		if (broken != null) {
			OrbitClient.LOGGER.warn("Recording: ended early: {} {}", broken, printed);
		}
		return printed;
	}

	// ---------------------------------------------------------------- what the encoder made

	private void read() {
		byte[] data = new byte[TsSplitter.PACKET * 512];
		try (InputStream in = process.getInputStream()) {
			for (int read; (read = in.read(data)) >= 0; ) {
				synchronized (this) {
					splitter.feed(data, read);
					if (file != null) {
						// A game that is killed leaves what was encoded.
						file.pictureOut.flush();
					}
					notifyAll();
				}
			}
		} catch (IOException | RuntimeException e) {
			if (!stopping) {
				broken = e;
			}
		}
	}

	/** A packet, in order (holding the lock). */
	private void encoded(byte[] data, int offset, boolean keyframe, long frame) {
		ring.add(data, offset, TsSplitter.PACKET, keyframe, Math.max(0, frame), (long) keepSeconds * fps);
		VideoFile to = file;
		if (to != null) {
			if (to.lastFrame >= 0 && frame > to.lastFrame + 3) {
				// Past its end (pictures come a little out of order).
				to.finish();
				file = null;
				notifyAll();
			} else {
				try {
					to.pictureOut.write(data, offset, TsSplitter.PACKET);
				} catch (IOException e) {
					broken = e;
				}
			}
		}
		if (frame > encodedFrame) {
			encodedFrame = frame;
		}
	}

	// ---------------------------------------------------------------- pictures

	private void write() {
		long written = -1;
		byte[] last = null;
		try (OutputStream out = process.getOutputStream()) {
			while (true) {
				FrameGrabber.Frame frame = frames.poll(100, TimeUnit.MILLISECONDS);
				if (frame != null) {
					byte[] pixels = fit(frame, width, height);
					// The frames missed on the way to this one show the one before.
					for (; last != null && written < frame.number() - 1; written++) {
						out.write(last);
					}
					if (last == null) {
						// The very beginning: the first frame from the start.
						last = new byte[pixels.length];
						for (; written < frame.number() - 1; written++) {
							out.write(pixels);
						}
					}
					if (frame.number() > written) {
						out.write(pixels);
						written = frame.number();
					}
					System.arraycopy(pixels, 0, last, 0, pixels.length);
					grabber.recycle(frame);
				} else if (stopping) {
					// Up to the moment it was stopped.
					for (long end = clock.at(stopNanos); last != null && written < end; written++) {
						out.write(last);
					}
					return;
				} else if (last != null) {
					// Nothing new (the window is hidden, the game loads): the same picture goes on.
					for (long due = clock.at(System.nanoTime() - 700_000_000L); written < due && !stopping; written++) {
						out.write(last);
					}
				}
			}
		} catch (IOException e) {
			broken = e;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** A picture of another size (the window changed), as large as it fits with black around it. */
	private static byte[] fit(FrameGrabber.Frame frame, int width, int height) {
		if (frame.width() == width && frame.height() == height) {
			return frame.pixels();
		}
		byte[] out = new byte[width * height * 4];
		double scale = Math.min(width / (double) frame.width(), height / (double) frame.height());
		int w = Math.max(1, Math.min(width, (int) (frame.width() * scale)));
		int h = Math.max(1, Math.min(height, (int) (frame.height() * scale)));
		int left = (width - w) / 2;
		int top = (height - h) / 2;
		byte[] in = frame.pixels();
		for (int y = 0; y < h; y++) {
			int fromRow = Math.min(frame.height() - 1, (int) (y / scale)) * frame.width();
			int at = ((top + y) * width + left) * 4;
			for (int x = 0; x < w; x++, at += 4) {
				int from = (fromRow + Math.min(frame.width() - 1, (int) (x / scale))) * 4;
				out[at] = in[from];
				out[at + 1] = in[from + 1];
				out[at + 2] = in[from + 2];
			}
		}
		return out;
	}

	// ---------------------------------------------------------------- sound

	private void listen() {
		long done = 0;
		try {
			while (true) {
				boolean last = stopping;
				long now = last ? stopNanos : System.nanoTime();
				long due = (long) ((now - startNanos) / 1e9 * SoundMixer.RATE);
				while (done < due) {
					int count = (int) Math.min(SoundMixer.RATE / 50, due - done);
					short[] mixed = mix(count);
					synchronized (this) {
						soundRing.add(mixed);
						writeSound();
					}
					done += count;
				}
				if (last) {
					return;
				}
				Thread.sleep(15);
			}
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Recording: the sound ended early", e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private short[] mix(int count) {
		short[] game = gameSound ? GameSound.mix(count) : new short[count * 2];
		if (sources == null && gameVolume == 1) {
			return game;
		}
		float[] sum = new float[count * 2];
		for (int i = 0; i < sum.length; i++) {
			sum[i] = game[i] * gameVolume;
		}
		if (sources != null) {
			sources.mix(sum, count);
		}
		for (int i = 0; i < sum.length; i++) {
			game[i] = (short) Math.round(Math.max(-32768, Math.min(32767, sum[i])));
		}
		return game;
	}
}
