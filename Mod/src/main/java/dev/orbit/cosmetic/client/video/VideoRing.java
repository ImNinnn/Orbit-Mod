package dev.orbit.cosmetic.client.video;

import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * The last part of what the encoder made, in pieces that each start with a keyframe, kept outside Java's heap (the
 * game's memory setting does not have to cover it). Only called holding the capture's lock, except for a piece's own
 * reference count.
 */
final class VideoRing {
	/** More is not kept, however long the replay is set to. */
	private static final long MOST = 512L << 20;
	private static final int BLOCK = 256 << 10;

	/** A keyframe and the pictures up to the next. */
	static final class Piece {
		final long frame;
		private final List<ByteBuffer> blocks = new ArrayList<>();
		private int size;
		private int users = 1;

		Piece(long frame) {
			this.frame = frame;
		}

		private void add(byte[] data, int offset, int length) {
			while (length > 0) {
				ByteBuffer last = blocks.isEmpty() ? null : blocks.get(blocks.size() - 1);
				if (last == null || !last.hasRemaining()) {
					last = MemoryUtil.memAlloc(BLOCK);
					blocks.add(last);
				}
				int part = Math.min(length, last.remaining());
				last.put(data, offset, part);
				offset += part;
				length -= part;
				size += part;
			}
		}

		synchronized void use() {
			users++;
		}

		synchronized void release() {
			if (--users == 0) {
				blocks.forEach(MemoryUtil::memFree);
				blocks.clear();
			}
		}

		/** Writes the first {@code length} bytes (what it held when it was taken). */
		void write(OutputStream out, int length) throws IOException {
			byte[] part = new byte[64 << 10];
			int left = length;
			for (int b = 0; left > 0; b++) {
				ByteBuffer block;
				synchronized (this) {
					block = blocks.get(b).duplicate();
				}
				block.clear();
				block.limit(Math.min(left, BLOCK));
				while (block.hasRemaining()) {
					int n = Math.min(part.length, block.remaining());
					block.get(part, 0, n);
					out.write(part, 0, n);
					left -= n;
				}
			}
		}

		int size() {
			return size;
		}
	}

	private final Deque<Piece> pieces = new ArrayDeque<>();
	private long bytes;

	/** The next packet; {@code newPiece}: it starts a piece, with this frame. */
	void add(byte[] data, int offset, int length, boolean newPiece, long frame, long keepFrames) {
		if (newPiece) {
			pieces.add(new Piece(frame));
			// The oldest go while the rest is still long enough.
			while (pieces.size() > 1 && (secondFrame() <= frame - keepFrames || bytes > MOST)) {
				Piece old = pieces.poll();
				bytes -= old.size;
				old.release();
			}
		}
		Piece last = pieces.peekLast();
		if (last != null) {
			last.add(data, offset, length);
			bytes += length;
		}
	}

	private long secondFrame() {
		var iterator = pieces.iterator();
		iterator.next();
		return iterator.next().frame;
	}

	Piece last() {
		return pieces.peekLast();
	}

	/** The pieces from the one that holds this frame on, kept until released. */
	List<Piece> from(long frame) {
		List<Piece> out = new ArrayList<>();
		for (Piece piece : pieces) {
			if (piece.frame <= frame) {
				out.clear();
			}
			out.add(piece);
		}
		out.forEach(Piece::use);
		return out;
	}

	void close() {
		pieces.forEach(Piece::release);
		pieces.clear();
		bytes = 0;
	}
}
