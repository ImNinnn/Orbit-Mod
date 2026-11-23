package dev.orbit.cosmetic.common.content;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * What identifies an installed file on the sources: its SHA-1 (Modrinth, Gravity) and CurseForge's fingerprint
 * (MurmurHash2 with seed 1 over the file without its whitespace bytes: tab, line feed, carriage return, space).
 */
public record FileHashes(String sha1, long curseFingerprint) {
	public static FileHashes of(byte[] data) {
		try {
			return new FileHashes(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data)), curseFingerprint(data));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	static long curseFingerprint(byte[] data) {
		int length = 0;
		for (byte b : data) {
			if (!isWhitespace(b)) {
				length++;
			}
		}
		final int m = 0x5bd1e995;
		int h = 1 ^ length;
		int k = 0;
		int shift = 0;
		for (byte b : data) {
			if (isWhitespace(b)) {
				continue;
			}
			k |= (b & 0xFF) << shift;
			shift += 8;
			if (shift == 32) {
				k *= m;
				k ^= k >>> 24;
				k *= m;
				h *= m;
				h ^= k;
				k = 0;
				shift = 0;
			}
		}
		if (shift > 0) {
			h ^= k;
			h *= m;
		}
		h ^= h >>> 13;
		h *= m;
		h ^= h >>> 15;
		return h & 0xFFFFFFFFL;
	}

	private static boolean isWhitespace(byte b) {
		return b == 9 || b == 10 || b == 13 || b == 32;
	}
}
