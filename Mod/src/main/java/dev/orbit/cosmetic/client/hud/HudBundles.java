package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Ready-made sets of linked components, the add menu's bundles: added together, already linked and in their places.
 * A bundle's root is docked beside the hotbar (see HudLayout#dockPosition), so the whole set follows it.
 */
public enum HudBundles {
	/**
	 * Around the hotbar, for survival. On the off hand's side: the arrows the bow shoots next beside the off hand's
	 * slot, the helmet and chestplate over them, the ender pearls on top. On the other side: the space left in the
	 * inventory, the leggings and boots over it, the totems on top.
	 */
	SURVIVAL("arrow");

	private static final Identifier HOTBAR = Identifier.withDefaultNamespace("hud/hotbar");
	private static final Identifier OFFHAND_LEFT = Identifier.withDefaultNamespace("hud/hotbar_offhand_left");
	private static final Identifier OFFHAND_RIGHT = Identifier.withDefaultNamespace("hud/hotbar_offhand_right");

	public final String icon;

	HudBundles(String icon) {
		this.icon = icon;
	}

	public Component label() {
		return Component.translatable("orbit_cosmetic.hud.bundle." + name().toLowerCase(Locale.ROOT));
	}

	public Component description() {
		return Component.translatable("orbit_cosmetic.hud.bundle." + name().toLowerCase(Locale.ROOT) + ".tooltip");
	}

	/** Its members, roots first: new components to add, or samples (sample values) for its card. */
	public List<HudComponent> make(boolean sample) {
		List<HudComponent> members = new ArrayList<>();
		// The items' sides follow the hand: what is by the hotbar keeps its number away from it.
		boolean offhandLeft = HudLayout.offhandLeft();
		switch (this) {
			case SURVIVAL -> {
				HudComponent quiver = member(members, HudComponent.Type.ITEM_COUNT, sample);
				quiver.setVariant("arrows");
				quiver.dock = HudComponent.DOCK_BESIDE;
				quiver.itemRight = offhandLeft;
				HudComponent upper = armor(members, sample, 1 | 2, !offhandLeft);
				above(upper, quiver);
				HudComponent pearls = count(members, sample, "minecraft:ender_pearl", !offhandLeft);
				above(pearls, upper);
				HudComponent space = member(members, HudComponent.Type.SPACE_LEFT, sample);
				space.dock = HudComponent.DOCK_OPPOSITE;
				space.itemRight = offhandLeft;
				HudComponent lower = armor(members, sample, 4 | 8, offhandLeft);
				above(lower, space);
				HudComponent totems = count(members, sample, "minecraft:totem_of_undying", offhandLeft);
				above(totems, lower);
			}
		}
		// Bare over the world, like the game's own hotbar numbers.
		members.forEach(member -> member.background = false);
		return members;
	}

	private static HudComponent member(List<HudComponent> members, HudComponent.Type type, boolean sample) {
		HudComponent component = sample ? HudComponent.sample(type, UUID.randomUUID()) : new HudComponent(UUID.randomUUID(), type);
		members.add(component);
		return component;
	}

	/** Armour pieces with their durability left in percent, in the durability bar's colour. */
	private static HudComponent armor(List<HudComponent> members, boolean sample, int parts, boolean itemRight) {
		HudComponent armor = member(members, HudComponent.Type.ARMOR, sample);
		armor.armorParts = parts;
		armor.detail = HudComponent.Detail.PERCENT;
		armor.durabilityColor = true;
		armor.itemRight = itemRight;
		return armor;
	}

	private static HudComponent count(List<HudComponent> members, boolean sample, String item, boolean itemRight) {
		HudComponent count = member(members, HudComponent.Type.ITEM_COUNT, sample);
		count.countItem = item;
		count.itemRight = itemRight;
		return count;
	}

	private static void above(HudComponent child, HudComponent parent) {
		child.parent = parent.id;
		child.side = HudComponent.SIDE_ABOVE;
		child.gap = 0;
		child.offset = 0;
	}

