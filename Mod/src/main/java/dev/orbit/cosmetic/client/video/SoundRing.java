package dev.orbit.cosmetic.client.video;

import dev.orbit.cosmetic.common.video.SoundMixer;

/** The last part of the mixed sound (16-bit stereo), counted from the capture's start. Holding the capture's lock. */
final class SoundRing {
	private short[] samples;
	private final int capacity;
	private long end;

	SoundRing(int seconds) {
		capacity = seconds * SoundMixer.RATE;
		samples = new short[capacity * 2];
	}

	void add(short[] mixed) {
		for (int i = 0; i < mixed.length; i += 2, end++) {
			int at = (int) (end % capacity) * 2;
			samples[at] = mixed[i];
			samples[at + 1] = mixed[i + 1];
		}
	}

	long end() {
		return end;
	}

	/** The frames from {@code from} to {@code to} as bytes; silence for what is not held any more. */
	byte[] bytes(long from, long to) {
		byte[] out = new byte[(int) Math.max(0, to - from) * 4];
		for (long frame = Math.max(from, Math.max(0, end - capacity)); frame < Math.min(to, end); frame++) {
			int at = (int) (frame % capacity) * 2;
			int o = (int) (frame - from) * 4;
			out[o] = (byte) samples[at];
			out[o + 1] = (byte) (samples[at] >> 8);
			out[o + 2] = (byte) samples[at + 1];
			out[o + 3] = (byte) (samples[at + 1] >> 8);
		}
		return out;
	}
}
