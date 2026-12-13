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
 * A bundle's root is docked beside the hotbar (see HudLayout#dockPosition), so the whole set follows it, or placed
 * on its own (the keystrokes).
 */
public enum HudBundles {
	/**
	 * Around the hotbar, for survival. On the off hand's side: the arrows the bow shoots next beside the off hand's
	 * slot, the helmet and chestplate over them, the off hand's item on top. On the other side: the space left in the
	 * inventory, the leggings and boots over it, the main hand's item on top. Each column keeps the edge by the
	 * hotbar, so it never reaches over the hearts or the hunger bar.
	 */
	SURVIVAL("arrow"),
	/** Every component that restyles the game's own HUD or sits on it: chat tabs, scoreboard, effects, hotbar ammunition and armour. */
	VANILLA("hud"),
	/** The movement keystrokes (and space, sneak, sprint) with the clicks per second centred under them, on the left of the screen's middle. */
	KEYSTROKES("keyboard");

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
				// The columns keep the edge by the hotbar: the right one on the hotbar's left, the left one on its right.
				int offhandEdge = offhandLeft ? HudComponent.ALIGN_RIGHT : HudComponent.ALIGN_LEFT;
				int otherEdge = offhandLeft ? HudComponent.ALIGN_LEFT : HudComponent.ALIGN_RIGHT;
				HudComponent quiver = member(members, HudComponent.Type.ITEM_COUNT, sample);
				quiver.setVariant("arrows");
				quiver.dock = HudComponent.DOCK_BESIDE;
				quiver.itemRight = offhandLeft;
				HudComponent upper = armor(members, sample, 1 | 2, !offhandLeft);
				above(upper, quiver, offhandEdge);
				HudComponent offhand = held(members, sample, "off_hand", !offhandLeft);
				above(offhand, upper, offhandEdge);
				HudComponent space = member(members, HudComponent.Type.SPACE_LEFT, sample);
				space.dock = HudComponent.DOCK_OPPOSITE;
				space.itemRight = offhandLeft;
				HudComponent lower = armor(members, sample, 4 | 8, offhandLeft);
				above(lower, space, otherEdge);
				HudComponent mainHand = held(members, sample, "main_hand", offhandLeft);
				above(mainHand, lower, otherEdge);
				// Bare over the world, like the game's own hotbar numbers.
				members.forEach(member -> member.background = false);
			}
			case VANILLA -> {
				member(members, HudComponent.Type.CHAT_TABS, sample);
				member(members, HudComponent.Type.SCOREBOARD, sample);
				member(members, HudComponent.Type.EFFECTS, sample);
				member(members, HudComponent.Type.ITEM_COUNT, sample).setVariant("hotbar");
				HudComponent armor = member(members, HudComponent.Type.ARMOR, sample);
				armor.setVariant("hotbar");
				armor.dock = HudComponent.DOCK_OPPOSITE;
			}
			case KEYSTROKES -> {
				HudComponent keys = member(members, HudComponent.Type.KEYSTROKES, sample);
				HudComponent cps = member(members, HudComponent.Type.CPS_MOUSE, sample);
				cps.parent = keys.id;
				cps.side = HudComponent.SIDE_BELOW;
				cps.gap = 2;
				cps.offset = 0;
				cps.align = HudComponent.ALIGN_CENTER;
				if (!sample) {
					var window = Minecraft.getInstance().getWindow();
					int screenHeight = window.getGuiScaledHeight();
					keys.place(6, (screenHeight - keys.scaledHeight() - cps.scaledHeight() - 2) / 2, window.getGuiScaledWidth(), screenHeight);
				}
			}
		}
		return members;
	}

	/** The item in a hand, its durability in percent in its bar's colour; hidden while the hand is empty. */
	private static HudComponent held(List<HudComponent> members, boolean sample, String hand, boolean itemRight) {
		HudComponent held = member(members, HudComponent.Type.ITEM, sample);
		held.setVariant(hand);
		held.detail = HudComponent.Detail.PERCENT;
		held.durabilityColor = true;
		held.hideEmpty = true;
		held.itemRight = itemRight;
		return held;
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
		// A piece not worn leaves no hole in the column.
		armor.hideEmptySlots = true;
		armor.hideEmpty = true;
		return armor;
	}

	private static void above(HudComponent child, HudComponent parent, int align) {
		child.parent = parent.id;
		child.side = HudComponent.SIDE_ABOVE;
		child.gap = 0;
		child.offset = 0;
		child.align = align;
	}

	// ---------------------------------------------------------------- the card

	/**
	 * Where one of the game's own HUD parts in Orbit's look goes in the picture (the hotbar's top left corner at 0, 0),
	 * or null for the others: the chat over the hotbar's left, the effects and the scoreboard on its right (one over
	 * the other: {@code right} is how far up the right side is taken), the hotbar's ammunition on the hotbar.
	 */
	private static int @org.jspecify.annotations.Nullable [] gamePlace(HudComponent member, int[] right) {
		if (member.isItemCountHotbar()) {
			return new int[] {0, 0};
		}
		int w = member.width();
		int h = member.height();
		return switch (member.type) {
			case CHAT_TABS -> new int[] {-w - 40, -h - 6};
			case SCOREBOARD, EFFECTS -> {
				right[0] += h + 6;
				yield new int[] {182 + 70, -right[0]};
			}
			default -> null;
		};
	}

	/** Draws a bundle's samples where they would be around a hotbar (when it is placed by it), fitted into the area. */
	public static void drawPreview(OrbitGraphics graphics, List<HudComponent> members, int x, int y, int w, int h) {
		boolean offhandLeft = HudLayout.offhandLeft();
		boolean byHotbar = members.stream().anyMatch(member -> member.parent == null && (member.dock != HudComponent.DOCK_NONE || gamePlace(member, new int[1]) != null));
		// Where everything goes, the hotbar's top left corner at 0, 0 (the off hand holding something).
		Map<HudComponent, int[]> at = new IdentityHashMap<>();
		int[] side = {0};
		for (HudComponent member : members) {
			int[] fixed = gamePlace(member, side);
			if (fixed != null) {
				at.put(member, fixed);
			} else if (member.parent == null && !byHotbar) {
				at.put(member, new int[] {0, 0});
			} else if (member.parent == null) {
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
				int across = switch (member.align) {
					case HudComponent.ALIGN_LEFT -> p[0];
					case HudComponent.ALIGN_CENTER -> p[0] + (parent.width() - member.width()) / 2;
					case HudComponent.ALIGN_RIGHT -> p[0] + parent.width() - member.width();
					default -> p[0] + along;
				};
				at.put(member, switch (member.side) {
					case HudComponent.SIDE_LEFT -> new int[] {p[0] - member.width() - gap, p[1] + along};
					case HudComponent.SIDE_BELOW -> new int[] {across, p[1] + parent.height() + gap};
					case HudComponent.SIDE_ABOVE -> new int[] {across, p[1] - member.height() - gap};
					default -> new int[] {p[0] + parent.width() + gap, p[1] + along};
				});
			}
		}
		// The whole picture: the hotbar, the off hand's slot and every member.
		int offhandX = offhandLeft ? -29 : 182;
		int minX = byHotbar ? Math.min(0, offhandX) : Integer.MAX_VALUE;
		int maxX = byHotbar ? Math.max(182, offhandX + 29) : Integer.MIN_VALUE;
		int minY = byHotbar ? -1 : Integer.MAX_VALUE;
		int maxY = byHotbar ? 23 : Integer.MIN_VALUE;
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
		if (byHotbar) {
			graphics.spritePart(HOTBAR, 182, 22, 0, 0, 0, 0, 182, 22);
			graphics.sprite(offhandLeft ? OFFHAND_LEFT : OFFHAND_RIGHT, offhandX, -1, 29, 24);
		}
		// Items only in a world: before one, their data is not ready.
		if (byHotbar && Minecraft.getInstance().level != null) {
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
