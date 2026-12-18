package dev.orbit.cosmetic.common.util;

import org.jspecify.annotations.Nullable;

/** Orbit's version numbers, such as 3.4.12 (anything after a + or - is ignored). */
public final class Versions {
	private Versions() {
	}

	/** True when version {@code a} is older than {@code b}; false when either is not a version. */
	public static boolean isOlder(@Nullable String a, @Nullable String b) {
		int[] x = parse(a);
		int[] y = parse(b);
		if (x == null || y == null) {
			return false;
		}
		for (int i = 0; i < 3; i++) {
			if (x[i] != y[i]) {
				return x[i] < y[i];
			}
		}
		return false;
	}

	private static int @Nullable [] parse(@Nullable String version) {
		String core = version == null ? "" : version.split("[+-]", 2)[0];
		String[] parts = core.split("\\.");
		if (parts.length != 3) {
			return null;
		}
		try {
			return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])};
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
