package dev.orbit.cosmetic.common.video;

/**
 * Which frame of a steady frame rate it is time for: the game draws whenever it can, the video wants exactly so many
 * frames a second. A frame is taken when a new number is due; numbers that were missed are filled with the frame
 * before, so the video always lasts as long as the recording did.
 */
public final class FrameClock {
	private final long startNanos;
	private final int fps;
	private long last = -1;

	public FrameClock(long startNanos, int fps) {
		this.startNanos = startNanos;
		this.fps = fps;
	}

	/** The number due at this time. */
	public long at(long nanos) {
		return Math.max(0, (long) ((nanos - startNanos) / 1_000_000_000.0 * fps));
	}

	/** The number of the frame to take now, or -1 when the last one taken is still current. */
	public long due(long nanos) {
		long number = at(nanos);
		if (number <= last) {
			return -1;
		}
		last = number;
		return number;
	}
}
