package dev.orbit.cosmetic.common.audio;

/**
 * Sound on its way from a source to the mix: 48 kHz, 16-bit, left and right. The source fills it as sound comes, the
 * mix takes the same amount of time again and again; what is missing is silence, and what piles up (two clocks are
 * never the same) is dropped. Safe from any thread.
 */
public final class AudioBuffer {
	private static final int RATE = 48_000;
	/** Sound waiting before it is first heard, so a late piece leaves no gap. */
	private static final int PRIME = RATE * 40 / 1000;
	private static final int MOST = RATE * 250 / 1000;
	private final short[] samples = new short[RATE * 2];
	private int start;
	private int frames;
	private boolean primed;
	private float peak;

	/** Little-endian 16-bit stereo, as the system's tools give it. */
	public synchronized void add(byte[] data, int length) {
		for (int i = 0; i + 4 <= length; i += 4) {
			short left = (short) (data[i] & 0xFF | data[i + 1] << 8);
			short right = (short) (data[i + 2] & 0xFF | data[i + 3] << 8);
			int at = (start + frames) % RATE * 2;
			samples[at] = left;
			samples[at + 1] = right;
			if (frames < RATE) {
				frames++;
			} else {
				start = (start + 1) % RATE;
			}
			peak = Math.max(peak, Math.max(Math.abs(left), Math.abs(right)) / 32768F);
		}
		if (frames > MOST) {
			int drop = frames - PRIME;
			start = (start + drop) % RATE;
			frames -= drop;
		}
	}

	/** Adds the next {@code count} frames to a mix. */
	public synchronized void take(float[] sum, int count, float volume) {
		if (!primed) {
			if (frames < PRIME) {
				return;
			}
			primed = true;
		}
		int taken = Math.min(count, frames);
		for (int i = 0; i < taken; i++) {
			int at = (start + i) % RATE * 2;
			sum[i * 2] += samples[at] * volume;
			sum[i * 2 + 1] += samples[at + 1] * volume;
		}
		start = (start + taken) % RATE;
		frames -= taken;
		if (frames == 0) {
			primed = false;
		}
	}

	/** How loud it has been since last asked, 0 to 1. */
	public synchronized float peak() {
		float was = peak;
		peak = 0;
		return was;
	}
}
