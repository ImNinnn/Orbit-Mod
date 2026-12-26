package dev.orbit.cosmetic.common.map;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The names of everything the map shows (block states as "minecraft:oak_log[axis=y]", biomes), each as a small number
 * while the game runs. Files and other players get the names, so a map outlives Minecraft versions and mods. 0 is
 * nothing. Any thread.
 */
public final class MapPalette {
	public static final MapPalette STATES = new MapPalette();
	public static final MapPalette BIOMES = new MapPalette();

	private static final Pattern NAME = Pattern.compile("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,128}(\\[[a-z0-9_=,]{0,200}])?");

	private final Map<String, Character> numbers = new HashMap<>();
	private final List<String> names = new ArrayList<>(List.of(""));

	/** The number of a name (0 for one that is not valid, or when there are too many). */
	public synchronized char of(String name) {
		Character known = numbers.get(name);
		if (known != null) {
			return known;
		}
		if (names.size() >= 0xFFFF || !NAME.matcher(name).matches()) {
			return 0;
		}
		char number = (char) names.size();
		names.add(name);
		numbers.put(name, number);
		return number;
	}

	public synchronized String name(char number) {
		return number < names.size() ? names.get(number) : "";
	}

	/** "minecraft:oak_log[axis=y]" without its properties. */
	public static String block(String state) {
		int bracket = state.indexOf('[');
		return bracket < 0 ? state : state.substring(0, bracket);
	}

	/** The properties of "minecraft:oak_log[axis=y]". */
	public static Map<String, String> properties(String state) {
		int bracket = state.indexOf('[');
		if (bracket < 0 || !state.endsWith("]")) {
			return Map.of();
		}
		Map<String, String> out = new HashMap<>();
		for (String property : state.substring(bracket + 1, state.length() - 1).split(",")) {
			int equals = property.indexOf('=');
			if (equals > 0) {
				out.put(property.substring(0, equals), property.substring(equals + 1));
			}
		}
		return out;
	}
}
