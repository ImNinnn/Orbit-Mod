package dev.orbit.cosmetic.common.armor;

import dev.orbit.cosmetic.common.model.TextureData;

import java.util.List;
import java.util.Locale;

/**
 * The textures armor parts are drawn with, found by name (any case, with or without {@code .png}):
 * {@code armor_<material>} or {@code <material>_armor} (Figura models often use the second) for each armor
 * material ({@code armor_diamond}, {@code gold_armor}...), {@code armor_default} for armor no texture is named
 * for, {@code armor_leather_overlay} drawn untinted over dyed leather, and {@code elytra} for elytra parts.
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
		if (name.equals("armor_leather_overlay") || name.equals("leather_armor_overlay")) {
			return LEATHER_OVERLAY;
		}
		String material = null;
		if (name.startsWith("armor_") && name.length() > 6) {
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
