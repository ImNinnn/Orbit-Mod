package dev.orbit.cosmetic.client.video;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.gui.ui.OrbitBaseScreen;
import dev.orbit.cosmetic.client.screenshot.ScreenshotToasts;
import dev.orbit.cosmetic.common.video.Ffmpeg;
import dev.orbit.cosmetic.common.video.FrameClock;
import dev.orbit.cosmetic.common.video.SoundMixer;
import dev.orbit.cosmetic.common.video.VideoEncoder;
import dev.orbit.cosmetic.common.video.VideoFit;
import dev.orbit.cosmetic.common.video.VideoInfo;
import dev.orbit.cosmetic.common.video.VideoJobs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Records the game: the picture of each frame goes to ffmpeg as it is drawn, the game's sounds to a file beside it,
 * and when the recording stops the two become one MP4 in the recordings folder. What was recorded survives a crash:
 * it is joined at the next start.
 */
public final class Recorder {
	private static final Recorder INSTANCE = new Recorder();
	private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss");
	/** Less free disk space than this stops a recording. */
	private static final long LEAST_SPACE = 1L << 30;
	private static final String PICTURE = ".recording.mkv";
	private static final String SOUND = ".recording.pcm";

	/** A recording that runs. */
	private static final class Session {
		final String name;
		final Path picture;
		final @Nullable Path sound;
		final Process process;
		final Path log;
		final int width;
		final int height;
		final FrameClock clock;
		final long startNanos;
		final FrameGrabber grabber = new FrameGrabber();
		final LinkedBlockingQueue<FrameGrabber.Frame> frames = new LinkedBlockingQueue<>();
		volatile boolean stopping;
		volatile long stopNanos;
		volatile @Nullable Throwable broken;
		Thread writer;
		@Nullable Thread listener;

		Session(String name, Path picture, @Nullable Path sound, Process process, Path log, int width, int height, int fps) {
			this.name = name;
			this.picture = picture;
			this.sound = sound;
			this.process = process;
			this.log = log;
			this.width = width;
			this.height = height;
			this.startNanos = System.nanoTime();
			this.clock = new FrameClock(startNanos, fps);
		}
	}

	private volatile @Nullable Session session;
	private boolean starting;
	private volatile int saving;
	private boolean takenThisFrame;
	private boolean worldThisFrame;

	private Recorder() {
	}

	public static Recorder get() {
		return INSTANCE;
	}

	public boolean isRecording() {
		return session != null;
	}

	/** Getting ready to record, or already doing it. */
	public boolean isBusy() {
		return starting || session != null;
	}

	/** Recordings being finished after they were stopped. */
	public boolean isSaving() {
		return saving > 0;
	}

	/** How long it has been recording, in milliseconds. */
	public long elapsed() {
		Session current = session;
		return current == null ? 0 : (System.nanoTime() - current.startNanos) / 1_000_000;
	}

	/** Orbit's own overlays wait until the frame was taken. */
	boolean hidesOverlays() {
		return session != null;
	}

