package dev.orbit.cosmetic.client.video;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.cosmetic.common.video.Ffmpeg;
import dev.orbit.cosmetic.common.video.SoundMixer;
import dev.orbit.cosmetic.common.video.VideoEdit;
import dev.orbit.cosmetic.common.video.VideoFit;
import dev.orbit.cosmetic.common.video.VideoInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Plays a video file in Orbit: ffmpeg decodes its picture and sound, the picture is a texture that {@link #frame}
 * keeps up to date, the sound goes to the game's own sound output. The sound's clock is the time (or the computer's,
 * for silent videos). Made, drawn and closed on the render thread; decoding has threads of its own.
 */
public final class VideoPlayer implements AutoCloseable {
	private record Picture(byte[] pixels, long millis) {
	}

	private static int nextTexture;
	private final Path file;
	private final int maxSize;
	private final boolean silent;
	private @Nullable VideoInfo info;
	private volatile @Nullable VideoInfo readInfo;
	private volatile boolean failed;
	private int width;
	private int height;
	private @Nullable Identifier texture;
	private @Nullable OrbitImage image;
	private boolean shownOnce;
	private @Nullable Run run;
	private boolean playing;
	private boolean loop;
	private float volume;
	/** The part played, in milliseconds; to = -1: to the end. */
	private long from;
	private long to = -1;
	/** Where it is while nothing decodes. */
	private long stoppedAt;
	private boolean closed;

	/**
	 * @param maxSize the picture's longer side at most, in pixels
	 * @param silent without its sound
	 */
	public VideoPlayer(Path file, int maxSize, boolean silent) {
		this.file = file;
		this.maxSize = maxSize;
		this.silent = silent;
		this.volume = OrbitClient.get().config().videoVolume;
		Util.ioPool().execute(() -> {
			try {
				readInfo = VideoTools.required().info(file);
				failed = readInfo == null;
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.debug("Video: could not read {}: {}", file, e.toString());
				failed = true;
			}
		});
	}

	/** Its length, size and sound, once read. */
	public @Nullable VideoInfo info() {
		return info;
	}

	public boolean failed() {
		return failed;
	}

	public boolean playing() {
		return playing;
	}

	public void loop(boolean value) {
		loop = value;
	}

	public void volume(float value) {
		volume = value;
		if (run != null) {
			run.volume(value);
		}
	}

	/** Plays only this part (milliseconds). */
	public void range(long start, long end) {
		from = start;
		to = end;
	}

	private long end() {
		return info == null ? 0 : to < 0 ? info.millis() : Math.min(to, info.millis());
	}

	public void play() {
		if (!playing) {
			playing = true;
			if (position() >= end() - 30 || position() < from) {
				seek(from);
			} else if (run != null) {
				run.pause(false);
			}
		}
	}

	public void pause() {
		if (playing) {
			playing = false;
			if (run != null) {
				run.pause(true);
			}
		}
	}

	public void toggle() {
		if (playing) {
			pause();
		} else {
			play();
		}
	}

	/** Where it is, in milliseconds. */
	public long position() {
		return run == null ? stoppedAt : Math.min(run.position(), Math.max(end(), from));
	}

	/** Goes to a time (milliseconds). */
	public void seek(long millis) {
		stoppedAt = Math.max(0, millis);
		if (run != null) {
			run.close();
			run = null;
		}
		if (info != null && !closed) {
			run = new Run(stoppedAt);
			if (!playing) {
				run.pause(true);
			}
		}
	}

	/** The picture to draw now (null while it loads). Render thread, every frame it is shown. */
	public @Nullable Identifier frame() {
		if (closed) {
			return null;
		}
		if (info == null) {
			info = readInfo;
			if (info == null) {
				return null;
			}
			double scale = Math.min(1, maxSize / (double) Math.max(info.width(), info.height()));
			width = VideoFit.even((int) Math.round(info.width() * scale));
			height = VideoFit.even((int) Math.round(info.height() * scale));
			seek(stoppedAt);
		}
		if (run != null) {
			Picture due = run.due(playing || !shownOnce);
			if (due != null) {
				show(due);
				run.recycle(due);
			}
			if (playing && (run.ended() || run.position() >= end())) {
				if (loop) {
					seek(from);
				} else {
					stoppedAt = end();
					pause();
				}
			}
		}
		return shownOnce ? texture : null;
	}

	private void show(Picture picture) {
		if (image == null) {
			image = OrbitImage.create(width, height);
			texture = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "video/" + nextTexture++);
			image.setRgba(picture.pixels);
			OrbitTextures.register(texture, "Orbit video", image.copy());
		} else if (texture != null) {
			image.setRgba(picture.pixels);
			OrbitTextures.update(texture, image);
		}
		shownOnce = true;
	}

	public int width() {
		return width;
	}

	public int height() {
		return height;
	}

	@Override
	public void close() {
		if (closed) {
			return;
		}
		closed = true;
		if (run != null) {
			run.close();
			run = null;
		}
		if (texture != null) {
			OrbitTextures.release(texture);
		}
		if (image != null) {
			image.close();
		}
	}

	// ---------------------------------------------------------------- decoding from one time on

	/** Decodes from a time to the end; a seek starts another. */
	private final class Run {
		private final long start;
		private final double fps;
		private final ArrayBlockingQueue<Picture> pictures = new ArrayBlockingQueue<>(4);
		private final ArrayBlockingQueue<byte[]> free = new ArrayBlockingQueue<>(8);
		private volatile @Nullable Process pictureProcess;
		private volatile @Nullable Process soundProcess;
		private volatile boolean stopped;
		private volatile boolean picturesEnded;
		private volatile boolean paused;
		private final @Nullable Speaker speaker;
		/** The computer's clock, for silent videos and after the sound ended. */
		private long clockMillis;
		private long clockAt;
		private boolean clockRuns;

		Run(long start) {
			this.start = start;
			this.fps = Math.max(1, Math.min(60, info.fps()));
			this.clockMillis = start;
			this.speaker = info.sound() && !silent ? Speaker.open(volume) : null;
			thread("Orbit video", this::decodePictures);
			if (speaker != null) {
				thread("Orbit video sound", this::decodeSound);
			}
		}

		private void thread(String name, Runnable work) {
			Thread thread = new Thread(work, name);
			thread.setDaemon(true);
			thread.start();
		}

		private List<String> input() {
			List<String> arguments = new ArrayList<>(List.of("-nostdin", "-v", "error"));
			arguments.addAll(Ffmpeg.INPUT);
			if (start > 0) {
				arguments.addAll(List.of("-ss", VideoEdit.seconds(start)));
			}
			arguments.addAll(List.of("-i", file.toString()));
			return arguments;
		}

		private void decodePictures() {
			try {
				Ffmpeg ffmpeg = VideoTools.required();
				List<String> arguments = input();
				arguments.addAll(List.of("-an", "-vf", "fps=" + fps + ",scale=" + width + ":" + height + ":flags=fast_bilinear", "-f", "rawvideo", "-pix_fmt", "rgba", "pipe:1"));
				Process process = ffmpeg.process(arguments).redirectError(ProcessBuilder.Redirect.DISCARD).start();
				pictureProcess = process;
				try (DataInputStream in = new DataInputStream(process.getInputStream())) {
					for (long number = 0; !stopped; number++) {
						byte[] pixels = free.poll();
						if (pixels == null) {
							pixels = new byte[width * height * 4];
						}
						in.readFully(pixels);
						Picture picture = new Picture(pixels, start + Math.round(number * 1000 / fps));
						while (!stopped && !pictures.offer(picture, 100, TimeUnit.MILLISECONDS)) {
							// paused, or ahead
						}
					}
				} catch (EOFException e) {
					picturesEnded = true;
				} finally {
					process.destroyForcibly();
				}
			} catch (IOException e) {
				picturesEnded = true;
				if (!stopped) {
					OrbitClient.LOGGER.debug("Video: {}", e.toString());
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}

		private void decodeSound() {
			try {
				Ffmpeg ffmpeg = VideoTools.required();
				List<String> arguments = input();
				arguments.addAll(List.of("-vn", "-f", "s16le", "-ar", Integer.toString(SoundMixer.RATE), "-ac", "2", "pipe:1"));
				Process process = ffmpeg.process(arguments).redirectError(ProcessBuilder.Redirect.DISCARD).start();
				soundProcess = process;
				try (InputStream in = process.getInputStream()) {
					while (!stopped) {
						byte[] block = in.readNBytes(SoundMixer.RATE / 10 * 4);
						if (block.length == 0) {
							break;
						}
						while (!stopped && !speaker.add(block, paused)) {
							Thread.sleep(15);
						}
					}
					// Plays what is left.
					while (!stopped && !speaker.finished(paused)) {
						Thread.sleep(30);
					}
				} finally {
					process.destroyForcibly();
					speaker.close();
				}
			} catch (IOException e) {
				speaker.close();
			} catch (InterruptedException e) {
				speaker.close();
				Thread.currentThread().interrupt();
			}
		}

		synchronized long position() {
			if (speaker != null && speaker.heard() && !speaker.done()) {
				// The sound leads; the computer's clock follows, to go on from there.
				clockMillis = start + speaker.millis();
				clockAt = System.nanoTime();
				clockRuns = !paused;
				return clockMillis;
			}
			return clockRuns && !paused ? clockMillis + (System.nanoTime() - clockAt) / 1_000_000 : clockMillis;
		}

		synchronized void pause(boolean value) {
			long now = position();
			paused = value;
			clockMillis = now;
			clockAt = System.nanoTime();
			if (value) {
				clockRuns = false;
			} else if (!pictures.isEmpty()) {
				clockRuns = true;
			}
			if (speaker != null) {
				speaker.pause(value);
			}
		}

		/** The newest picture that is due (earlier ones are skipped); null when the one shown stays. */
		@Nullable Picture due(boolean wanted) {
			if (!wanted) {
				return null;
			}
			Picture due = null;
			Picture first = pictures.peek();
			if (first != null && !paused) {
				synchronized (this) {
					// Time starts with the first picture (and the sound, where there is some).
					if (!clockRuns && (speaker == null || speaker.done())) {
						clockRuns = true;
						clockAt = System.nanoTime();
					}
				}
			}
			long now = position();
			while (first != null && (first.millis <= now || first.millis == start)) {
				if (due != null) {
					recycle(due);
				}
				due = pictures.poll();
				first = pictures.peek();
				if (first != null && first.millis == start) {
					break;
				}
			}
			return due;
		}

		void recycle(Picture picture) {
			free.offer(picture.pixels);
		}

		boolean ended() {
			return picturesEnded && pictures.isEmpty() && (speaker == null || speaker.done() || position() >= end());
		}

		void volume(float value) {
			if (speaker != null) {
				speaker.volume(value);
			}
		}

		void close() {
			stopped = true;
			Process picture = pictureProcess;
			if (picture != null) {
				picture.destroyForcibly();
			}
			Process sound = soundProcess;
			if (sound != null) {
				sound.destroyForcibly();
			}
			if (speaker != null) {
				speaker.close();
			}
		}
	}

	/** Sound played through the game's own output (OpenAL), a tenth of a second at a time. Safe from any thread. */
	private static final class Speaker {
		private static final int MOST_QUEUED = 4;
		private final int source;
		private final long context;
		private long playedFrames;
		private final java.util.Map<Integer, Integer> framesOf = new java.util.HashMap<>();
		private boolean heard;
		private boolean closed;

		private Speaker(int source, long context) {
			this.source = source;
			this.context = context;
		}

		/** Null when the game's sound is off. */
		static @Nullable Speaker open(float volume) {
			try {
				long context = ALC10.alcGetCurrentContext();
				if (context == 0) {
					return null;
				}
				AL10.alGetError();
				int source = AL10.alGenSources();
				if (AL10.alGetError() != AL10.AL_NO_ERROR) {
					return null;
				}
				AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
				AL10.alSourcef(source, AL10.AL_GAIN, volume);
				return new Speaker(source, context);
			} catch (IllegalStateException e) {
				return null;
			}
		}

		/** The game restarted its sound output: this source is gone with it. */
		private boolean gone() {
			return closed || ALC10.alcGetCurrentContext() != context;
		}

		/** Queues a block; false when enough waits already. */
		synchronized boolean add(byte[] block, boolean paused) {
			if (gone()) {
				return true;
			}
			release();
			if (framesOf.size() >= MOST_QUEUED) {
				keepPlaying(paused);
				return false;
			}
			java.nio.ShortBuffer samples = org.lwjgl.system.MemoryUtil.memAllocShort(block.length / 2);
			try {
				for (int i = 0; i + 1 < block.length; i += 2) {
					samples.put((short) (block[i] & 0xFF | block[i + 1] << 8));
				}
				samples.flip();
				int buffer = AL10.alGenBuffers();
				AL10.alBufferData(buffer, AL10.AL_FORMAT_STEREO16, samples, SoundMixer.RATE);
				AL10.alSourceQueueBuffers(source, buffer);
				framesOf.put(buffer, block.length / 4);
			} finally {
				org.lwjgl.system.MemoryUtil.memFree(samples);
			}
			if (framesOf.size() >= 2) {
				keepPlaying(paused);
			}
			return true;
		}

		private void keepPlaying(boolean paused) {
			if (!paused && AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) {
				AL10.alSourcePlay(source);
				heard = true;
			}
		}

		private void release() {
			for (int done = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED); done > 0; done--) {
				int buffer = AL10.alSourceUnqueueBuffers(source);
				playedFrames += framesOf.getOrDefault(buffer, 0);
				framesOf.remove(buffer);
				AL10.alDeleteBuffers(buffer);
			}
		}

		/** Everything queued was heard. */
		synchronized boolean finished(boolean paused) {
			if (gone()) {
				return true;
			}
			release();
			if (framesOf.isEmpty()) {
				return true;
			}
			keepPlaying(paused);
			return false;
		}

		synchronized boolean heard() {
			return heard;
		}

		synchronized boolean done() {
			return gone();
		}

		synchronized long millis() {
			return gone() ? playedFrames * 1000 / SoundMixer.RATE : (playedFrames + AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET)) * 1000 / SoundMixer.RATE;
		}

		synchronized void pause(boolean value) {
			if (!gone() && heard) {
				if (value) {
					AL10.alSourcePause(source);
				} else {
					AL10.alSourcePlay(source);
				}
			}
		}

		synchronized void volume(float value) {
			if (!gone()) {
				AL10.alSourcef(source, AL10.AL_GAIN, value);
			}
		}

		synchronized void close() {
			if (gone()) {
				closed = true;
				return;
			}
			AL10.alSourceStop(source);
			release();
			closed = true;
			AL10.alDeleteSources(source);
			framesOf.keySet().forEach(AL10::alDeleteBuffers);
			framesOf.clear();
		}
	}
}
