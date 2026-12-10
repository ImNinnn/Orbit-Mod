package dev.orbit.cosmetic.client.hud;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;

import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Counting items for the item amount component: in the whole inventory (armour and off hand too), and inside the
 * bundles and shulker boxes there (a bundle in a shulker box too); and the ammunition a bow or crossbow can shoot, or shoots next.
 */
final class ItemCounts {
	/** How deep containers are looked into (a bundle in a shulker box). */
	private static final int DEPTH = 2;

	private ItemCounts() {
	}

	/** How many of an item the player carries, inside bundles and shulker boxes included. */
	static int count(Player player, Item item) {
		int[] total = {0};
		var inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			add(inventory.getItem(slot), item, total, 0);
		}
		return total[0];
	}

	private static void add(ItemStack stack, Item item, int[] total, int depth) {
		if (stack.isEmpty()) {
			return;
		}
		if (stack.is(item)) {
			total[0] += stack.getCount();
		}
		if (depth < DEPTH) {
			// A shulker box holds stacks: each counts as many times as there are boxes.
			int boxes = stack.getCount();
			contents(stack, inside -> {
				int[] one = {0};
				add(inside, item, one, depth + 1);
				total[0] += one[0] * boxes;
			});
		}
	}

	/** What a bundle or shulker box (or any item holding items) has inside. */
	private static void contents(ItemStack stack, Consumer<ItemStack> each) {
		//? if >=1.20.5 {
		var bundle = stack.get(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS);
		if (bundle != null) {
			//? if >=26.3 {
			bundle.itemCopies().forEach(each);
			//?} else
			/*bundle.itemCopyStream().forEach(each);*/
		}
		var container = stack.get(net.minecraft.core.component.DataComponents.CONTAINER);
		if (container != null) {
			//? if >=26.1 {
			container.nonEmptyItemCopyStream().forEach(each);
			//?} else
			/*container.nonEmptyStream().forEach(each);*/
		}
		//?} else {
		/*// Before 1.20.5 the items are in the stack's NBT: a bundle's, or a shulker box's block entity's.
		net.minecraft.nbt.CompoundTag tag = stack.getTag();
		if (tag != null && tag.contains("Items", 9)) {
			tag.getList("Items", 10).forEach(item -> each.accept(ItemStack.of((net.minecraft.nbt.CompoundTag) item)));
		}
		net.minecraft.nbt.CompoundTag block = net.minecraft.world.item.BlockItem.getBlockEntityData(stack);
		if (block != null && block.contains("Items", 9)) {
			block.getList("Items", 10).forEach(item -> each.accept(ItemStack.of((net.minecraft.nbt.CompoundTag) item)));
		}
		*///?}
	}

	/** What a bow or crossbow shoots next (null before items are ready) and how many of it the player has (-1: none needed). */
	record Quiver(@Nullable ItemStack ammo, int count) {
	}

	/**
	 * What the bow or crossbow held shoots next (else the first one on the hotbar's, else a bow's), as the game chooses
	 * it (the off hand first, then the inventory in order), and how many of exactly that (the same potion arrows) the
	 * player has. None: an arrow, and 0.
	 */
	static Quiver quiver(Player player) {
		var inventory = player.getInventory();
		ItemStack weapon = player.getMainHandItem();
		if (!(weapon.getItem() instanceof ProjectileWeaponItem)) {
			weapon = player.getOffhandItem();
		}
		if (!(weapon.getItem() instanceof ProjectileWeaponItem)) {
			weapon = new ItemStack(Items.BOW);
			for (int slot = 0; slot < 9; slot++) {
				if (inventory.getItem(slot).getItem() instanceof ProjectileWeaponItem) {
					weapon = inventory.getItem(slot);
					break;
				}
			}
		}
		ItemStack ammo = player.getProjectile(weapon);
		if (player.getAbilities().instabuild) {
			return new Quiver(ammo.isEmpty() ? new ItemStack(Items.ARROW) : ammo, -1);
		}
		if (ammo.isEmpty()) {
			return new Quiver(new ItemStack(Items.ARROW), 0);
		}
		int total = 0;
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			//? if >=1.20.5 {
			boolean same = ItemStack.isSameItemSameComponents(stack, ammo);
			//?} else
			/*boolean same = ItemStack.isSameItemSameTags(stack, ammo);*/
			if (same) {
				total += stack.getCount();
			}
		}
		return new Quiver(ammo, total);
	}

	/**
	 * The ammunition a bow or crossbow can shoot that the player has (arrows; for a crossbow fireworks too), in the
	 * inventory as the weapon takes it: -1 when it needs none (creative); -2 when it is not a projectile weapon.
	 */
	static int ammo(Player player, ItemStack weapon) {
		if (!(weapon.getItem() instanceof ProjectileWeaponItem projectile)) {
			return -2;
		}
		if (player.getAbilities().instabuild) {
			return -1;
		}
		var takes = projectile.getAllSupportedProjectiles();
		int total = 0;
		var inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (!stack.isEmpty() && takes.test(stack)) {
				total += stack.getCount();
			}
		}
		return total;
	}
}
