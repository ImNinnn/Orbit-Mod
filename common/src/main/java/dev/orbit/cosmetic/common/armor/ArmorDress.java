package dev.orbit.cosmetic.common.armor;

import dev.orbit.cosmetic.common.model.Bone;
import dev.orbit.cosmetic.common.model.CosmeticModel;

import java.util.Arrays;
import java.util.List;

/**
 * How a cosmetic's armor parts look on one wearer this frame, per group: hidden (the slot is empty), or drawn with
 * the texture of the worn material, tinted (dyed leather), with the leather overlay, the armor trim and the
 * enchantment glint.
 * Groups inside an armor part go with it, unless they are armor parts of their own.
 */
public final class ArmorDress {
	private static final int WHITE = 0xFFFFFFFF;

	/** Groups not drawn at all. */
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

	private ArmorDress(int bones, int hidesVanilla) {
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
		ArmorSlot[] own = new ArmorSlot[bones.size()];
		int hides = 0;
		for (ArmorPart part : parts) {
			if (part.bone() >= 0 && part.bone() < own.length) {
				own[part.bone()] = part.slot();
				if (part.hideVanilla()) {
					hides |= part.slot().bit();
				}
			}
		}
		ArmorDress dress = new ArmorDress(bones.size(), hides & worn.filled());
		for (int i = 0; i < bones.size(); i++) {
			ArmorSlot slot = slotOf(bones, own, i);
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

	/** Whether a group is drawn the usual way (not armor, not hidden). */
	public boolean plain(int bone) {
		return !hidden[bone] && !armor[bone];
	}
}
