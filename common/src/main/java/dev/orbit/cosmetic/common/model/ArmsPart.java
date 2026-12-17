package dev.orbit.cosmetic.common.model;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;

/**
 * A group of a cosmetic (or a single element) that only shows on players with slim arms, or only on those with
 * classic ones, so a sleeve or a whole arm can be made for both. A group is one by its name ({@code SLIM} or
 * {@code CLASSIC} at its start or end, as in {@code RIGHT_ARM_SLIM}); the settings file can say otherwise.
 *
 * @param unit the group's index in the model, or for an element the group count plus its index (as ArmorPart#unit)
 * @param slim shows with slim arms (else with classic arms)
 */
public record ArmsPart(int unit, boolean slim) {
	/** Such parts one cosmetic may have. */
	public static final int MAX_PER_COSMETIC = 64;

	/** Which arms a group's name makes it for: TRUE slim, FALSE classic, null both. */
	public static Boolean byName(String groupName) {
		if (groupName == null) {
			return null;
		}
		String[] words = groupName.trim().toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
		for (String word : new String[] {words.length == 0 ? "" : words[0], words.length == 0 ? "" : words[words.length - 1]}) {
			if (word.equals("slim")) {
				return true;
			}
			if (word.equals("classic")) {
				return false;
			}
		}
		return null;
	}

	/** The parts a model's group names make. */
	public static List<ArmsPart> defaults(CosmeticModel model) {
		List<ArmsPart> result = new ArrayList<>();
		for (Bone bone : model.bones()) {
			Boolean slim = byName(bone.name());
			if (slim != null && result.size() < MAX_PER_COSMETIC) {
				result.add(new ArmsPart(bone.index(), slim));
			}
		}
		return result;
	}

	/**
	 * What a wearer with these arms does not see: groups (with every group inside them) and, from the group count on,
	 * elements. Null when they see everything.
	 */
	public static BitSet hidden(CosmeticModel model, List<ArmsPart> parts, boolean slim) {
		BitSet hidden = null;
		int units = model.bones().size() + model.elements().size();
		for (ArmsPart part : parts) {
			if (part.slim() != slim && part.unit() >= 0 && part.unit() < units) {
				if (hidden == null) {
					hidden = new BitSet(units);
				}
				hidden.set(part.unit());
			}
		}
		if (hidden != null) {
			// Parents come before their children.
			for (Bone bone : model.bones()) {
				if (bone.parent() >= 0 && hidden.get(bone.parent())) {
					hidden.set(bone.index());
				}
			}
		}
		return hidden;
	}

	/** Whether a face of a group (from an element, or -1) is among what {@link #hidden} says. */
	public static boolean hides(BitSet hidden, int bones, int bone, int element) {
		return hidden != null && (hidden.get(bone) || element >= 0 && hidden.get(bones + element));
	}
}
