package dev.orbit.cosmetic.common.armor;

/**
 * A group of a cosmetic that is armor: it (and every group inside it) only shows while the wearer has something
 * in {@code slot}, drawn with the texture named for that armor's material (see {@link ArmorTextures}).
 *
 * @param bone the group (index in the model's bones)
 * @param hideVanilla whether Minecraft's own piece in that slot is hidden while the cosmetic is worn
 */
public record ArmorPart(int bone, ArmorSlot slot, boolean hideVanilla) {
	/** Armor parts one cosmetic may have. */
	public static final int MAX_PER_COSMETIC = 64;
}
