package dev.orbit.cosmetic.common.armor;

import dev.orbit.cosmetic.common.model.Bone;
import dev.orbit.cosmetic.common.model.CosmeticModel;

import java.util.Arrays;
import java.util.List;

/**
 * How a cosmetic's armor parts look on one wearer this frame, per unit (see {@link #unit}: a group, or an element
 * that is an armor part of its own): hidden (the slot is empty), or drawn with the texture of the worn material,
 * tinted (dyed leather), with the leather overlay, the armor trim and the enchantment glint.
 * Groups inside an armor part go with it, unless they are armor parts of their own; so do its elements.
 */
public final class ArmorDress {
	private static final int WHITE = 0xFFFFFFFF;

	/** The model's group count: units from there are elements. */
	public final int bones;
	/** Elements that are armor parts of their own (the others go with their group). */
	private final boolean[] ownElement;

	/** Units not drawn at all. */
	public final boolean[] hidden;
	/** Groups drawn as armor (whatever their own textures, with {@link #texture} when it is not -1). */
	public final boolean[] armor;
	/** The texture each armor group is drawn with (index in the model), or -1 for its own textures. */
	public final int[] texture;
	/** ARGB multiplied with each armor group's colour. */
	public final int[] tint;
	/** The texture drawn untinted over each armor group (the leather overlay), or -1. */
	public final int[] overlay;
	/** The trim texture drawn over each armor group (index in the model), or -1, and its ARGB tint. */
	public final int[] trim;
	public final int[] trimTint;
	/** Whether each armor group shimmers. */
	public final boolean[] glint;
	/** Minecraft's own pieces the cosmetic hides (bits of {@link ArmorSlot#bit}), among those worn. */
	public final int hidesVanilla;

	private ArmorDress(int boneCount, int elementCount, int hidesVanilla) {
		bones = boneCount;
		ownElement = new boolean[elementCount];
		int bones = boneCount + elementCount;
		hidden = new boolean[bones];
		armor = new boolean[bones];
		texture = new int[bones];
		tint = new int[bones];
		overlay = new int[bones];
		trim = new int[bones];
		trimTint = new int[bones];
		glint = new boolean[bones];
		Arrays.fill(trim, -1);
		Arrays.fill(trimTint, WHITE);
		Arrays.fill(texture, -1);
		Arrays.fill(tint, WHITE);
		Arrays.fill(overlay, -1);
		this.hidesVanilla = hidesVanilla;
	}

	/** The dress for these parts and what is worn; null when the cosmetic has no armor parts. */
	public static ArmorDress of(CosmeticModel model, List<ArmorPart> parts, ArmorWorn worn) {
		if (parts.isEmpty()) {
			return null;
		}
		List<Bone> bones = model.bones();
		int elements = model.elements().size();
		ArmorSlot[] own = new ArmorSlot[bones.size()];
		ArmorSlot[] ownElements = new ArmorSlot[elements];
		int hides = 0;
		for (ArmorPart part : parts) {
			boolean element = part.element() >= 0;
			if (element ? part.element() < elements : part.bone() >= 0 && part.bone() < own.length) {
				if (element) {
					ownElements[part.element()] = part.slot();
				} else {
					own[part.bone()] = part.slot();
				}
				if (part.hideVanilla()) {
					hides |= part.slot().bit();
				}
			}
		}
		ArmorDress dress = new ArmorDress(bones.size(), elements, hides & worn.filled());
		for (int i = 0; i < bones.size() + elements; i++) {
			ArmorSlot slot;
			if (i < bones.size()) {
				slot = slotOf(bones, own, i);
			} else {
				slot = ownElements[i - bones.size()];
				dress.ownElement[i - bones.size()] = slot != null;
			}
			if (slot == null) {
				continue;
			}
			String material = worn.material(slot);
			if (material == null) {
				dress.hidden[i] = true;
				continue;
			}
			dress.armor[i] = true;
			dress.glint[i] = worn.glint(slot);
			if (slot == ArmorSlot.ELYTRA) {
				dress.texture[i] = ArmorTextures.find(model.textures(), ArmorTextures.ELYTRA);
				continue;
			}
			int texture = ArmorTextures.find(model.textures(), material);
			dress.texture[i] = texture >= 0 ? texture : ArmorTextures.find(model.textures(), ArmorTextures.DEFAULT);
			if (material.equals(ArmorTextures.LEATHER)) {
				dress.tint[i] = 0xFF000000 | worn.dye(slot);
				dress.overlay[i] = ArmorTextures.find(model.textures(), ArmorTextures.LEATHER_OVERLAY);
			}
			String pattern = worn.trim(slot);
			if (pattern != null) {
				int found = ArmorTextures.findTrim(model.textures(), pattern, worn.trimMaterial(slot));
				if (found >= 0) {
					dress.trim[i] = found / 2;
					dress.trimTint[i] = found % 2 == 1 ? 0xFF000000 | worn.trimColor(slot) : WHITE;
				}
			}
		}
		return dress;
	}

	/** The slot of the nearest armor part holding this group (itself included), or null. */
	private static ArmorSlot slotOf(List<Bone> bones, ArmorSlot[] own, int bone) {
		for (int i = bone, steps = 0; i >= 0 && i < bones.size() && steps <= bones.size(); i = bones.get(i).parent(), steps++) {
			if (own[i] != null) {
				return own[i];
			}
		}
		return null;
	}

	/** Whether a unit is drawn the usual way (not armor, not hidden). */
	public boolean plain(int unit) {
		return !hidden[unit] && !armor[unit];
	}

	/** The unit a face of a group belongs to: its element's when that is an armor part of its own, else the group's. */
	public int unit(int bone, int element) {
		return element >= 0 && element < ownElement.length && ownElement[element] ? bones + element : bone;
	}

	/** The units whose faces are in a group: the group, then its elements that are armor parts of their own. */
	public int[] units(CosmeticModel model, int bone) {
		int count = 1;
		for (int e = 0; e < ownElement.length; e++) {
			if (ownElement[e] && model.elements().get(e).bone() == bone) {
				count++;
			}
		}
		int[] result = new int[count];
		result[0] = bone;
		for (int e = 0, at = 1; e < ownElement.length; e++) {
			if (ownElement[e] && model.elements().get(e).bone() == bone) {
				result[at++] = bones + e;
			}
		}
		return result;
	}
}
