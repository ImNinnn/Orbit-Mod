package dev.orbit.cosmetic.common.model;

import java.util.Locale;

/**
 * Groups named like Figura's pivots, which say where Minecraft draws things for the wearer: held items, the
 * spyglass, armor pieces and the elytra wings are drawn where the group is (with its animation and physics), as
 * Figura avatars expect, so their models convert as they are. A group named {@code Cape} moves like the cape
 * instead (Figura's cape parent type).
 *
 * <p>As in Figura, a group counts when its name starts with the pivot's name ({@code RIGHT_ITEM_PIVOT2} is an item
 * pivot too); unlike Figura, any case and with or without underscores ({@code RightItemPivot}). Held items are
 * drawn at every item pivot; armor and elytra pieces at the first.
 */
public enum FiguraPivot {
	RIGHT_ITEM("RIGHT_ITEM_PIVOT"),
	LEFT_ITEM("LEFT_ITEM_PIVOT"),
	RIGHT_SPYGLASS("RIGHT_SPYGLASS_PIVOT"),
	LEFT_SPYGLASS("LEFT_SPYGLASS_PIVOT"),
	HELMET("HELMET_PIVOT"),
	CHESTPLATE("CHESTPLATE_PIVOT"),
	RIGHT_SHOULDER("RIGHT_SHOULDER_PIVOT"),
	LEFT_SHOULDER("LEFT_SHOULDER_PIVOT"),
	LEGGINGS("LEGGINGS_PIVOT"),
	RIGHT_LEGGING("RIGHT_LEGGING_PIVOT"),
	LEFT_LEGGING("LEFT_LEGGING_PIVOT"),
	RIGHT_BOOT("RIGHT_BOOT_PIVOT"),
	LEFT_BOOT("LEFT_BOOT_PIVOT"),
	RIGHT_ELYTRA("RIGHT_ELYTRA_PIVOT"),
	LEFT_ELYTRA("LEFT_ELYTRA_PIVOT"),
	CAPE("CAPE");

	private static final FiguraPivot[] VALUES = values();

	private final String key;

	FiguraPivot(String figuraName) {
		this.key = normalize(figuraName);
	}

	/** The pivot a group's name makes it, or null. Longer names are checked first, so none hides another. */
	public static FiguraPivot of(String groupName) {
		if (groupName == null) {
			return null;
		}
		String name = normalize(groupName);
		FiguraPivot best = null;
		for (FiguraPivot pivot : VALUES) {
			if (name.startsWith(pivot.key) && (best == null || pivot.key.length() > best.key.length())) {
				best = pivot;
			}
		}
		return best;
	}

	public static int count() {
		return VALUES.length;
	}

	public static FiguraPivot byOrdinal(int ordinal) {
		return VALUES[ordinal];
	}

	private static String normalize(String name) {
		return name.replace("_", "").toLowerCase(Locale.ROOT);
	}
}
