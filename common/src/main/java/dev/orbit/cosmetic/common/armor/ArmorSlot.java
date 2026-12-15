package dev.orbit.cosmetic.common.armor;

import java.util.Locale;

/**
 * Where an armor part (see {@link ArmorPart}) looks for what the wearer wears. ELYTRA is the chest slot holding an
 * elytra; CHEST is the chest slot holding anything else that counts as armor, so a chestplate part and an elytra
 * part never show together. The ordinals are sent to other players: only append.
 */
public enum ArmorSlot {
	HEAD,
	CHEST,
	LEGS,
	FEET,
	ELYTRA;

	private static final ArmorSlot[] VALUES = values();

	/** The name in settings files: head, chest, legs, feet, elytra. */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	/** This slot's bit in {@link ArmorWorn} and in the vanilla pieces a cosmetic hides. */
	public int bit() {
		return 1 << ordinal();
	}

	public static ArmorSlot byOrdinal(int ordinal) {
		return VALUES[ordinal];
	}

	public static int count() {
		return VALUES.length;
	}

	/** A slot by its settings name (any case), or null. */
	public static ArmorSlot byName(String name) {
		if (name == null) {
			return null;
		}
		for (ArmorSlot slot : VALUES) {
			if (slot.name().equalsIgnoreCase(name.trim())) {
				return slot;
			}
		}
		return null;
	}
}
