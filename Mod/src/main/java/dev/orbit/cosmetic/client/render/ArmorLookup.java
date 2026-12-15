package dev.orbit.cosmetic.client.render;

import dev.orbit.cosmetic.common.armor.ArmorSlot;
import dev.orbit.cosmetic.common.armor.ArmorTextures;
import dev.orbit.cosmetic.common.armor.ArmorWorn;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
//? if >=1.21.2 {
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.equipment.Equippable;
//?} else {
/*import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Items;
*///?}
//? if >=1.20.5 {
import net.minecraft.world.item.component.DyedItemColor;
//?} else {
/*import net.minecraft.world.item.DyeableLeatherItem;
*///?}

/**
 * Reads what a player wears for cosmetics' armor parts (see ArmorWorn): the material of each piece as the game
 * names it (the equipment asset since 1.21.2, the armor material before), its dye and whether it is enchanted.
 */
public final class ArmorLookup {
	private ArmorLookup() {
	}

	public static ArmorWorn of(LivingEntity entity) {
		ArmorWorn worn = new ArmorWorn();
		read(worn, ArmorSlot.HEAD, entity.getItemBySlot(EquipmentSlot.HEAD));
		read(worn, ArmorSlot.LEGS, entity.getItemBySlot(EquipmentSlot.LEGS));
		read(worn, ArmorSlot.FEET, entity.getItemBySlot(EquipmentSlot.FEET));
		ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
		String material = material(chest);
		// An elytra fills the elytra slot, not the chest's.
		boolean elytra = ArmorTextures.ELYTRA.equals(material);
		worn.set(ArmorSlot.ELYTRA, elytra ? material : null, 0, chest.hasFoil());
		if (!elytra) {
			read(worn, ArmorSlot.CHEST, chest);
		}
		return worn;
	}

	private static void read(ArmorWorn worn, ArmorSlot slot, ItemStack stack) {
		String material = material(stack);
		worn.set(slot, material, material == null ? 0 : dye(stack), material != null && stack.hasFoil());
	}

	/** The material key of a piece of armor (see ArmorTextures#material), or null when it is not armor. */
	private static String material(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		//? if >=1.21.2 {
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		if (equippable == null || equippable.assetId().isEmpty()) {
			return null;
		}
		//? if >=1.21.11 {
		return ArmorTextures.material(equippable.assetId().get().identifier().getPath());
		//?} else
		/*return ArmorTextures.material(equippable.assetId().get().location().getPath());*/
		//?} else {
		/*if (stack.is(Items.ELYTRA)) {
			return ArmorTextures.ELYTRA;
		}
		if (!(stack.getItem() instanceof ArmorItem armor)) {
			return null;
		}
		//? if >=1.20.5 {
		return armor.getMaterial().unwrapKey().map(key -> ArmorTextures.material(key.location().getPath())).orElse(ArmorTextures.DEFAULT);
		//?} else
		/^return ArmorTextures.material(armor.getMaterial().getName());^/
		*///?}
	}

	/** The dye colour of leather (RGB); Minecraft's undyed colour for anything else. */
	private static int dye(ItemStack stack) {
		//? if >=1.20.5 {
		return DyedItemColor.getOrDefault(stack, ArmorWorn.UNDYED_LEATHER);
		//?} else
		/*return stack.getItem() instanceof DyeableLeatherItem leather ? leather.getColor(stack) : ArmorWorn.UNDYED_LEATHER;*/
	}
}
