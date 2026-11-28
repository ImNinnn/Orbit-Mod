package dev.orbit.cosmetic.common.video;

import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Mixes the game's sounds for a recording, the way OpenAL plays them: every playing sound (a voice) has its samples,
 * volume, pitch and place; the listener hears it louder or quieter by distance and left or right by direction. Only
 * the game is heard (nothing else the computer plays), the same on every system. Safe from any thread.
 */
public final class SoundMixer {
	/** Frames a second of the mix: 16-bit stereo. */
	public static final int RATE = 48_000;

	/** Samples of a sound, 16-bit: one value a frame, or two (left, right) for stereo. */
	public record Pcm(short[] samples, int channels, float rate) {
		public int frames() {
			return samples.length / channels;
		}
	}

	/** One sound being played. */
	public static final class Voice {
		private final Deque<Pcm> queue = new ArrayDeque<>();
		private final boolean stream;
		private double frame;
		private boolean playing;
		private boolean looping;
		private boolean relative;
		private boolean attenuated;
		private float gain = 1;
		private float pitch = 1;
		private float maxDistance = 16;
		private float x;
		private float y;
		private float z;
		private float lastLeft = -1;
		private float lastRight = -1;

		/** {@code stream}: played from parts added as it goes (music), not one piece. */
		public Voice(boolean stream) {
			this.stream = stream;
		}
	}

	private final List<Voice> voices = new ArrayList<>();
	private float listenerGain = 1;
	private final float[] listener = new float[3];
	private final float[] forward = {0, 0, -1};
	private final float[] up = {0, 1, 0};

	// ---------------------------------------------------------------- what the game does

	public synchronized void play(Voice voice) {
		if (!voice.playing && !voice.stream) {
			voice.frame = 0;
		}
		voice.playing = true;
		if (!voices.contains(voice)) {
			voices.add(voice);
		}
	}

	public synchronized void pause(Voice voice) {
		voice.playing = false;
	}

	public synchronized void resume(Voice voice) {
		if (voices.contains(voice)) {
			voice.playing = true;
		}
	}

	public synchronized void stop(Voice voice) {
		voice.playing = false;
		voices.remove(voice);
	}

	/** The samples of a sound played in one piece; {@code skip} seconds of it have been heard already. */
	public synchronized void samples(Voice voice, Pcm pcm, double skip) {
		voice.queue.clear();
		voice.queue.add(pcm);
		voice.frame = Math.max(0, skip) * pcm.rate();
		if (voice.looping && pcm.frames() > 0) {
			voice.frame %= pcm.frames();
		}
	}

	/** The next part of a streamed sound. */
	public synchronized void append(Voice voice, Pcm pcm) {
		voice.queue.add(pcm);
	}

	/** Keeps only the last parts of a streamed sound (nothing is being mixed). */
	public synchronized void keepLast(Voice voice, int parts) {
		while (voice.queue.size() > parts) {
			voice.queue.poll();
		}
	}

	public synchronized void place(Voice voice, float x, float y, float z) {
		voice.x = x;
		voice.y = y;
		voice.z = z;
	}

	public synchronized void gain(Voice voice, float gain) {
		voice.gain = gain;
	}

	public synchronized void pitch(Voice voice, float pitch) {
		voice.pitch = pitch;
	}

	public synchronized void looping(Voice voice, boolean looping) {
		voice.looping = looping;
	}

	public synchronized void relative(Voice voice, boolean relative) {
		voice.relative = relative;
	}

	/** Heard less with distance, down to nothing at {@code maxDistance}; 0 or less: the same at every distance. */
	public synchronized void attenuation(Voice voice, float maxDistance) {
		voice.attenuated = maxDistance > 0;
		voice.maxDistance = maxDistance;
	}

	public synchronized void listener(float gain, float[] position, float[] orientation) {
		listenerGain = gain;
		System.arraycopy(position, 0, listener, 0, 3);
		System.arraycopy(orientation, 0, forward, 0, 3);
		System.arraycopy(orientation, 3, up, 0, 3);
	}

	// ---------------------------------------------------------------- the mix

	/** The next {@code frames} frames, left and right in turns. */
	public synchronized short[] mix(int frames) {
		float[] sum = new float[frames * 2];
		voices.removeIf(voice -> !add(voice, sum, frames));
		short[] out = new short[sum.length];
		for (int i = 0; i < sum.length; i++) {
			out[i] = (short) Math.round(Math.max(-32768, Math.min(32767, sum[i])));
		}
		return out;
	}