	// ---------------------------------------------------------------- the card

	/** Draws a bundle's samples where they would be around a hotbar, fitted into the area. */
	public static void drawPreview(OrbitGraphics graphics, List<HudComponent> members, int x, int y, int w, int h) {
		boolean offhandLeft = HudLayout.offhandLeft();
		// Where everything goes, the hotbar's top left corner at 0, 0 (the off hand holding something).
		Map<HudComponent, int[]> at = new IdentityHashMap<>();
		for (HudComponent member : members) {
			if (member.parent == null) {
				int mw = member.width();
				int mh = member.height();
				int my = mh >= 22 ? 22 - mh : (22 - mh) / 2;
				int mx = member.dock == HudComponent.DOCK_OPPOSITE ? offhandLeft ? 182 + 7 : -7 - mw : offhandLeft ? -36 - mw : 182 + 36;
				at.put(member, new int[] {mx, my});
			}
		}
		for (int pass = 0; pass < members.size(); pass++) {
			for (HudComponent member : members) {
				HudComponent parent = member.parent == null ? null : members.stream().filter(other -> other.id.equals(member.parent)).findFirst().orElse(null);
				if (parent == null || at.containsKey(member) || !at.containsKey(parent)) {
					continue;
				}
				int[] p = at.get(parent);
				int gap = Math.round(member.gap);
				int along = Math.round(member.offset);
				at.put(member, switch (member.side) {
					case HudComponent.SIDE_LEFT -> new int[] {p[0] - member.width() - gap, p[1] + along};
					case HudComponent.SIDE_BELOW -> new int[] {p[0] + along, p[1] + parent.height() + gap};
					case HudComponent.SIDE_ABOVE -> new int[] {p[0] + along, p[1] - member.height() - gap};
					default -> new int[] {p[0] + parent.width() + gap, p[1] + along};
				});
			}
		}
		// The whole picture: the hotbar, the off hand's slot and every member.
		int offhandX = offhandLeft ? -29 : 182;
		int minX = Math.min(0, offhandX);
		int maxX = Math.max(182, offhandX + 29);
		int minY = -1;
		int maxY = 23;
		for (Map.Entry<HudComponent, int[]> entry : at.entrySet()) {
			int[] p = entry.getValue();
			minX = Math.min(minX, p[0]);
			minY = Math.min(minY, p[1]);
			maxX = Math.max(maxX, p[0] + entry.getKey().width());
			maxY = Math.max(maxY, p[1] + entry.getKey().height());
		}
		float scale = Math.min(1, Math.min(w / (float) (maxX - minX), h / (float) (maxY - minY)));
		float ox = x + (w - (maxX - minX) * scale) / 2 - minX * scale;
		float oy = y + (h - (maxY - minY) * scale) / 2 - minY * scale;
		graphics.push();
		graphics.translate(ox, oy);
		graphics.scale(scale, scale);
		graphics.spritePart(HOTBAR, 182, 22, 0, 0, 0, 0, 182, 22);
		graphics.sprite(offhandLeft ? OFFHAND_LEFT : OFFHAND_RIGHT, offhandX, -1, 29, 24);
		// Items only in a world: before one, their data is not ready.
		if (Minecraft.getInstance().level != null) {
			ItemStack[] hotbar = {new ItemStack(Items.NETHERITE_SWORD), new ItemStack(Items.BOW), new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.COOKED_BEEF, 15),
				new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.OAK_LOG, 23)};
			for (int i = 0; i < hotbar.length; i++) {
				graphics.item(hotbar[i], 3 + i * 20, 3);
			}
			graphics.item(new ItemStack(Items.TOTEM_OF_UNDYING), offhandLeft ? offhandX + 3 : offhandX + 10, 3);
		}
		graphics.pop();
		for (Map.Entry<HudComponent, int[]> entry : at.entrySet()) {
			int[] p = entry.getValue();
			entry.getKey().drawAt(graphics, Math.round(ox + p[0] * scale), Math.round(oy + p[1] * scale), scale, true);
		}
	}
}
