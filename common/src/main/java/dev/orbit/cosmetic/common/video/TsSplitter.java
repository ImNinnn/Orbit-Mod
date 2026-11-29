package dev.orbit.cosmetic.common.video;

/**
 * Reads the MPEG transport stream ffmpeg encodes a recording into, packet by packet, and tells where a video can
 * start: at a keyframe, after the two packets that describe the stream (kept as {@link #header}). Each picture's time
 * gives its number, so the sound can be cut at the same place. Not thread-safe.
 */
public final class TsSplitter {
	public static final int PACKET = 188;

	public interface Sink {
		/** A packet. {@code keyframe}: a video can start here; {@code frame}: the picture that begins here, else -1. */
		void packet(byte[] data, int offset, boolean keyframe, long frame);
	}

	private final int fps;
	private final Sink sink;
	private final byte[] carry = new byte[PACKET];
	private int carried;
	private int pmtPid = -1;
	private int videoPid = -1;
	private byte[] pat = new byte[0];
	private byte[] pmt = new byte[0];
	private long firstTime = -1;

	public TsSplitter(int fps, Sink sink) {
		this.fps = fps;
		this.sink = sink;
	}

	/** The packets a stream cut at a keyframe starts with. */
	public byte[] header() {
		byte[] out = new byte[pat.length + pmt.length];
		System.arraycopy(pat, 0, out, 0, pat.length);
		System.arraycopy(pmt, 0, out, pat.length, pmt.length);
		return out;
	}

	public void feed(byte[] data, int length) {
		int at = 0;
		if (carried > 0) {
			int more = Math.min(PACKET - carried, length);
			System.arraycopy(data, 0, carry, carried, more);
			carried += more;
			at = more;
			if (carried < PACKET) {
				return;
			}
			carried = 0;
			packet(carry, 0);
		}
		for (; at + PACKET <= length; at += PACKET) {
			packet(data, at);
		}
		carried = length - at;
		System.arraycopy(data, at, carry, 0, carried);
	}

	private void packet(byte[] d, int o) {
		if (d[o] != 0x47) {
			throw new IllegalStateException("not a transport stream");
		}
		boolean start = (d[o + 1] & 0x40) != 0;
		int pid = (d[o + 1] & 0x1F) << 8 | d[o + 2] & 0xFF;
		boolean adaptation = (d[o + 3] & 0x20) != 0;
		int payload = o + 4 + (adaptation ? 1 + (d[o + 4] & 0xFF) : 0);
		boolean keyframe = false;
		long frame = -1;
		if (start && pid == 0) {
			pat = java.util.Arrays.copyOfRange(d, o, o + PACKET);
			// The table's header (8 bytes), then the programs: number and PID.
			int program = payload + 1 + (d[payload] & 0xFF) + 8;
			pmtPid = (d[program + 2] & 0x1F) << 8 | d[program + 3] & 0xFF;
		} else if (start && pid == pmtPid) {
			pmt = java.util.Arrays.copyOfRange(d, o, o + PACKET);
			int table = payload + 1 + (d[payload] & 0xFF);
			int info = (d[table + 10] & 0x0F) << 8 | d[table + 11] & 0xFF;
			int stream = table + 12 + info;
			videoPid = (d[stream + 1] & 0x1F) << 8 | d[stream + 2] & 0xFF;
		} else if (start && pid == videoPid && videoPid >= 0 && payload + 14 <= o + PACKET && (d[payload + 7] & 0x80) != 0) {
			keyframe = adaptation && (d[o + 4] & 0xFF) > 0 && (d[o + 5] & 0x40) != 0;
			int p = payload + 9;
			long time = (long) (d[p] >> 1 & 7) << 30 | (d[p + 1] & 0xFFL) << 22 | (d[p + 2] >> 1 & 0x7FL) << 15 | (d[p + 3] & 0xFFL) << 7 | d[p + 4] >> 1 & 0x7FL;
			if (firstTime < 0 && keyframe) {
				firstTime = time;
			}
			if (firstTime >= 0) {
				// 33 bits: they start over after a day. A picture shown before the first one counts as the first.
				long since = time - firstTime & (1L << 33) - 1;
				frame = since > 1L << 32 ? 0 : Math.round(since * fps / 90_000.0);
			}
		}
		sink.packet(d, o, keyframe, frame);
	}
}
