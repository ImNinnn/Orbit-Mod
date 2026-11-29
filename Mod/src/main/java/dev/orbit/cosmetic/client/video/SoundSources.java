package dev.orbit.cosmetic.client.video;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.audio.AudioBuffer;
import dev.orbit.cosmetic.common.audio.AudioSource;
import dev.orbit.cosmetic.common.audio.AudioSystem;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Microphones and programs being heard: for a recording, or for the levels shown where they are set up. They are only
 * listened to between the two.
 */
public final class SoundSources implements Closeable {
	private static @Nullable AudioSystem system;

	/** One source being heard. */
	public static final class Heard {
		public final AudioSource source;
		final AudioBuffer buffer = new AudioBuffer();
		private @Nullable Closeable open;
		/** Why it is not heard. */
		public volatile @Nullable String problem;
		private boolean closed;

		Heard(AudioSource source) {
			this.source = source;
		}

		public float peak() {
			return buffer.peak();
		}

		private synchronized void opened(Closeable made) throws IOException {
			if (closed) {
				made.close();
			} else {
				open = made;
			}
		}

		private synchronized void close() throws IOException {
			closed = true;
			if (open != null) {
				open.close();
				open = null;
			}
		}
	}

	private final List<Heard> heard = new ArrayList<>();

	/** The system's sound. Blocks the first time (looks for the tools). */
	public static synchronized AudioSystem system() {
		if (system == null) {
			system = AudioSystem.current();
		}
		return system;
	}

	public static SoundSources open(List<AudioSource> sources) {
		SoundSources out = new SoundSources();
		for (AudioSource source : sources) {
			if (!source.on) {
				continue;
			}
			Heard one = new Heard(source);
			out.heard.add(one);
			Util.ioPool().execute(() -> {
				try {
					one.opened(system().open(source, one.buffer));
				} catch (IOException | RuntimeException e) {
					one.problem = String.valueOf(e.getMessage());
					OrbitClient.LOGGER.warn("Recording: {} is not heard: {}", source.name.isEmpty() ? "the microphone" : source.name, e.toString());
				}
			});
		}
		return out;
	}

	public List<Heard> heard() {
		return heard;
	}

	/** Adds the next frames of every source to a mix. */
	void mix(float[] sum, int frames) {
		for (Heard one : heard) {
			one.buffer.take(sum, frames, one.source.volume);
		}
	}

	@Override
	public void close() {
		for (Heard one : heard) {
			Util.ioPool().execute(() -> {
				try {
					one.close();
				} catch (IOException e) {
					// gone already
				}
			});
		}
	}
}
