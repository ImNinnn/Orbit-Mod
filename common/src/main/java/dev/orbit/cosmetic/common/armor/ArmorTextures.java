package dev.orbit.cosmetic.common.armor;

import dev.orbit.cosmetic.common.model.TextureData;

import java.util.List;
import java.util.Locale;

/**
 * The textures armor parts are drawn with, found by name (any case, with or without {@code .png}):
 * {@code armor_<material>} or {@code <material>_armor} (Figura models often use the second) for each armor
 * material ({@code armor_diamond}, {@code gold_armor}...), {@code armor_default} for armor no texture is named
 * for, {@code armor_leather_overlay} drawn untinted over dyed leather, and {@code elytra} for elytra parts.
 * Minecraft's own armor file names ({@code diamond_layer_1}, {@code diamond_layer_2}) work too.
 *
 * <p>Armor trims: {@code trim_<pattern>} (or {@code <pattern>_trim}), with the pattern as Minecraft names it
 * ({@code trim_sentry}, {@code trim_coast}, a modded pattern's name), is drawn over the armor tinted with the trim
 * material's colour, as Minecraft's grey trim textures are; {@code trim_<pattern>_<material>} ({@code trim_sentry_gold})
 * is drawn as painted for that material. A pattern no texture is named for uses the first trim texture.
 */
public final class ArmorTextures {
	/** The key of {@code armor_default}. */
	public static final String DEFAULT = "default";
	/** The key of {@code armor_leather_overlay}. */
	public static final String LEATHER_OVERLAY = "leather_overlay";
	/** The key of {@code elytra}, and the material an elytra is reported as. */
	public static final String ELYTRA = "elytra";
	public static final String LEATHER = "leather";

	private ArmorTextures() {
	}

	/**
	 * The material key a texture name stands for ({@code diamond}, {@link #DEFAULT}, {@link #LEATHER_OVERLAY},
	 * {@link #ELYTRA}...), or null when it is not an armor texture.
	 */
	public static String key(String textureName) {
		if (textureName == null) {
			return null;
		}
		String name = textureName.trim().toLowerCase(Locale.ROOT);
		if (name.endsWith(".png")) {
			name = name.substring(0, name.length() - 4);
		}
		if (name.equals(ELYTRA)) {
			return ELYTRA;
		}
		if (name.equals("armor_leather_overlay") || name.equals("leather_armor_overlay") || name.matches("leather_layer_[12]_overlay")) {
			return LEATHER_OVERLAY;
		}
		String material = null;
		if (name.matches(".+_layer_[12]")) {
			material = name.substring(0, name.length() - 8);
		} else if (name.startsWith("armor_") && name.length() > 6) {
			material = name.substring(6);
		} else if (name.endsWith("_armor") && name.length() > 6) {
			material = name.substring(0, name.length() - 6);
		}
		return material == null ? null : material(material);
	}

	/**
	 * The key of a material as the game names it (an equipment asset or armor material, with or without its
	 * namespace): vanilla's names, with {@code golden} as {@code gold} and {@code turtle_scute} as {@code turtle}.
	 */
	public static String material(String gameName) {
		String name = gameName.trim().toLowerCase(Locale.ROOT);
		int colon = name.indexOf(':');
		if (colon >= 0) {
			name = name.substring(colon + 1);
		}
		return switch (name) {
			case "golden" -> "gold";
			case "turtle_scute", "scute" -> "turtle";
			case "chain" -> "chainmail";
			default -> name;
		};
	}

	/** What a trim texture's name stands for ({@code sentry}, {@code sentry_gold}), or null when it is not one. */
	public static String trimKey(String textureName) {
		if (textureName == null) {
			return null;
		}
		String name = textureName.trim().toLowerCase(Locale.ROOT);
		if (name.endsWith(".png")) {
			name = name.substring(0, name.length() - 4);
		}
		if (name.startsWith("trim_") && name.length() > 5) {
			return name.substring(5);
		}
		if (name.endsWith("_trim") && name.length() > 5) {
			return name.substring(0, name.length() - 5);
		}
		return null;
	}

	/**
	 * The texture for a trim: {@code trim_<pattern>_<material>} as painted, else {@code trim_<pattern>}, else the
	 * first trim texture (both tinted). Returns the index (or -1 when the model has no trim texture) and whether it
	 * is tinted, as {@code index * 2 + (tinted ? 1 : 0)}; -1 for none.
	 */
	public static int findTrim(List<TextureData> textures, String pattern, String material) {
		int named = -1;
		int first = -1;
		for (int i = 0; i < textures.size(); i++) {
			String key = trimKey(textures.get(i).name());
			if (key == null) {
				continue;
			}
			if (material != null && key.equals(pattern + "_" + material)) {
				return i * 2;
			}
			if (key.equals(pattern) && named < 0) {
				named = i;
			}
			if (first < 0) {
				first = i;
			}
		}
		int found = named >= 0 ? named : first;
		return found < 0 ? -1 : found * 2 + 1;
	}

	/** The materials the model has textures for (armor_diamond...: diamond), in model order, without the special ones. */
	public static List<String> materials(List<TextureData> textures) {
		List<String> result = new java.util.ArrayList<>();
		for (TextureData texture : textures) {
			String key = key(texture.name());
			if (key != null && !key.equals(DEFAULT) && !key.equals(LEATHER_OVERLAY) && !key.equals(ELYTRA) && !result.contains(key)) {
				result.add(key);
			}
		}
		return result;
	}

	/** The trim patterns the model has textures for ({@code trim_sentry_gold}: sentry_gold), in model order. */
	public static List<String> trims(List<TextureData> textures) {
		List<String> result = new java.util.ArrayList<>();
		for (TextureData texture : textures) {
			String key = trimKey(texture.name());
			if (key != null && !result.contains(key)) {
				result.add(key);
			}
		}
		return result;
	}

	/** The index of the model's texture for this key, or -1. */
	public static int find(List<TextureData> textures, String key) {
		for (int i = 0; i < textures.size(); i++) {
			if (key.equals(key(textures.get(i).name()))) {
				return i;
			}
		}
		return -1;
	}
}
