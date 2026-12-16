package dev.orbit.cosmetic.common.armor;

/**
 * A group of a cosmetic that is armor: it (and every group inside it) only shows while the wearer has something
 * in {@code slot}, drawn with the texture named for that armor's material (see {@link ArmorTextures}). It can be a
 * single element (cube or mesh) instead: then only that element is armor, moving with its group as before.
 *
 * @param bone the group (index in the model's bones); for an element, the group it is in
 * @param hideVanilla whether Minecraft's own piece in that slot is hidden while the cosmetic is worn
 * @param element the element (index in the model's elements), or -1 for the whole group
 */
public record ArmorPart(int bone, ArmorSlot slot, boolean hideVanilla, int element) {
	/** Armor parts one cosmetic may have. */
	public static final int MAX_PER_COSMETIC = 64;

	public ArmorPart(int bone, ArmorSlot slot, boolean hideVanilla) {
		this(bone, slot, hideVanilla, -1);
	}

	/** What it is armor for as one number: the group's index, or for an element the group count plus its index. */
	public int unit(int boneCount) {
		return element < 0 ? bone : boneCount + element;
	}
}