	public static Path folder() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("recordings");
	}

	private static ClientConfig config() {
		return OrbitClient.get().config();
	}

	// ---------------------------------------------------------------- starting and stopping (game thread)

	/** Starts recording, once ffmpeg is there (the player is asked when it has to be downloaded). */
	public void start() {
		if (isBusy()) {
			return;
		}
		VideoTools.need(this::startNow);
	}

	private void startNow() {
		if (isBusy()) {
			return;
		}
		RenderTarget target = Compat.mainRenderTarget();
		int inWidth = target.width;
		int inHeight = target.height;
		if (inWidth < 16 || inHeight < 16) {
			return;
		}
		starting = true;
		ClientConfig config = config();
		int fps = config.recordFps;
		boolean withSound = config.recordSound;
		int most = config.recordResolution.height;
		int height = VideoFit.even(most == 0 ? inHeight : Math.min(most, inHeight));
		int width = VideoFit.even((int) Math.round(inWidth * (height / (double) inHeight)));
		Util.ioPool().execute(() -> {
			try {
				Session made = open(inWidth, inHeight, width, height, fps, withSound);
				Minecraft.getInstance().execute(() -> {
					starting = false;
					begin(made);
				});
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.warn("Recording: could not start", e);
				Minecraft.getInstance().execute(() -> starting = false);
				Notifications.error(Component.translatable("orbit_cosmetic.record.failed"), Component.literal(String.valueOf(e.getMessage())));
			}
		});
	}

	private static Session open(int inWidth, int inHeight, int width, int height, int fps, boolean withSound) throws IOException {
		Ffmpeg ffmpeg = VideoTools.required();
		VideoEncoder encoder = ffmpeg.encoder(VideoTools.graphicsCard());
		Path folder = folder();
		Files.createDirectories(folder);
		if (Files.getFileStore(folder).getUsableSpace() < LEAST_SPACE) {
			throw new IOException(Component.translatable("orbit_cosmetic.record.no_space").getString());
		}
		String name = LocalDateTime.now().format(NAME);
		// The process that records is in the name: the files of one that is gone are joined at the next start.
		String prefix = "." + name + "." + ProcessHandle.current().pid();
		Path picture = folder.resolve(prefix + PICTURE);
		Path sound = withSound ? folder.resolve(prefix + SOUND) : null;
		Path log = Files.createTempFile("orbit-recording", ".log");
		List<String> arguments = new ArrayList<>(List.of("-nostdin", "-y", "-v", "error"));
		arguments.addAll(encoder.before());
		arguments.addAll(List.of("-f", "rawvideo", "-pix_fmt", "rgb0", "-s", inWidth + "x" + inHeight, "-r", Integer.toString(fps), "-i", "pipe:0", "-an", "-vf",
			encoder.filter("vflip,scale=" + width + ":" + height + ":flags=fast_bilinear:out_color_matrix=bt709:out_range=tv"),
			"-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-color_range", "tv"));
		arguments.addAll(encoder.quality(config().recordQuality.level, width, height, fps));
		arguments.addAll(List.of("-g", Integer.toString(fps * 2), "-f", "matroska", picture.toString()));
		Process process = ffmpeg.process(arguments).redirectError(log.toFile()).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
		OrbitClient.LOGGER.info("Recording: {}x{} at {} with {}", width, height, fps, encoder);
		return new Session(name, picture, sound, process, log, inWidth, inHeight, fps);
	}

	private void begin(Session made) {
		made.writer = new Thread(() -> write(made), "Orbit recording");
		made.writer.setDaemon(true);
		// Its own sound is not in the recording: it plays before.
		click(1.4F);
		session = made;
		made.writer.start();
		if (made.sound != null) {
			GameSound.start();
			made.listener = new Thread(() -> listen(made, made.sound), "Orbit recording sound");
			made.listener.setDaemon(true);
			made.listener.start();
		}
	}

	private static void click(float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
	}

	/** Stops and saves the recording. */
	public void stop() {
		Session current = session;
		if (current == null) {
			return;
		}
		session = null;
		GameSound.stop();
		current.stopNanos = System.nanoTime();
		current.stopping = true;
		current.grabber.close();
		// What waited for a frame that is not taken any more.
		PrivateOverlay.take();
		click(0.9F);
		saving++;
		Util.ioPool().execute(() -> {
			try {
				Path saved = finish(current);
				Minecraft.getInstance().execute(() -> ScreenshotToasts.showVideo(saved));
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.warn("Recording: could not save", e);
				Notifications.error(Component.translatable("orbit_cosmetic.record.failed"), Component.literal(String.valueOf(e.getMessage())));
			} finally {
				Minecraft.getInstance().execute(() -> saving--);
			}
		});
	}

	/** The game closes: what is recorded is saved before it does. */
	public void close() {
		Session current = session;
		if (current == null) {
			return;
		}
		session = null;
		GameSound.stop();
		current.stopNanos = System.nanoTime();
		current.stopping = true;
		try {
			finish(current);
		} catch (IOException | RuntimeException e) {
			// joined at the next start
			OrbitClient.LOGGER.warn("Recording: could not save while closing", e);
		}
	}

	private static Path finish(Session done) throws IOException {
		try {
			done.writer.join(20_000);
			if (done.listener != null) {
				done.listener.join(5_000);
			}
			if (!done.process.waitFor(20, TimeUnit.SECONDS)) {
				done.process.destroy();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		String printed = Files.readString(done.log, StandardCharsets.ISO_8859_1);
		Files.deleteIfExists(done.log);
		if (!Files.isRegularFile(done.picture) || Files.size(done.picture) == 0) {
			Files.deleteIfExists(done.picture);
			if (done.sound != null) {
				Files.deleteIfExists(done.sound);
			}
			throw new IOException(printed.isBlank() ? "ffmpeg recorded nothing" : Ffmpeg.lastLine(printed));
		}
		if (done.broken != null) {
			OrbitClient.LOGGER.warn("Recording: ended early: {} {}", done.broken, printed);
		}
		return join(done.name, done.picture, done.sound);
	}

	/** The picture and the sound become one MP4; the pieces are deleted. */
	private static Path join(String name, Path picture, @Nullable Path sound) throws IOException {
		boolean heard = sound != null && Files.isRegularFile(sound) && Files.size(sound) > 0;
		Path target = dev.orbit.cosmetic.client.screenshot.ScreenshotLibrary.unique(folder(), name + ".mp4");
		VideoJobs.join(VideoTools.required(), picture, heard ? sound : null, 0, target, done -> {
		});
		Files.deleteIfExists(picture);
		if (sound != null) {
			Files.deleteIfExists(sound);
		}
		return target;
	}

	/** Joins what a game that crashed or was killed had recorded. Off the game thread. */
	public void recover() {
		Path folder = folder();
		if (!Files.isDirectory(folder) || VideoTools.ffmpeg() == null) {
			return;
		}
		List<Path> left;
		try (Stream<Path> files = Files.list(folder)) {
			left = files.filter(file -> file.getFileName().toString().endsWith(PICTURE)).toList();
		} catch (IOException e) {
			return;
		}
		for (Path picture : left) {
			String file = picture.getFileName().toString();
			String prefix = file.substring(0, file.length() - PICTURE.length());
			int dot = prefix.lastIndexOf('.');
			try {
				long pid = Long.parseLong(prefix.substring(dot + 1));
				if (dot < 2 || ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) {
					continue;
				}
				Path saved = join(prefix.substring(1, dot), picture, folder.resolve(prefix + SOUND));
				OrbitClient.LOGGER.info("Recording: recovered {}", saved);
				Notifications.success(Component.translatable("orbit_cosmetic.record.recovered"), Component.literal(saved.getFileName().toString()));
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.warn("Recording: could not recover {}", picture, e);
			}
		}
	}

	// ---------------------------------------------------------------- frames (render thread)

	/** The world is drawn, the hand and the HUD are not yet. */
	public void worldDrawn() {
		if (session != null) {
			worldThisFrame = true;
			if (config().recordHideHud || isPrivate()) {
				take();
			}
		}
	}

	/** The whole frame is drawn. Returns what Orbit draws over it, only for the player. */
	public List<java.util.function.Consumer<dev.orbit.cosmetic.client.gfx.OrbitGraphics>> frameDrawn() {
		Session current = session;
		if (current == null) {
			return List.of();
		}
		// A private screen without a world behind it: the video keeps the frame before.
		if (!takenThisFrame && !isPrivate() && !(config().recordHideHud && worldThisFrame)) {
			take();
		}
		takenThisFrame = false;
		worldThisFrame = false;
		current.grabber.poll();
		if (current.broken != null || !current.process.isAlive()) {
			Notifications.error(Component.translatable("orbit_cosmetic.record.stopped"), Component.translatable("orbit_cosmetic.record.stopped.encoder"));
			stop();
		}
		return PrivateOverlay.take();
	}

	/** Screens with friends' messages, codes or keys are never in a video (the world behind them is). */
	private static boolean isPrivate() {
		return Compat.screen() instanceof OrbitBaseScreen screen && screen.isPrivate();
	}

	private void take() {
		Session current = session;
		if (current == null || takenThisFrame) {
			return;
		}
		takenThisFrame = true;
		long number = current.clock.due(System.nanoTime());
		if (number >= 0) {
			current.grabber.grab(Compat.mainRenderTarget(), number, current.frames::add);
		}
	}

	/** Every tick: the limits. */
	public void tick() {
		Session current = session;
		if (current == null) {
			return;
		}
		int minutes = config().recordMinutes;
		if (minutes > 0 && elapsed() >= minutes * 60_000L) {
			Notifications.info(Component.translatable("orbit_cosmetic.record.stopped"), Component.translatable("orbit_cosmetic.record.stopped.limit", minutes));
			stop();
		} else if (elapsed() / 50 % 100 == 0) {
			try {
				if (Files.getFileStore(current.picture.getParent()).getUsableSpace() < LEAST_SPACE) {
					Notifications.warning(Component.translatable("orbit_cosmetic.record.stopped"), Component.translatable("orbit_cosmetic.record.no_space"));
					stop();
				}
			} catch (IOException e) {
				// not known: go on
			}
		}
	}

	// ---------------------------------------------------------------- writing (its own threads)

	private static void write(Session session) {
		long written = -1;
		byte[] last = null;
		try (OutputStream out = session.process.getOutputStream()) {
			while (true) {
				FrameGrabber.Frame frame = session.frames.poll(100, TimeUnit.MILLISECONDS);
				if (frame != null) {
					byte[] pixels = fit(frame, session.width, session.height);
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
					session.grabber.recycle(frame);
				} else if (session.stopping) {
					// Up to the moment it was stopped.
					for (long end = session.clock.at(session.stopNanos); last != null && written < end; written++) {
						out.write(last);
					}
					return;
				} else if (last != null) {
					// Nothing new (the window is hidden, the game loads): the same picture goes on.
					for (long due = session.clock.at(System.nanoTime() - 700_000_000L); written < due && !session.stopping; written++) {
						out.write(last);
					}
				}
			}
		} catch (IOException e) {
			session.broken = e;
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

	private static void listen(Session session, Path file) {
		long done = 0;
		try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file), 1 << 16)) {
			while (true) {
				boolean last = session.stopping;
				long now = last ? session.stopNanos : System.nanoTime();
				long due = (long) ((now - session.startNanos) / 1e9 * SoundMixer.RATE);
				while (done < due) {
					int frames = (int) Math.min(SoundMixer.RATE / 50, due - done);
					short[] mixed = GameSound.mix(frames);
					byte[] bytes = new byte[mixed.length * 2];
					for (int i = 0; i < mixed.length; i++) {
						bytes[i * 2] = (byte) mixed[i];
						bytes[i * 2 + 1] = (byte) (mixed[i] >> 8);
					}
					out.write(bytes);
					done += frames;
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
}
