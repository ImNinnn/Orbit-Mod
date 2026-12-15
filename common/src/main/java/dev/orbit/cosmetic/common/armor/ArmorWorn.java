package dev.orbit.cosmetic.common.armor;

import java.util.Arrays;

/**
 * What a player wears in each {@link ArmorSlot}: the material key (see {@link ArmorTextures#material}; null when
 * the slot holds nothing that counts as armor), the dye colour (RGB, for leather), whether it is enchanted, and its
 * armor trim (pattern, material and the material's colour; null pattern: no trim). Read
 * from the player each frame, or made up by the Armor tab's test buttons.
 */
public final class ArmorWorn {
	/** Minecraft's colour of undyed leather. */
	public static final int UNDYED_LEATHER = 0xA06540;
	/** Nothing worn. */
	public static final ArmorWorn NONE = new ArmorWorn();

	private final String[] materials = new String[ArmorSlot.count()];
	private final int[] dyes = new int[ArmorSlot.count()];
	private final boolean[] glints = new boolean[ArmorSlot.count()];
	private final String[] trims = new String[ArmorSlot.count()];
	private final String[] trimMaterials = new String[ArmorSlot.count()];
	private final int[] trimColors = new int[ArmorSlot.count()];

	public ArmorWorn() {
		Arrays.fill(dyes, UNDYED_LEATHER);
	}

	/** Puts something on (material null: takes it off). Returns this. */
	public ArmorWorn set(ArmorSlot slot, String material, int dye, boolean glint) {
		materials[slot.ordinal()] = material;
		dyes[slot.ordinal()] = dye & 0xFFFFFF;
		glints[slot.ordinal()] = glint;
		return this;
	}

	/**
	 * Puts a trim on a slot's piece: its pattern and material as the game names them (namespace dropped, see
	 * {@link ArmorTextures#material}) and the material's colour (RGB). A null pattern takes it off. Returns this.
	 */
	public ArmorWorn trim(ArmorSlot slot, String pattern, String material, int color) {
		trims[slot.ordinal()] = pattern == null ? null : ArmorTextures.material(pattern);
		trimMaterials[slot.ordinal()] = pattern == null || material == null ? null : ArmorTextures.material(material);
		trimColors[slot.ordinal()] = color & 0xFFFFFF;
		return this;
	}

	/** The trim pattern on a slot's piece, or null. */
	public String trim(ArmorSlot slot) {
		return trims[slot.ordinal()];
	}

	/** The trim's material (null without a trim, or when the game did not say). */
	public String trimMaterial(ArmorSlot slot) {
		return trimMaterials[slot.ordinal()];
	}

	/** The colour of the trim's material (RGB). */
	public int trimColor(ArmorSlot slot) {
		return trimColors[slot.ordinal()];
	}

	/** The material in a slot, or null. */
	public String material(ArmorSlot slot) {
		return materials[slot.ordinal()];
	}

	public int dye(ArmorSlot slot) {
		return dyes[slot.ordinal()];
	}

	public boolean glint(ArmorSlot slot) {
		return glints[slot.ordinal()];
	}

	/** The slots that hold something (bits of {@link ArmorSlot#bit}). */
	public int filled() {
		int bits = 0;
		for (ArmorSlot slot : ArmorSlot.values()) {
			if (materials[slot.ordinal()] != null) {
				bits |= slot.bit();
			}
		}
		return bits;
	}
}