	/** Adds a voice to the mix; false once it has ended. */
	private boolean add(Voice voice, float[] sum, int frames) {
		if (!voice.playing) {
			return true;
		}
		Pcm pcm = voice.queue.peek();
		if (pcm == null) {
			// Samples still being read, or a stream whose next part has not come yet.
			return true;
		}
		float[] sides = sides(voice, pcm.channels() == 2);
		// From the last block's volumes to this one's, so moving sounds do not crackle.
		float left = voice.lastLeft < 0 ? sides[0] : voice.lastLeft;
		float right = voice.lastRight < 0 ? sides[1] : voice.lastRight;
		float leftStep = (sides[0] - left) / frames;
		float rightStep = (sides[1] - right) / frames;
		voice.lastLeft = sides[0];
		voice.lastRight = sides[1];
		for (int i = 0; i < frames; i++) {
			while (voice.frame >= pcm.frames()) {
				voice.frame -= pcm.frames();
				if (voice.stream) {
					voice.queue.poll();
					Pcm next = voice.queue.peek();
					if (next == null) {
						voice.frame = 0;
						return true;
					}
					pcm = next;
				} else if (!voice.looping || pcm.frames() == 0) {
					voice.playing = false;
					return false;
				}
			}
			int at = (int) voice.frame;
			float part = (float) (voice.frame - at);
			int after = Math.min(at + 1, pcm.frames() - 1);
			short[] samples = pcm.samples();
			float l;
			float r;
			if (pcm.channels() == 2) {
				l = samples[at * 2] * (1 - part) + samples[after * 2] * part;
				r = samples[at * 2 + 1] * (1 - part) + samples[after * 2 + 1] * part;
			} else {
				l = samples[at] * (1 - part) + samples[after] * part;
				r = l;
			}
			sum[i * 2] += l * (left + leftStep * i);
			sum[i * 2 + 1] += r * (right + rightStep * i);
			voice.frame += voice.pitch * pcm.rate() / RATE;
		}
		return true;
	}

	/** How loud the left and right ears hear a voice. */
	private float[] sides(Voice voice, boolean stereo) {
		float x = voice.x;
		float y = voice.y;
		float z = voice.z;
		if (!voice.relative) {
			x -= listener[0];
			y -= listener[1];
			z -= listener[2];
		}
		float distance = (float) Math.sqrt(x * x + y * y + z * z);
		float gain = voice.gain * listenerGain;
		if (voice.attenuated) {
			gain *= Math.max(0, 1 - distance / voice.maxDistance);
		}
		// OpenAL plays stereo sounds as they are, wherever they come from.
		if (stereo || distance < 0.01F) {
			float each = stereo ? gain : gain * 0.7071F;
			return new float[] {each, each};
		}
		float rightX;
		float rightY;
		float rightZ;
		if (voice.relative) {
			rightX = 1;
			rightY = 0;
			rightZ = 0;
		} else {
			rightX = forward[1] * up[2] - forward[2] * up[1];
			rightY = forward[2] * up[0] - forward[0] * up[2];
			rightZ = forward[0] * up[1] - forward[1] * up[0];
		}
		float length = (float) Math.sqrt(rightX * rightX + rightY * rightY + rightZ * rightZ);
		float side = length < 1e-4F ? 0 : (x * rightX + y * rightY + z * rightZ) / (length * distance);
		// Equal power: as loud in all, wherever it is. A little is heard by the far ear too.
		double angle = (side * 0.85 + 1) * Math.PI / 4;
		return new float[] {gain * (float) Math.cos(angle), gain * (float) Math.sin(angle)};
	}

	/** A sound's samples from the game's bytes (little-endian 16-bit, or 8-bit); null for other kinds. */
	public static @Nullable Pcm pcm(byte[] bytes, int bits, int channels, float rate) {
		if (channels < 1 || channels > 2 || bits != 8 && bits != 16) {
			return null;
		}
		short[] samples = new short[bits == 8 ? bytes.length : bytes.length / 2];
		for (int i = 0; i < samples.length; i++) {
			samples[i] = bits == 8 ? (short) ((bytes[i] & 0xFF) - 128 << 8) : (short) (bytes[i * 2] & 0xFF | bytes[i * 2 + 1] << 8);
		}
		return new Pcm(samples, channels, rate);
	}
}
