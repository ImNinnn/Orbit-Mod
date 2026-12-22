package dev.orbit.settings.impl;

import dev.orbit.settings.api.Media;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Shows a {@link Media}: a thread of its own reads the file and hands over its frames, already as big as they are drawn
 * (Minecraft draws pictures without smoothing, so a big one made smaller by the graphics card would look rough), and
 * {@link #frame} puts the one due now on a texture. Only a few frames are in memory at once. Players are made as they are
 * drawn, and stopped once nothing has drawn them for a moment ({@link #sweep}) or their screen closes
 * ({@link #closeAll}). Render thread, but for the reading.
 */
public final class MediaPlayer {
	public enum State {
		LOADING, SHOWING,
		/** The file is missing or broken. */
		FAILED,
		/** A video, without ffmpeg on the computer. */
		NEEDS_FFMPEG
	}

	/** One picture: its pixels (red, green, blue, alpha), and how long it stays (0: for good). */
	private record Frame(int width, int height, byte[] rgba, long millis) {
	}

	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Orbit Settings API");
	private static final long FORGET_NANOS = 2_000_000_000L;
	/** A size has to last this long before the file is read again for it (a window changing size passes many). */
	private static final long SETTLE_NANOS = 300_000_000L;
	private static final int VIDEO_FPS = 30;
	private static final int BIGGEST = 4096;

	private static final Map<String, MediaPlayer> PLAYERS = new HashMap<>();
	private static int nextTexture;

	private final Media media;
	private @Nullable Reading reading;
	/** The size it is read for, the one asked for last, and since when that one is asked for. */
	private int readWidth;
	private int askedWidth;
	private long askedSince;
	private long drawnAt = System.nanoTime();
	private @Nullable Identifier texture;
	private int width;
	private int height;
	/** When the next frame is due (nanoseconds). */
	private long nextAt;

	private MediaPlayer(Media media) {
		this.media = media;
	}

	/** The player of this file, shared by everything showing it. */
	public static MediaPlayer of(Media media) {
		return PLAYERS.computeIfAbsent(media.asset() != null ? media.asset().toString() : "file:" + media.path(), key -> new MediaPlayer(media));
	}

	/** Stops the players nothing draws any more (once a frame, by the screens that show media). */
	public static void sweep() {
		long now = System.nanoTime();
		PLAYERS.values().removeIf(player -> {
			boolean over = now - player.drawnAt > FORGET_NANOS;
			if (over) {
				player.close();
			}
			return over;
		});
	}

	public static void closeAll() {
		PLAYERS.values().forEach(MediaPlayer::close);
		PLAYERS.clear();
	}

	private void close() {
		if (reading != null) {
			reading.stop();
		}
		if (texture != null) {
			UiTextures.free(texture);
			texture = null;
		}
	}

	/** The texture to draw now, for a place this many real pixels wide; null while there is none ({@link #state}). */
	public @Nullable Identifier frame(int pixelWidth) {
		long now = System.nanoTime();
		drawnAt = now;
		int wanted = Math.max(16, Math.min(BIGGEST, pixelWidth));
		if (wanted != askedWidth) {
			askedWidth = wanted;
			askedSince = now;
		}
		if (reading == null || (readWidth != wanted && now - askedSince > SETTLE_NANOS && reading.dependsOnSize(readWidth, wanted))) {
			if (reading != null) {
				reading.stop();
			}
			readWidth = wanted;
			reading = new Reading(media, wanted);
			nextAt = 0;
		}
		Frame due = null;
		while (now >= nextAt && nextAt != Long.MAX_VALUE) {
			Frame next = reading.frames.poll();
			if (next == null) {
				break;
			}
			due = next;
			// Late by a lot (it had to load, or the game stood still): it goes on from now instead of catching up.
			nextAt = next.millis == 0 ? Long.MAX_VALUE : (now - nextAt > 250_000_000L ? now : nextAt) + next.millis * 1_000_000L;
		}
		if (due != null) {
			show(due);
		}
		return texture;
	}

	private void show(Frame frame) {
		if (texture != null && frame.width == width && frame.height == height) {
			UiTextures.change(texture, frame.rgba);
			return;
		}
		if (texture != null) {
			UiTextures.free(texture);
		}
		width = frame.width;
		height = frame.height;
		texture = Identifier.fromNamespaceAndPath(UiPreferences.MOD_ID, "media/" + nextTexture++);
		UiTextures.make(texture, width, height, frame.rgba);
	}

	public State state() {
		return texture != null ? State.SHOWING : reading == null ? State.LOADING : reading.state;
	}

	/** Its height for each pixel of width: as the file is once it shows, as the mod said until then. */
	public double ratio() {
		return texture != null ? height / (double) width : media.height() / (double) media.width();
	}

	// ---------------------------------------------------------------- reading

	/** Reads the file on a thread of its own, for one size. */
	private static final class Reading {
		private final Media media;
		private final int target;
		private final ArrayBlockingQueue<Frame> frames = new ArrayBlockingQueue<>(3);
		private final Thread thread;
		private volatile State state = State.LOADING;
		private volatile boolean stopped;
		private volatile @Nullable Process process;
		/** How wide the file itself is, once known. */
		private volatile int natural = Integer.MAX_VALUE;

		Reading(Media media, int target) {
			this.media = media;
			this.target = target;
			thread = new Thread(this::run, "Orbit Settings API media");
			thread.setDaemon(true);
			thread.start();
		}

		/** Whether reading it for another width gives another picture: not when the file is smaller than both. */
		boolean dependsOnSize(int before, int after) {
			return state == State.LOADING || natural > Math.min(before, after);
		}

		void stop() {
			stopped = true;
			Process running = process;
			if (running != null) {
				running.destroyForcibly();
			}
			thread.interrupt();
		}

		private void run() {
			try {
				switch (media.extension()) {
					case "gif" -> gif(bytes());
					case "png", "jpg", "jpeg" -> picture(bytes());
					default -> {
						if (!media.isVideo()) {
							throw new IOException("not a kind of file that can be shown");
						}
						video();
					}
				}
			} catch (InterruptedException e) {
				// stopped
			} catch (IOException | RuntimeException e) {
				if (!stopped) {
					state = State.FAILED;
					LOGGER.warn("Could not show {}: {}", media.asset() != null ? media.asset() : media.path(), e.toString());
				}
			}
		}

		private InputStream open() throws IOException {
			if (media.path() != null) {
				return Files.newInputStream(media.path());
			}
			return Minecraft.getInstance().getResourceManager().getResource(media.asset()).orElseThrow(() -> new java.io.FileNotFoundException("no such file")).open();
		}

		private byte[] bytes() throws IOException {
			try (InputStream in = open()) {
				return in.readAllBytes();
			}
		}

		private void give(BufferedImage image, long millis) throws InterruptedException {
			BufferedImage small = shrink(image, target);
			int width = small.getWidth();
			int height = small.getHeight();
			int[] argb = small.getRGB(0, 0, width, height, null, 0, width);
			byte[] rgba = new byte[argb.length * 4];
			for (int i = 0; i < argb.length; i++) {
				int pixel = argb[i];
				rgba[i * 4] = (byte) (pixel >> 16);
				rgba[i * 4 + 1] = (byte) (pixel >> 8);
				rgba[i * 4 + 2] = (byte) pixel;
				rgba[i * 4 + 3] = (byte) (pixel >>> 24);
			}
			give(new Frame(width, height, rgba, millis));
		}

		private void give(Frame frame) throws InterruptedException {
			while (!stopped && !frames.offer(frame, 200, TimeUnit.MILLISECONDS)) {
				// ahead of what is shown
			}
			state = State.SHOWING;
		}

		private static void check(int width, int height) throws IOException {
			if (width <= 0 || height <= 0 || width > BIGGEST || height > BIGGEST) {
				throw new IOException("its size, " + width + " by " + height + ", is not between 1 and " + BIGGEST);
			}
		}

		private void picture(byte[] file) throws IOException, InterruptedException {
			BufferedImage image = ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(file)));
			if (image == null) {
				throw new IOException("not a picture");
			}
			check(image.getWidth(), image.getHeight());
			natural = image.getWidth();
			give(image, 0);
		}

		/** A GIF, over and over: each frame is drawn over what the ones before it left, as it asks. */
		private void gif(byte[] file) throws IOException, InterruptedException {
			ImageReader reader = ImageIO.getImageReadersByFormatName("gif").next();
			try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
				reader.setInput(in, false);
				int count = reader.getNumImages(true);
				Element screen = child(reader.getStreamMetadata(), "LogicalScreenDescriptor");
				int width = Math.max(number(screen, "logicalScreenWidth"), reader.getWidth(0));
				int height = Math.max(number(screen, "logicalScreenHeight"), reader.getHeight(0));
				check(width, height);
				natural = width;
				while (!stopped) {
					BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
					for (int i = 0; i < count && !stopped; i++) {
						IIOMetadata about = reader.getImageMetadata(i);
						Element place = child(about, "ImageDescriptor");
						Element control = child(about, "GraphicControlExtension");
						int x = number(place, "imageLeftPosition");
						int y = number(place, "imageTopPosition");
						String after = control == null ? "" : control.getAttribute("disposalMethod");
						BufferedImage before = after.equals("restoreToPrevious") ? copy(canvas) : null;
						BufferedImage part = reader.read(i);
						Graphics2D pen = canvas.createGraphics();
						pen.drawImage(part, x, y, null);
						pen.dispose();
						// (Hundredths of a second; browsers take 0 and 1 as a tenth of one.)
						int delay = number(control, "delayTime");
						give(canvas, count == 1 ? 0 : delay <= 1 ? 100 : delay * 10L);
						if (before != null) {
							canvas = before;
						} else if (after.equals("restoreToBackgroundColor")) {
							Graphics2D eraser = canvas.createGraphics();
							eraser.setComposite(AlphaComposite.Clear);
							eraser.fillRect(x, y, part.getWidth(), part.getHeight());
							eraser.dispose();
						}
					}
					if (count <= 1) {
						return;
					}
				}
			} finally {
				reader.dispose();
			}
		}

		private static @Nullable Element child(@Nullable IIOMetadata metadata, String name) {
			if (metadata == null) {
				return null;
			}
			NodeList found = ((Element) metadata.getAsTree(metadata.getNativeMetadataFormatName())).getElementsByTagName(name);
			return found.getLength() == 0 ? null : (Element) found.item(0);
		}

		private static int number(@Nullable Element element, String attribute) {
			try {
				return element == null ? 0 : Integer.parseInt(element.getAttribute(attribute));
			} catch (NumberFormatException e) {
				return 0;
			}
		}

		private static BufferedImage copy(BufferedImage image) {
			BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
			Graphics2D pen = copy.createGraphics();
			pen.drawImage(image, 0, 0, null);
			pen.dispose();
			return copy;
		}

		/** Smaller, smoothly (by halves, then the rest); never bigger: small pictures keep their crisp pixels. */
		private static BufferedImage shrink(BufferedImage image, int target) {
			int width = image.getWidth();
			int height = image.getHeight();
			while (width > target) {
				int nextWidth = Math.max(target, (width + 1) / 2);
				int nextHeight = Math.max(1, (int) Math.round(height * (double) nextWidth / width));
				BufferedImage next = new BufferedImage(nextWidth, nextHeight, BufferedImage.TYPE_INT_ARGB);
				Graphics2D pen = next.createGraphics();
				pen.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				pen.drawImage(image, 0, 0, nextWidth, nextHeight, null);
				pen.dispose();
				image = next;
				width = nextWidth;
				height = nextHeight;
			}
			return image;
		}

		/**
		 * A video, over and over: ffmpeg writes its frames as PPM pictures, each of which says its own size. A file
		 * in a mod's jar is copied out first, as ffmpeg has to move about in it.
		 */
		private void video() throws IOException, InterruptedException {
			Path file = media.path();
			Path copied = null;
			try {
				if (file == null) {
					file = copied = Files.createTempFile("orbit-settings-api", "." + media.extension());
					try (InputStream in = open()) {
						Files.copy(in, copied, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
					}
				}
				ProcessBuilder ffmpeg = VideoProgram.get().process(List.of("-nostdin", "-v", "error", "-protocol_whitelist", "file,pipe", "-stream_loop", "-1", "-i", file.toString(),
					"-an", "-vf", "fps=" + VIDEO_FPS + ",scale='min(" + target + ",iw)':-2:flags=bicubic", "-f", "image2pipe", "-c:v", "ppm", "pipe:1"));
				if (ffmpeg == null) {
					state = State.NEEDS_FFMPEG;
					return;
				}
				Process running = ffmpeg.redirectError(ProcessBuilder.Redirect.DISCARD).start();
				process = running;
				if (stopped) {
					return;
				}
				try (DataInputStream in = new DataInputStream(new BufferedInputStream(running.getInputStream(), 1 << 16))) {
					byte[] rgb = new byte[0];
					for (long number = 0; !stopped; number++) {
						if (!word(in).equals("P6")) {
							throw new IOException("ffmpeg wrote something else than pictures");
						}
						int width = Integer.parseInt(word(in));
						int height = Integer.parseInt(word(in));
						word(in);
						check(width, height);
						if (rgb.length != width * height * 3) {
							rgb = new byte[width * height * 3];
						}
						in.readFully(rgb);
						byte[] rgba = new byte[width * height * 4];
						for (int from = 0, to = 0; from < rgb.length; ) {
							rgba[to++] = rgb[from++];
							rgba[to++] = rgb[from++];
							rgba[to++] = rgb[from++];
							rgba[to++] = -1;
						}
						// (A third of a tenth of a second: 33, 33, then 34 milliseconds.)
						give(new Frame(width, height, rgba, (number + 1) * 1000 / VIDEO_FPS - number * 1000 / VIDEO_FPS));
					}
				} catch (EOFException e) {
					if (state != State.SHOWING) {
						throw new IOException("ffmpeg cannot read it");
					}
				} finally {
					running.destroyForcibly();
					running.waitFor(2, TimeUnit.SECONDS);
				}
			} finally {
				if (copied != null) {
					try {
						Files.deleteIfExists(copied);
					} catch (IOException e) {
						copied.toFile().deleteOnExit();
					}
				}
			}
		}

		/** The next word of a PPM picture's header, and the one space after it. */
		private static String word(DataInputStream in) throws IOException {
			StringBuilder word = new StringBuilder();
			for (int c = in.readUnsignedByte(); !Character.isWhitespace(c); c = in.readUnsignedByte()) {
				word.append((char) c);
				if (word.length() > 16) {
					throw new IOException("ffmpeg wrote something else than pictures");
				}
			}
			return word.toString();
		}
	}
}
