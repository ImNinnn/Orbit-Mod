package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.client.browser.BrowserWindow;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.settings.gfx.OrbitGraphics;
import com.google.gson.JsonObject;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.client.mixin.MultiPlayerGameModeAccessor;
import dev.orbit.cosmetic.client.zoom.Zoom;
import dev.orbit.cosmetic.common.discord.DiscordCall;
import dev.orbit.cosmetic.common.waypoint.Waypoint;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * One HUD component placed by the player: what it shows (its type and style), where, how big, and how it looks.
 * Drawn in its own unscaled size, then scaled.
 * <p>
 * Where: across, the point it holds on to is its left edge, its middle or its right edge (whichever third of the
 * screen it is in), as a fraction of the screen's width, so a component whose text gets longer grows away from the
 * nearest side; down, a fraction of the room left above and under it.
 */
public final class HudComponent {
	/** What a component shows, and its styles (the first is the default). */
	public enum Type {
		FPS(false),
		COORDINATES(true, "stacked", "line"),
		ROTATION(true, "stacked", "line"),
		KEYSTROKES(false, "movement", "all_keys"),
		CPS_MOUSE(false, "both", "cps", "mouse"),
		PAPERDOLL(true),
		INVENTORY(true, "full", "top_row", "middle_row", "bottom_row"),
		COMPASS(true, "ribbon", "long"),
		ARMOR(true, "full", "hotbar"),
		ITEM(true, "main_hand", "off_hand"),
		TIME(false, "game_time", "real_time"),
		/** The biome the player is in. */
		BIOME(true),
		/** The dimension the player is in. */
		DIMENSION(true),
		/** The weather over the player, with its icon (see Weather). */
		WEATHER(true),
		LOOKING_AT(true),
		LAST_HIT(true),
		PARTY(false, "full", "compact", "vanilla"),
		PLAYER_NAME(true),
		/** How many of an item the player carries; the arrows style: what the bow or crossbow shoots next, and how many. */
		ITEM_COUNT(true, "box", "hotbar", "arrows"),
		/** How many inventory slots are empty (or, in the other style, taken). */
		SPACE_LEFT(true, "empty_slots", "used_slots"),
		MEDIA(false, "standard", "big"),
		RECORDING(false),
		/** A conversation with a friend or a group (see FloatingChats). */
		CHAT(true),
		/** Who is in the player's Discord call, and who is talking (see DiscordVoice). */
		DISCORD(false),
		NOTES(false),
		/** The nearest waypoints (see Waypoints). */
		LOCATIONS(true),
		ENTITIES(true, "all", "players"),
		/** The map around the player (see Minimap). */
		MINIMAP(true),
		BATTERY(false),
		/** The in-game browser's page, or only its video (see BrowserWindow). */
		BROWSER(false),
		/** Not placed: tabs over the game's chat, for the party's and friends' conversations (see ChatTabs). */
		CHAT_TABS(true),
		/** Not placed: the game's scoreboard and status effects in Orbit's look (see VanillaHud). */
		SCOREBOARD(true),
		EFFECTS(true, "bar", "timer");

		/** Needs a world (shown only in one). */
		final boolean world;
		final String[] variants;

		Type(boolean world, String... variants) {
			this.world = world;
			this.variants = variants;
		}

		public Component label() {
			return Component.translatable("orbit_cosmetic.hud.type." + name().toLowerCase(Locale.ROOT));
		}

		public boolean hasVariants() {
			return variants.length > 1;
		}

		public Component variantLabel(int variant) {
			return Component.translatable("orbit_cosmetic.hud.variant." + variants[Math.floorMod(variant, variants.length)]);
		}
	}

	/** What the full armour and item components write next to an item (nothing: the item alone). */
	public enum Detail {
		DURABILITY, PERCENT, NAME, ITEM_ONLY;

		public Component label() {
			return Component.translatable("orbit_cosmetic.hud.detail." + name().toLowerCase(Locale.ROOT));
		}
	}

	public static final float MIN_SCALE = 0.5F;
	public static final float MAX_SCALE = 4;
	public static final int DEFAULT_ACCENT = 0xFF2626;
	/** Which point across a component holds on to. */
	public static final int LEFT = 0;
	public static final int CENTER = 1;
	public static final int RIGHT = 2;
	/** Which side of the member it is linked to a component is on. */
	public static final int SIDE_RIGHT = 0;
	public static final int SIDE_LEFT = 1;
	public static final int SIDE_BELOW = 2;
	public static final int SIDE_ABOVE = 3;
	/** The Discord component: only who is talking; names only of who is talking; no names; no pictures. */
	public static final int DISCORD_TALKING = 1;
	public static final int DISCORD_TALKING_NAMES = 2;
	public static final int DISCORD_NO_NAMES = 4;
	public static final int DISCORD_NO_FACES = 8;
	public static final int CHAT_W = 190;
	public static final int CHAT_H = 150;
	/** What the media component can show. */
	public static final int MEDIA_ART = 1;
	public static final int MEDIA_TITLE = 2;
	public static final int MEDIA_ARTIST = 4;
	public static final int MEDIA_BUTTONS = 8;
	public static final int MEDIA_BAR = 16;
	public static final int MEDIA_TIME = 32;
	public static final int MEDIA_ALL = 63;
	public static final int AVOID_EFFECTS = 1;
	public static final int AVOID_BOSS_BARS = 2;
	public static final int DOCK_NONE = 0;
	public static final int DOCK_OPPOSITE = 1;
	public static final int DOCK_BESIDE = 2;
	/** Over the hunger bar, its right edge on the bar's (going up with the air bubbles and a mount's hearts): FPS and name. */
	public static final int DOCK_HUNGER = 3;
	/** Against a side of one of the game's own HUD parts ({@link #game}, see GameElements), following it as it moves and grows. */
	public static final int DOCK_GAME = 4;
	/** The hunger bar's width: a component docked over it is never wider. */
	public static final int HUNGER_W = 81;
	/** How a component lines up: on its own, the edge it holds on to; linked over or under another, with that one's edges. */
	public static final int ALIGN_AUTO = 0;
	public static final int ALIGN_LEFT = 1;
	public static final int ALIGN_CENTER = 2;
	public static final int ALIGN_RIGHT = 3;
	private static final Identifier HOTBAR = Identifier.withDefaultNamespace("hud/hotbar");
	private static final Identifier HOTBAR_OFFHAND = Identifier.withDefaultNamespace("hud/hotbar_offhand_left");
	private static final Identifier HOTBAR_OFFHAND_RIGHT = Identifier.withDefaultNamespace("hud/hotbar_offhand_right");
	/** The armour pieces the armour component shows (head first, one bit each). */
	public static final int ARMOR_ALL = 15;
	/** The main inventory: the hotbar and the three rows above it. */
	private static final int INVENTORY_SLOTS = 36;
	/** A row of the held item or armour component with the game's slots: as tall as the off hand's slot. */
	private static final int SLOT_ROW = 24;
	private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	/** The full armour component's text where there are no items to show (no world yet). */
	private static final String[] SAMPLE_ARMOR = {"327/363", "290/528", "180/225", "39/195"};

	public final UUID id;
	public final Type type;
	/** Across: {@link #LEFT}, {@link #CENTER} or {@link #RIGHT}, and where that point is (a fraction of the width). */
	public int anchor = LEFT;
	public float ax;
	/** Down: a fraction of the room left above and under it. */
	public float fy;
	/** A position saved by Orbit 1.0.5 and older (a fraction of the room across), turned into an anchor when first used. */
	private float legacyX = -1;
	public float scale = 1;
	public int variant;
	public Detail detail = Detail.DURABILITY;
	public boolean inMenus;
	public boolean background = true;
	/** Hidden (from the quick menu or its settings): kept in the layout, not drawn. */
	public boolean hidden;
	public int color = 0xFFFFFF;
	/** Replaces Orbit's red: the bar on the left, labels, pressed keys, the compass's marker. */
	public int accent = DEFAULT_ACCENT;
	/** The paperdoll's turn from facing the viewer, in degrees. */
	public int rotation = 20;
	/** In every HUD profile (with its whole linked group). */
	public boolean pinned;
	/** Armour and held item: hidden when there is nothing to show. */
	public boolean hideEmpty;
	/**
	 * The compass and the world's time: true to work in every dimension; false (the default) to spin in the Nether and
	 * the End like the game's compass and clock.
	 */
	public boolean everyDimension;
	/** Armour: only the slots with something in them. */
	public boolean hideEmptySlots;
	/** Armour: which pieces it shows (bit 0 the helmet ... bit 3 the boots). */
	public int armorParts = ARMOR_ALL;
	/** Armour, held item, item amount and space left: the item on the right, its text before it. */
	public boolean itemRight;
	/** Armour and held item: durability written in the colour of the item's durability bar. */
	public boolean durabilityColor;
	/** What the party component shows of each member (see PartyBars: health, hunger, experience, armour...). */
	public int partyParts = PartyBars.DEFAULT_PARTS;
	/** The held item and full armour components: items in the game's hotbar slots (the off hand's own) instead of bare. */
	public boolean vanillaSlots;
	/** Moves down out of the way of the status effect icons ({@link #AVOID_EFFECTS}) and/or the boss bars ({@link #AVOID_BOSS_BARS}). */
	public int avoid;
	/** Linked: the member it is attached to, on which side, how far from it and how far along (in that member's pixels). */
	public @Nullable UUID parent;
	public int side = SIDE_RIGHT;
	public float gap;
	public float offset;
	/** Docked by the hotbar: {@link #DOCK_NONE}, opposite the off hand slot, beside it, or over the hunger bar. */
	public int dock = DOCK_NONE;
	/**
	 * Docked against a game's HUD part ({@link #DOCK_GAME}): which one (GameElements' ids), the side of it it is on
	 * (SIDE_*), the edge of that side it holds on to (0 its start, 1 its middle, 2 its end: its top or left first) and
	 * how far from that edge it is along the side.
	 */
	public @Nullable String game;
	public int gameSide = SIDE_RIGHT;
	public int gameEdge = 1;
	public int gameOffset;
	/**
	 * {@link #ALIGN_AUTO} (the nearest side of the screen; as placed beside the one it is linked to), or the edge it
	 * keeps: left, middle or right.
	 */
	public int align = ALIGN_AUTO;
	/** What the "looking at" component shows beyond the name (see LookDetails: armour, contents, progress, stats). */
	public int lookParts = LookDetails.ALL;
	/** The note's text and size; the battery shows at this percentage or less; how far entities are looked for. */
	public String noteText = "";
	public int noteW = 120;
	public int noteH = 60;
	public int batteryMost = 100;
	public int entityRadius = 32;
	/** The minimap's size and what it shows. */
	public final dev.orbit.cosmetic.client.map.Minimap.Look map = new dev.orbit.cosmetic.client.map.Minimap.Look();
	/** The browser's size (before its scale), and whether it shows only the page's video when there is one. */
	public int browserW = BrowserWindow.DEFAULT_W;
	public int browserH = BrowserWindow.DEFAULT_H;
	public boolean browserVideo = true;
	/** How many rows the locations and entities show. */
	public int rowsMost = 5;
	/** What the Discord component leaves out. */
	public int discordParts;
	/** What the media component shows. */
	public int mediaParts = MEDIA_ALL;
	/** The item amount component's item (its ID). */
	public String countItem = "minecraft:arrow";
	/** Whether it is a sample (the add menu's cards): sample values even in a world. */
	private boolean sample;
	/** The chat component's conversation, size (before its scale), and whether it hides 30 seconds after the last news. */
	public dev.orbit.cosmetic.client.social.FloatingChats.@Nullable Window chat;
	public int chatW = CHAT_W;
	public int chatH = CHAT_H;
	public boolean autoHide = true;
	/** Where Orbit 2.3 and older had a chat window on the screen (pixels): kept until the screen's size is known. */
	private int @Nullable [] legacyAt;

	public HudComponent(UUID id, Type type) {
		this.id = id;
		this.type = type;
		if (type == Type.CHAT || type == Type.CHAT_TABS) {
			accent = dev.orbit.cosmetic.client.social.FloatingChats.DEFAULT_ACCENT;
		}
	}

	/** A chat window saved by Orbit 2.3 and older, as a component. */
	static @Nullable HudComponent fromChatWindow(JsonObject json) {
		try {
			HudComponent component = new HudComponent(UUID.randomUUID(), Type.CHAT);
			component.chatW = Clamp.clamp(json.get("w").getAsInt(), dev.orbit.cosmetic.client.social.FloatingChats.MIN_W, 800);
			component.chatH = Clamp.clamp(json.get("h").getAsInt(), dev.orbit.cosmetic.client.social.FloatingChats.MIN_H, 600);
			component.legacyAt = new int[] {json.get("x").getAsInt(), json.get("y").getAsInt()};
			component.autoHide = !json.has("autoHide") || json.get("autoHide").getAsBoolean();
			if (json.has("accent")) {
				component.accent = json.get("accent").getAsInt() & 0xFFFFFF;
			}
			component.chat = new dev.orbit.cosmetic.client.social.FloatingChats.Window(component, UUID.fromString(json.get("friend").getAsString()), json.get("name").getAsString(),
				json.has("last") ? json.get("last").getAsString() : null);
			return component;
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** A component to show as an example (the add menu's cards). */
	static HudComponent sample(Type type) {
		return sample(type, new UUID(0, type.ordinal()));
	}

	/** An example with an ID of its own (several of a type in a bundle's card). */
	static HudComponent sample(Type type, UUID id) {
		HudComponent component = new HudComponent(id, type);
		component.sample = true;
		return component;
	}

	/** Its size as when it was added. */
	public void resetSize() {
		scale = 1;
		chatW = CHAT_W;
		chatH = CHAT_H;
		noteW = 120;
		noteH = 60;
		browserW = BrowserWindow.DEFAULT_W;
		browserH = BrowserWindow.DEFAULT_H;
		map.width = 100;
		map.height = 100;
	}

	/** Its name in lists: what it shows, and whose conversation. */
	public Component name() {
		return chat != null ? Component.translatable("orbit_cosmetic.hud.chat.title", chat.name()) : type.label();
	}

	public String variantId() {
		return type.variants.length == 0 ? "" : type.variants[Math.floorMod(variant, type.variants.length)];
	}

	/** Draws it in that variant (its ID: "arrows"...); an unknown one leaves it as it is. */
	void setVariant(String variantId) {
		int index = List.of(type.variants).indexOf(variantId);
		if (index >= 0) {
			variant = index;
		}
	}

	/** Whether the component is drawn in that variant ("hotbar", "vanilla"...). */
	public boolean isVariant(String variantId) {
		return is(variantId);
	}

	boolean is(String variantId) {
		return variantId().equals(variantId);
	}

	public boolean isLongCompass() {
		return type == Type.COMPASS && is("long");
	}

	/** The item amount's hotbar style: on the game's hotbar (not moved, not scaled), ammunition on each bow and crossbow. */
	public boolean isItemCountHotbar() {
		return type == Type.ITEM_COUNT && is("hotbar");
	}

	/** Held to its place in the game's own HUD: not moved and not scaled. */
	public boolean isAttached() {
		return isItemCountHotbar() || isRestyle();
	}

	/** Not placed: one of the game's own HUD parts (the chat, scoreboard, effects) drawn in Orbit's look where it is. */
	public boolean isRestyle() {
		return type == Type.CHAT_TABS || type == Type.SCOREBOARD || type == Type.EFFECTS;
	}

	public boolean isArmorHotbar() {
		return type == Type.ARMOR && is("hotbar");
	}

	/** Whether the item and its text swap sides (the setting applies). */
	public boolean hasItemSide() {
		return type == Type.ITEM || type == Type.ARMOR && is("full") || type == Type.SPACE_LEFT || type == Type.ITEM_COUNT && !is("hotbar");
	}

	/** Whether the text can be in the durability bar's colour (the setting applies). */
	public boolean hasDurabilityColor() {
		return (type == Type.ITEM || type == Type.ARMOR && is("full")) && (detail == Detail.DURABILITY || detail == Detail.PERCENT);
	}

	/** Whether only the item shows, without text. */
	private boolean itemOnly() {
		return detail == Detail.ITEM_ONLY && type != Type.PARTY;
	}

	/** Whether the full armour or item component's text setting applies. */
	public boolean hasDetail() {
		return type == Type.ITEM || type == Type.ARMOR && is("full") || type == Type.PARTY && (partyParts & PartyBars.DURABILITY_PART) != 0;
	}

	private @Nullable LocalPlayer player() {
		return sample ? null : Minecraft.getInstance().player;
	}

	/** Items can only be made in a world (before one, their data is not ready). */
	private static boolean itemsReady() {
		return Minecraft.getInstance().level != null;
	}

	private static Font font() {
		return Minecraft.getInstance().font;
	}

	/** Rounded up, so text that changes a little does not resize the component every frame. */
	private static int steady(int width) {
		return (width + 7) / 8 * 8;
	}

	public int width() {
		Font font = font();
		return switch (type) {
			case FPS -> snug() ? font.width(fpsText()) + 1 : Math.max(48, font.width(fpsText()) + 12);
			case COORDINATES -> is("line") ? steady(lineWidth(coordinateParts())) : Math.max(60, steady(stackedWidth(coordinateParts())));
			case ROTATION -> is("line") ? steady(lineWidth(rotationParts())) : Math.max(70, steady(stackedWidth(rotationParts())));
			case KEYSTROKES -> is("all_keys") ? 150 : 58;
			case CPS_MOUSE -> is("mouse") ? 24 : 58;
			case PAPERDOLL -> 44;
			case INVENTORY -> 166;
			case COMPASS -> isLongCompass() && !sample ? (int) Math.ceil(Minecraft.getInstance().getWindow().getGuiScaledWidth() / scale) : 150;
			case ARMOR -> {
				if (is("hotbar")) {
					yield Math.max(1, armorSlots().size()) * 20 + 2;
				}
				if (itemOnly()) {
					yield vanillaSlots ? 28 : 26;
				}
				int widest = 0;
				String[] texts = armorTexts();
				for (int slot : armorSlots()) {
					widest = Math.max(widest, font.width(texts[slot]));
				}
				yield Math.max(60, steady(widest + (vanillaSlots ? 36 : 28)));
			}
			case ITEM -> itemOnly() ? vanillaSlots ? is("off_hand") ? 35 : 28 : 26 : Math.max(60, steady(font.width(itemText()) + (vanillaSlots ? 36 : 28)));
			case TIME -> steady(lineWidth(timeParts()));
			case BIOME, DIMENSION -> steady(lineWidth(placeParts()));
			case LOOKING_AT -> {
				Look look = look();
				if (look == null) {
					// The sample: Stone, Minecraft and a pickaxe.
					yield Math.max(80, steady(font.width("Minecraft") + 34 + 20));
				}
				// The name and the health (or "Unbreakable") on one line, the mod under them.
				int first = font.width(look.name()) + (look.info().getString().isEmpty() ? 0 : 5 + font.width(look.info()));
				int widest = Math.max(first, font.width(look.mod()));
				yield Math.max(Math.max(80, extrasWidth(look.extras(), font)), steady(widest + 34 + (look.tool() != null ? 20 : 0)));
			}
			case PARTY -> is("compact") ? Math.max(76, 19 + partySlotsWidth(font) + 5)
				: Math.max(Math.max(is("vanilla") ? 198 : 140, 25 + partySlotsWidth(font) + 5), steady(partyTextWidth(font)));
			case LAST_HIT -> {
				LivingEntity target = lastHit();
				int name = font.width(target != null ? target.getDisplayName() : Component.translatable("orbit_cosmetic.hud.sample.zombie"));
				yield Math.max(110, steady(name + 44));
			}
			case PLAYER_NAME -> {
				int w = snug() ? font.width(playerName()) + 1 : Math.max(40, steady(font.width(playerName()) + 12));
				// Over the hunger bar: never past it (the name is cut).
				yield dock == DOCK_HUNGER ? Math.min(w, (int) (HUNGER_W / Math.max(0.01F, scale))) : w;
			}
			case ITEM_COUNT -> is("hotbar") ? 182 : Math.max(40, steady(font.width(boxText()) + 30));
			case SPACE_LEFT -> Math.max(40, steady(font.width(boxText()) + 30));
			case MEDIA -> mediaWidth();
			case RECORDING -> dev.orbit.cosmetic.client.video.RecordKey.indicatorWidth(font, recordingTime());
			case CHAT -> chatW;
			case BROWSER -> browserW;
			case DISCORD -> discordWidth(font);
			case NOTES -> noteW;
			case LOCATIONS -> 120;
			case ENTITIES -> 120;
			case MINIMAP -> map.round ? Math.min(map.width, map.height) : map.width;
			case WEATHER -> steady(font.width(weather().label()) + 26);
			case BATTERY -> Math.max(40, font.width(batteryText()) + 30);
			case CHAT_TABS -> sample ? 150 : chatBounds()[2];
			case SCOREBOARD, EFFECTS -> sample ? VanillaHud.sampleSize(this)[0] : restyleBounds()[2];
		};
	}

	/**
	 * Over the hunger bar with no background: only its text (and shadow), so it sits right on the bar or the hotbar
	 * with nothing around it, like the game's own numbers.
	 */
	private boolean snug() {
		return dock == DOCK_HUNGER && !background && (type == Type.FPS || type == Type.PLAYER_NAME);
	}

	public int height() {
		return switch (type) {
			case FPS -> snug() ? 9 : 14;
			case TIME, BIOME, DIMENSION, WEATHER -> 14;
			case COORDINATES -> is("line") ? 14 : 34;
			case ROTATION -> is("line") ? 14 : 34;
			case KEYSTROKES -> is("all_keys") ? 16 : 64;
			case CPS_MOUSE -> is("mouse") ? 24 : 16;
			case PAPERDOLL -> 72;
			case INVENTORY -> inventoryRows().length * 18 + 4;
			case COMPASS -> is("long") ? 16 : 20;
			case ARMOR -> is("hotbar") ? 22 : Math.max(1, armorSlots().size()) * (vanillaSlots ? SLOT_ROW : 18) + 4;
			case ITEM -> vanillaSlots ? SLOT_ROW + 2 : 20;
			case LOOKING_AT -> {
				Look look = look();
				yield 24 + (look == null ? 0 : extrasHeight(look.extras()));
			}
			case LAST_HIT -> 42;
			case PARTY -> partyHeight();
			case PLAYER_NAME -> snug() ? 9 : 14;
			case ITEM_COUNT -> is("hotbar") ? 22 : 20;
			case SPACE_LEFT -> 20;
			case MEDIA -> mediaHeight();
			case RECORDING -> dev.orbit.cosmetic.client.video.RecordKey.INDICATOR_HEIGHT;
			case CHAT -> chatH;
			case BROWSER -> browserH;
			case DISCORD -> Math.max(1, discordMembers().size()) * 16 + 2;
			case NOTES -> noteH;
			case LOCATIONS -> Math.max(1, locations().size()) * 12 + 4;
			case ENTITIES -> Math.max(1, nearEntities().size()) * 17 + 3;
			case BATTERY -> 14;
			case MINIMAP -> map.round ? Math.min(map.width, map.height) : map.height;
			case CHAT_TABS -> sample ? 80 : chatBounds()[3];
			case SCOREBOARD, EFFECTS -> sample ? VanillaHud.sampleSize(this)[1] : restyleBounds()[3];
		};
	}

	public int scaledWidth() {
		return isAttached() ? width() : Math.round(width() * scale);
	}

	public int scaledHeight() {
		return isAttached() ? height() : Math.round(height() * scale);
	}

	/** Where it is across (its group and docking included). */
	public int x(int screenWidth) {
		return HudLayout.position(this, screenWidth, Minecraft.getInstance().getWindow().getGuiScaledHeight())[0];
	}

	/** Where it is down (its group and docking included). */
	public int y(int screenHeight) {
		return HudLayout.position(this, Minecraft.getInstance().getWindow().getGuiScaledWidth(), screenHeight)[1];
	}

	/** Where it was put across, on its own. */
	int ownX(int screenWidth) {
		if (legacyAt != null && screenWidth > 0) {
			int[] at = legacyAt;
			place(at[0], at[1], screenWidth, Minecraft.getInstance().getWindow().getGuiScaledHeight());
		}
		int w = scaledWidth();
		if (legacyX >= 0) {
			// A position from before anchors: as it was, then held the new way.
			int x = Math.round(legacyX * Math.max(0, screenWidth - w));
			legacyX = -1;
			anchor = LEFT;
			ax = 0;
			placeX(x, screenWidth);
		}
		float point = ax * screenWidth;
		int x = Math.round(switch (anchor) {
			case RIGHT -> point - w;
			case CENTER -> point - w / 2F;
			default -> point;
		});
		return Clamp.clamp(x, 0, Math.max(0, screenWidth - w));
	}

	/** Where it was put down, on its own. */
	int ownY(int screenHeight) {
		if (legacyAt != null) {
			ownX(Minecraft.getInstance().getWindow().getGuiScaledWidth());
		}
		return Math.round(fy * Math.max(0, screenHeight - scaledHeight()));
	}

	/** Puts its top left corner at this place on a screen of this size (undocking it). */
	public void place(int x, int y, int screenWidth, int screenHeight) {
		if (isRestyle()) {
			return;
		}
		legacyX = -1;
		legacyAt = null;
		dock = DOCK_NONE;
		placeX(x, screenWidth);
		int roomY = screenHeight - scaledHeight();
		fy = roomY <= 0 ? 0 : Clamp.clamp(y / (float) roomY, 0, 1);
	}

	/** Holds on to its left edge, middle or right edge, whichever third of the screen it is in (or the edge it touches). */
	private void placeX(int x, int screenWidth) {
		int w = scaledWidth();
		float middle = x + w / 2F;
		if (screenWidth <= 0) {
			return;
		}
		if (align != ALIGN_AUTO) {
			// The edge chosen.
			anchor = align == ALIGN_LEFT ? LEFT : align == ALIGN_RIGHT ? RIGHT : CENTER;
			ax = Clamp.clamp((anchor == LEFT ? x : anchor == RIGHT ? x + w : middle) / screenWidth, 0, 1);
			return;
		}
		if (x <= 0 || middle < screenWidth / 3F && x + w < screenWidth) {
			anchor = LEFT;
			ax = Math.max(0, x) / (float) screenWidth;
		} else if (x + w >= screenWidth || middle > screenWidth * 2 / 3F) {
			anchor = RIGHT;
			ax = Math.min(screenWidth, x + w) / (float) screenWidth;
		} else {
			anchor = CENTER;
			ax = middle / screenWidth;
		}
	}

	/** Whether it can show now: world components need a world (a chat window set to show in menus does not). */
	public boolean available() {
		if (type == Type.CHAT && chat != null && inMenus) {
			return true;
		}
		return !type.world || Minecraft.getInstance().player != null;
	}

	// ---------------------------------------------------------------- drawing

	/** Draws it at its place; {@code preview} shows sample values where there is nothing to show (the editor). */
	public void draw(OrbitGraphics graphics, int screenWidth, int screenHeight, boolean preview, float partialTick) {
		if (!preview && !hasContent()) {
			return;
		}
		drawAt(graphics, x(screenWidth), y(screenHeight), scale, preview);
	}

	/** Whether there is something to show in game (the "looking at" and last hit components show only then). */
	private boolean hasContent() {
		return switch (type) {
			case LOOKING_AT -> look() != null;
			case LAST_HIT -> lastHit() != null;
			case PARTY -> !partyMembers().isEmpty();
			// The arrows style shows when there are none too (in red): that is when it matters.
			case ITEM_COUNT -> is("hotbar") || is("arrows") || countItemsCarried() != 0;
			case MEDIA -> dev.orbit.cosmetic.client.media.SystemMedia.track() != null;
			case RECORDING -> dev.orbit.cosmetic.client.video.Recorder.get().isRecording();
			case LOCATIONS -> !locations().isEmpty();
			case ENTITIES -> !nearEntities().isEmpty();
			case MINIMAP -> dev.orbit.cosmetic.client.map.Minimap.available();
			case WEATHER -> Weather.now() != null;
			case BATTERY -> Battery.state().percent() >= 0 && Battery.state().percent() <= batteryMost;
			// The chat itself is drawn in its place.
			case CHAT_TABS, SCOREBOARD, EFFECTS -> false;
			case DISCORD -> dev.orbit.cosmetic.client.DiscordVoice.inCall() && !discordMembers().isEmpty();
			case BROWSER -> BrowserWindow.hasPage();
			case CHAT -> chat != null && dev.orbit.cosmetic.client.social.FloatingChats.shows(chat);
			case ARMOR -> !(hideEmpty || hideEmptySlots) || !armorSlots().isEmpty() && armorSlots().stream().anyMatch(slot -> {
				ItemStack stack = armor()[slot];
				return stack == null || !stack.isEmpty();
			});
			case ITEM -> {
				ItemStack stack = heldItem();
				yield !hideEmpty || stack == null || !stack.isEmpty();
			}
			default -> true;
		};
	}

	/** Draws it with its top left corner here, at this scale. */
	public void drawAt(OrbitGraphics graphics, int x, int y, float scale, boolean preview) {
		if (type == Type.PAPERDOLL) {
			// The player model is drawn into its own picture, in screen pixels: not scaled with the pose.
			int w = Math.round(width() * scale);
			int h = Math.round(height() * scale);
			drawFrame(graphics, x, y, w, h, Math.max(1, Math.round(scale)));
			LocalPlayer player = player();
			if (player != null) {
				// Held to the body: turned to its angle, swinging a little as the player turns, the head as the player's.
				float head = Clamp.clamp(Mth.wrapDegrees(player.yHeadRot - player.yBodyRot), -75, 75);
				HudDoll.draw(graphics, player, x + 2, y + 2, x + w - 2, y + h - 2, rotation + HudInput.sway(), head, player.getXRot());
			} else if (preview) {
				drawDollPlaceholder(graphics, x, y, w, h);
			}
			return;
		}
		if (type == Type.MINIMAP) {
			// In the screen's own pixels, to stay as sharp as the screen.
			dev.orbit.cosmetic.client.map.Minimap.draw(graphics, map, x, y, Math.round(width() * scale), Math.round(height() * scale), scale, background, accent, sample);
			return;
		}
		if (type == Type.CHAT) {
			if (chat != null) {
				dev.orbit.cosmetic.client.social.FloatingChats.drawComponent(graphics, chat, x, y, scale);
			}
			return;
		}
		if (type == Type.BROWSER) {
			BrowserWindow.drawComponent(graphics, this, x, y, scale, preview, sample);
			return;
		}
		if (isAttached() && !sample) {
			scale = 1;
		}
		graphics.push();
		graphics.translate(x, y);
		graphics.scale(scale, scale);
		drawScaled(graphics, preview, x, y, scale);
		graphics.pop();
	}

	/** A plain figure where there is no entity to show (the title screen, the add menu). */
	private static void drawDollPlaceholder(OrbitGraphics graphics, int x, int y, int w, int h) {
		int unit = Math.max(1, Math.min(h / 36, w / 18));
		int cx = x + w / 2;
		int top = y + (h - 32 * unit) / 2;
		graphics.fill(cx - 4 * unit, top, cx + 4 * unit, top + 8 * unit, 0xC0A3A3AD);
		graphics.fill(cx - 4 * unit, top + 8 * unit, cx + 4 * unit, top + 20 * unit, 0x80A3A3AD);
		graphics.fill(cx - 8 * unit, top + 8 * unit, cx - 4 * unit, top + 20 * unit, 0x60A3A3AD);
		graphics.fill(cx + 4 * unit, top + 8 * unit, cx + 8 * unit, top + 20 * unit, 0x60A3A3AD);
		graphics.fill(cx - 4 * unit, top + 20 * unit, cx, top + 32 * unit, 0x70A3A3AD);
		graphics.fill(cx, top + 20 * unit, cx + 4 * unit, top + 32 * unit, 0x70A3A3AD);
	}

	private int text() {
		return 0xFF000000 | color;
	}

	private int accentColor() {
		return 0xFF000000 | accent;
	}

	/** The background: a dark panel with the accent bar on its left (when turned on). */
	private void drawFrame(OrbitGraphics graphics, int x, int y, int w, int h, int unit) {
		if (!background) {
			return;
		}
		graphics.fill(x, y, x + w, y + h, 0xB01C1C20);
		graphics.outline(x, y, w, h, 0xC02E2E35);
		graphics.fill(x, y, x + 2 * unit, y + h, accentColor());
	}

	/**
	 * Draws it in its own pixels (the pose is moved and scaled). {@code screenX}, {@code screenY} and {@code scale}
	 * are for the entity pictures, drawn in screen pixels.
	 */
	private void drawScaled(OrbitGraphics graphics, boolean preview, int screenX, int screenY, float scale) {
		Font font = font();
		LocalPlayer player = player();
		int w = width();
		int h = height();
		switch (type) {
			case FPS -> {
				drawFrame(graphics, 0, 0, w, h, 1);
				graphics.text(font, fpsText(), snug() ? 0 : 6, snug() ? 0 : 3, text(), !background);
			}
			case COORDINATES, ROTATION, TIME, BIOME, DIMENSION -> {
				drawFrame(graphics, 0, 0, w, h, 1);
				List<String[]> parts = type == Type.COORDINATES ? coordinateParts() : type == Type.ROTATION ? rotationParts() : type == Type.TIME ? timeParts() : placeParts();
				if (type == Type.TIME || type == Type.BIOME || type == Type.DIMENSION || is("line")) {
					int x = 6;
					for (String[] part : parts) {
						x = drawPart(graphics, font, part, x, 3) + 7;
					}
				} else {
					int labelWidth = labelWidth(parts);
					for (int i = 0; i < parts.size(); i++) {
						String[] part = parts.get(i);
						if (part[1].isEmpty()) {
							graphics.text(font, part[0], 6, 3 + i * 10, Theme.MUTED, false);
						} else {
							graphics.text(font, part[0], 6, 3 + i * 10, accentColor(), false);
							graphics.text(font, part[1], 6 + labelWidth + 4, 3 + i * 10, text(), false);
						}
					}
				}
			}
			case KEYSTROKES -> {
				if (is("all_keys")) {
					drawAllKeys(graphics, font, preview);
				} else {
					drawKeystrokes(graphics, font);
				}
			}
			case CPS_MOUSE -> drawCps(graphics, font);
			case INVENTORY -> {
				drawFrame(graphics, 0, 0, w, h, 1);
				int[] rows = inventoryRows();
				for (int r = 0; r < rows.length; r++) {
					for (int column = 0; column < 9; column++) {
						int i = rows[r] * 9 + column;
						int sx = 4 + column * 18;
						int sy = 2 + r * 18;
						graphics.fill(sx, sy, sx + 16, sy + 16, 0x40000000);
						ItemStack stack = player == null ? sampleInventory(i) : player.getInventory().getItem(9 + i);
						if (!stack.isEmpty()) {
							graphics.item(stack, sx, sy);
							graphics.itemDecorations(font, stack, sx, sy);
						}
					}
				}
			}
			case COMPASS -> {
				// In the Nether and the End it spins like the game's compass (no waypoint marks then).
				float yRot = spins() ? (float) (Spin.COMPASS.turn() * 360) : player == null ? 30 : player.getYRot();
				if (is("long")) {
					drawLongCompass(graphics, font, yRot);
				} else {
					drawCompass(graphics, font, yRot);
				}
			}
			case ARMOR -> {
				if (is("hotbar")) {
					drawArmorHotbar(graphics, font);
				} else {
					drawFrame(graphics, 0, 0, w, h, 1);
					ItemStack[] armor = armor();
					String[] texts = armorTexts();
					List<Integer> slots = armorSlots();
					for (int row = 0; row < slots.size(); row++) {
						int i = slots.get(row);
						boolean low = armor[i] == null ? i == 3 : isLow(armor[i]);
						if (vanillaSlots) {
							drawSlotRow(graphics, font, armor[i], texts[i], low, 3, 2 + row * SLOT_ROW, false, itemRight, w);
						} else {
							drawItemRow(graphics, font, armor[i], texts[i], low, 5, 2 + row * 18, itemRight, w);
						}
					}
				}
			}
			case ITEM -> {
				drawFrame(graphics, 0, 0, w, h, 1);
				ItemStack stack = heldItem();
				if (vanillaSlots) {
					drawSlotRow(graphics, font, stack, itemText(), stack != null && isLow(stack), 3, 1, is("off_hand"), itemRight, w);
				} else {
					drawItemRow(graphics, font, stack, itemText(), stack != null && isLow(stack), 5, 2, itemRight, w);
				}
			}
			case LOOKING_AT -> drawLookingAt(graphics, font, preview, screenX, screenY, scale);
			case LAST_HIT -> drawLastHit(graphics, font, screenX, screenY, scale);
			case PARTY -> drawParty(graphics, font);
			case PLAYER_NAME -> {
				drawFrame(graphics, 0, 0, w, h, 1);
				// Cut where it is narrower than the name (over the hunger bar).
				graphics.text(font, Theme.clip(font, playerName(), snug() ? w - 1 : w - 10), snug() ? 0 : 6, snug() ? 0 : 3, text(), !background);
			}
			case ITEM_COUNT -> {
				if (is("hotbar")) {
					drawAmmo(graphics, font, preview);
				} else {
					drawBox(graphics, font, w, h);
				}
			}
			case SPACE_LEFT -> drawBox(graphics, font, w, h);
			case DISCORD -> drawDiscord(graphics, font);
			case NOTES -> drawNote(graphics, font);
			case LOCATIONS -> drawLocations(graphics, font);
			case ENTITIES -> drawEntities(graphics, font, screenX, screenY, scale);
			case WEATHER -> {
				drawFrame(graphics, 0, 0, w, h, 1);
				Weather weather = weather();
				weather.draw(graphics, 6, 3);
				graphics.text(font, weather.label(), 20, 3, text(), !background);
			}
			case BATTERY -> drawBattery(graphics, font);
			case CHAT_TABS -> {
				// In a world the chat itself is there.
				if (sample || Minecraft.getInstance().level == null) {
					dev.orbit.cosmetic.client.chat.ChatTabs.drawSample(graphics, font, this, w, h);
				}
			}
			case SCOREBOARD, EFFECTS -> {
				// In a world the game's own are there, in this look; an example where there are none.
				if (sample || Minecraft.getInstance().level == null || !VanillaHud.drawn(type)) {
					if (type == Type.SCOREBOARD) {
						VanillaHud.drawScoreboardSample(graphics, this, 0, 0);
					} else {
						VanillaHud.drawEffectsSample(graphics, this, 0, 0);
					}
				}
			}
			case MEDIA -> drawMedia(graphics, font, screenX, screenY, scale);
			case RECORDING -> {
				drawFrame(graphics, 0, 0, w, h, 1);
				dev.orbit.cosmetic.client.video.RecordKey.drawIndicator(graphics, font, recordingTime(), text());
			}
			default -> {
			}
		}
	}

	// ---------------------------------------------------------------- player name, item amount, media

	/** The player's name as the server shows it in the player list (ranks, colours), else their name. */
	private Component playerName() {
		LocalPlayer player = player();
		if (player == null) {
			return Component.literal(Minecraft.getInstance().getUser().getName());
		}
		var connection = Minecraft.getInstance().getConnection();
		var info = connection == null ? null : connection.getPlayerInfo(player.getUUID());
		Component listed = info == null ? null : info.getTabListDisplayName();
		return listed != null ? listed : player.getDisplayName();
	}

	/** The chosen item, as a stack to draw (null before items are ready or for an unknown ID). */
	private @Nullable ItemStack countStack() {
		if (!itemsReady() && !sample) {
			return null;
		}
		Identifier id = Identifier.tryParse(countItem);
		if (id == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id) || !itemsReady()) {
			return null;
		}
		return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(id));
	}

	/** How many the player carries (inventory, bundles, shulker boxes); 64 as a sample. */
	private int countItemsCarried() {
		LocalPlayer player = player();
		ItemStack stack = countStack();
		if (player == null || stack == null) {
			return 64;
		}
		return ItemCounts.count(player, stack.getItem());
	}

	private String countText() {
		return Integer.toString(countItemsCarried());
	}

	/** The arrows style's ammunition and how many (-1: none needed, in creative); a sample without a player. */
	private ItemCounts.@Nullable Quiver quiver() {
		LocalPlayer player = player();
		if (player == null) {
			return itemsReady() || sample ? new ItemCounts.Quiver(itemsReady() ? new ItemStack(Items.ARROW) : null, 64) : null;
		}
		return ItemCounts.quiver(player);
	}

	/** Empty inventory slots (or taken ones, in the other style); 15 empty as a sample. */
	private int slotsCounted() {
		LocalPlayer player = player();
		int empty = 15;
		if (player != null) {
			empty = 0;
			for (int slot = 0; slot < INVENTORY_SLOTS; slot++) {
				if (player.getInventory().getItem(slot).isEmpty()) {
					empty++;
				}
			}
		}
		return is("used_slots") ? INVENTORY_SLOTS - empty : empty;
	}

	/** The number in a box (the item amount, its arrows style, the space left). */
	private String boxText() {
		if (type == Type.SPACE_LEFT) {
			return Integer.toString(slotsCounted());
		}
		if (is("arrows")) {
			ItemCounts.Quiver quiver = quiver();
			int count = quiver == null ? 64 : quiver.count();
			return count < 0 ? "\u221E" : Integer.toString(count);
		}
		return countText();
	}

	/** In red when it runs out: no items (or arrows) left, no slot left (or all taken). */
	private boolean boxEmpty() {
		if (type == Type.SPACE_LEFT) {
			return is("used_slots") ? slotsCounted() == INVENTORY_SLOTS : slotsCounted() == 0;
		}
		if (is("arrows")) {
			ItemCounts.Quiver quiver = quiver();
			return quiver != null && quiver.count() == 0;
		}
		return countItemsCarried() == 0;
	}

	private @Nullable ItemStack boxStack() {
		if (type == Type.SPACE_LEFT) {
			return itemsReady() ? new ItemStack(Items.CHEST) : null;
		}
		if (is("arrows")) {
			ItemCounts.Quiver quiver = quiver();
			return quiver == null ? null : quiver.ammo();
		}
		return countStack();
	}

	/** An item and a number: the item on the left (or the right) and the number beside it. */
	private void drawBox(OrbitGraphics graphics, Font font, int w, int h) {
		drawFrame(graphics, 0, 0, w, h, 1);
		ItemStack shown = boxStack();
		String text = boxText();
		int x = itemRight ? w - 21 : 5;
		if (shown != null) {
			graphics.item(shown, x, 2);
		}
		graphics.text(font, text, itemRight ? x - 4 - font.width(text) : 25, 6, boxEmpty() ? 0xFFFF5555 : text(), !background);
	}

	/** On the hotbar: each bow and crossbow's ammunition, at the slot's top right (the durability bar stays visible below). */
	private void drawAmmo(OrbitGraphics graphics, Font font, boolean preview) {
		LocalPlayer player = player();
		if (player == null) {
			if (preview) {
				// The sample: a hotbar's outline, a bow in its first slot with 64 arrows.
				graphics.outline(0, 0, 182, 22, 0x80FFFFFF);
				if (itemsReady()) {
					graphics.item(new ItemStack(Items.BOW), 3, 3);
				}
				graphics.text(font, "64", 3 + 17 - font.width("64"), 2, text(), true);
			}
			return;
		}
		for (int slot = 0; slot < 9; slot++) {
			int ammo = ItemCounts.ammo(player, player.getInventory().getItem(slot));
			if (ammo == -2) {
				continue;
			}
			String count = ammo == -1 ? "\u221E" : Integer.toString(ammo);
			int x = 3 + slot * 20;
			graphics.text(font, count, x + 17 - font.width(count), 2, ammo == 0 ? 0xFFFF5555 : text(), true);
		}
	}

	private static String recordingTime() {
		return dev.orbit.cosmetic.client.video.Recorder.get().isRecording() ? dev.orbit.cosmetic.client.video.RecordKey.time() : "0:00";
	}

	// ---------------------------------------------------------------- notes, locations, entities, battery

	/** Where the game's scoreboard or effects are, in this look. */
	private int[] restyleBounds() {
		var window = Minecraft.getInstance().getWindow();
		return VanillaHud.bounds(this, window.getGuiScaledWidth(), window.getGuiScaledHeight());
	}

	private static int[] chatBounds() {
		var window = Minecraft.getInstance().getWindow();
		return dev.orbit.cosmetic.client.chat.ChatTabs.bounds(window.getGuiScaledWidth(), window.getGuiScaledHeight());
	}

	private void drawNote(OrbitGraphics graphics, Font font) {
		drawFrame(graphics, 0, 0, noteW, noteH, 1);
		String text = sample ? Component.translatable("orbit_cosmetic.hud.sample.note").getString() : noteText;
		boolean empty = text.isBlank();
		Component shown = Component.literal(empty ? Component.translatable("orbit_cosmetic.hud.notes.empty").getString() : dev.orbit.cosmetic.client.chat.EmojiText.display(text));
		int y = 4;
		for (net.minecraft.util.FormattedCharSequence line : font.split(shown, noteW - 12)) {
			if (y + 8 > noteH) {
				break;
			}
			graphics.text(font, line, 7, y, empty ? Theme.FAINT : text(), false);
			y += 10;
		}
	}

	private static final List<Waypoint> SAMPLE_LOCATIONS = List.of(new Waypoint(new UUID(0, 1), "Home", "", 40, 64, 70, 0x3A9D4A),
		new Waypoint(new UUID(0, 2), "Village", "", -300, 64, 120, 0xD6B21E));

	private List<Waypoint> locations() {
		List<Waypoint> shown = sample ? SAMPLE_LOCATIONS : dev.orbit.cosmetic.client.waypoint.Waypoints.shown();
		return shown.size() > rowsMost ? shown.subList(0, rowsMost) : shown;
	}

	private void drawLocations(OrbitGraphics graphics, Font font) {
		int w = width();
		drawFrame(graphics, 0, 0, w, height(), 1);
		LocalPlayer player = player();
		List<Waypoint> locations = locations();
		if (locations.isEmpty()) {
			graphics.text(font, Component.translatable("orbit_cosmetic.hud.locations.empty"), 7, 4, Theme.FAINT, false);
		}
		int y = 3;
		for (Waypoint waypoint : locations) {
			dev.orbit.cosmetic.client.waypoint.Waypoints.drawIcon(graphics, 9, y + 4, 2, waypoint, 0xFF);
			double px = player == null ? 0 : player.getX();
			double py = player == null ? 64 : player.getY();
			double pz = player == null ? 0 : player.getZ();
			String distance = Waypoint.distanceText(waypoint.distance(px, py, pz));
			int dx = w - 18 - font.width(distance);
			graphics.text(font, Theme.clip(font, Component.literal(waypoint.name), dx - 19), 15, y + 1, text(), false);
			graphics.text(font, distance, dx, y + 1, Theme.MUTED, false);
			// Which way, from where the player looks: ahead is up.
			double turn = Math.toRadians(Mth.wrapDegrees(waypoint.yawFrom(px, pz) - (player == null ? 30 : player.getYRot())));
			drawArrow(graphics, w - 9, y + 4, turn, accentColor());
			y += 12;
		}
	}

	/** A small arrow turned clockwise from up. */
	private static void drawArrow(OrbitGraphics graphics, int x, int y, double turn, int color) {
		double ux = Math.sin(turn);
		double uy = -Math.cos(turn);
		for (double along = -4; along <= 4; along += 0.5) {
			// A triangle: wide at the back.
			double half = (4 - along) / 8 * 3;
			for (double across = -half; across <= half; across += 0.5) {
				int px = (int) Math.round(x + ux * along - uy * across);
				int py = (int) Math.round(y + uy * along + ux * across);
				graphics.fill(px, py, px + 1, py + 1, color);
			}
		}
	}

	/** Something near: the creature (null in the example), its name and distance. */
	private record Near(@Nullable LivingEntity entity, Component name, double distance) {
	}

	private static final List<Near> SAMPLE_NEAR = List.of(new Near(null, Component.literal("Alex"), 6), new Near(null, Component.literal("Zombie"), 14));
	private List<Near> near = List.of();
	private int nearTick = -1;

	private List<Near> nearEntities() {
		LocalPlayer player = player();
		Minecraft minecraft = Minecraft.getInstance();
		if (player == null || minecraft.level == null) {
			return SAMPLE_NEAR;
		}
		// Looked for five times a second.
		int tick = player.tickCount / 4;
		if (tick != nearTick) {
			nearTick = tick;
			List<Near> found = new java.util.ArrayList<>();
			for (Entity entity : minecraft.level.entitiesForRendering()) {
				if (entity instanceof LivingEntity living && living != player && living.isAlive() && !living.isInvisibleTo(player)
					&& !(living instanceof net.minecraft.world.entity.decoration.ArmorStand) && (!is("players") || living instanceof net.minecraft.world.entity.player.Player)
					&& living.distanceTo(player) <= entityRadius) {
					found.add(new Near(living, living.getDisplayName(), living.distanceTo(player)));
				}
			}
			found.sort(java.util.Comparator.comparingDouble(Near::distance));
			near = found.size() > rowsMost ? List.copyOf(found.subList(0, rowsMost)) : found;
		}
		return near;
	}

	private void drawEntities(OrbitGraphics graphics, Font font, int screenX, int screenY, float scale) {
		int w = width();
		drawFrame(graphics, 0, 0, w, height(), 1);
		List<Near> found = nearEntities();
		if (found.isEmpty()) {
			graphics.text(font, Component.translatable("orbit_cosmetic.hud.entities.empty"), 7, 5, Theme.FAINT, false);
		}
		int y = 2;
		for (Near each : found) {
			graphics.fill(5, y, 20, y + 15, 0x40000000);
			if (each.entity() instanceof net.minecraft.client.player.AbstractClientPlayer other) {
				dev.orbit.cosmetic.client.gfx.Faces.face(graphics, dev.orbit.cosmetic.client.gfx.OrbitSkin.of(other), 7, y + 2, 11);
			} else if (each.entity() != null) {
				graphics.pop();
				int x0 = screenX + Math.round(5 * scale);
				int y0 = screenY + Math.round(y * scale);
				HudDoll.head(graphics, each.entity(), x0, y0, x0 + Math.round(15 * scale), y0 + Math.round(15 * scale));
				graphics.push();
				graphics.translate(screenX, screenY);
				graphics.scale(scale, scale);
			} else {
				Theme.icon(graphics, "player", 8, y + 3, Theme.MUTED);
			}
			String distance = Math.round(each.distance()) + " m";
			int dx = w - 5 - font.width(distance);
			graphics.text(font, Theme.clip(font, each.name(), dx - 27), 24, y + 4, text(), false);
			graphics.text(font, distance, dx, y + 4, Theme.MUTED, false);
			y += 17;
		}
	}

	/** The weather now, or rain as an example. */
	private Weather weather() {
		Weather now = sample ? null : Weather.now();
		return now == null ? Weather.RAIN : now;
	}

	private String batteryText() {
		int percent = sample || Battery.state().percent() < 0 ? 80 : Battery.state().percent();
		return percent + "%";
	}

	private void drawBattery(OrbitGraphics graphics, Font font) {
		drawFrame(graphics, 0, 0, width(), height(), 1);
		Battery.State state = Battery.state();
		int percent = sample || state.percent() < 0 ? 80 : state.percent();
		int color = percent <= 20 && !state.charging() ? 0xFFFF5555 : state.charging() && !sample ? 0xFF55FF55 : accentColor();
		graphics.outline(6, 3, 15, 8, text());
		graphics.fill(21, 5, 22, 9, text());
		graphics.fill(8, 5, 8 + Math.max(1, Math.round(11 * percent / 100F)), 9, color);
		graphics.text(font, batteryText(), 26, 3, text(), false);
	}

	/** The marks of the waypoints on a compass {@code perDegree} pixels a degree wide, along {@code y}. */
	private void drawCompassMarks(OrbitGraphics graphics, float heading, float perDegree, int w, int y) {
		LocalPlayer player = player();
		if (player == null) {
			return;
		}
		List<Waypoint> shown = dev.orbit.cosmetic.client.waypoint.Waypoints.shown();
		for (int i = shown.size() - 1; i >= 0; i--) {
			Waypoint waypoint = shown.get(i);
			float delta = Mth.wrapDegrees((float) waypoint.yawFrom(player.getX(), player.getZ()) + 180 - heading);
			int px = Math.round(w / 2F + delta * perDegree);
			// Out of what it shows: smaller, at that end.
			boolean inside = px >= 4 && px <= w - 4;
			dev.orbit.cosmetic.client.waypoint.Waypoints.drawIcon(graphics, Clamp.clamp(px, 4, w - 4), y, inside ? 2 : 1, waypoint, inside ? 0xFF : 0x90);
		}
	}

	// ---------------------------------------------------------------- Discord

	private static final List<DiscordCall.Member> SAMPLE_CALL = List.of(new DiscordCall.Member("a", "Alex", null, false, false, true),
		new DiscordCall.Member("b", "Steve", null, true, false, false), new DiscordCall.Member("c", "Efe", null, true, true, false));

	private boolean discord(int part) {
		return (discordParts & part) != 0;
	}

	/** Who is shown: everyone in the call, or who is talking; an example where there is no call. */
	private List<DiscordCall.Member> discordMembers() {
		boolean example = sample || !dev.orbit.cosmetic.client.DiscordVoice.inCall();
		List<DiscordCall.Member> all = example ? SAMPLE_CALL : dev.orbit.cosmetic.client.DiscordVoice.members();
		return discord(DISCORD_TALKING) ? all.stream().filter(DiscordCall.Member::talking).limit(24).toList() : all.stream().limit(24).toList();
	}

	private boolean showsName(DiscordCall.Member member) {
		return !discord(DISCORD_NO_NAMES) && (!discord(DISCORD_TALKING_NAMES) || member.talking());
	}

	private int discordWidth(Font font) {
		int widest = 0;
		for (DiscordCall.Member member : discordMembers()) {
			// Space for every name that can show, so the component does not change its width as people talk.
			int name = discord(DISCORD_NO_NAMES) ? 0 : Math.min(120, font.width(member.name())) + 5;
			widest = Math.max(widest, name + (member.muted() || member.deafened() ? 12 : 0));
		}
		return Math.max(22, 6 + (discord(DISCORD_NO_FACES) ? discord(DISCORD_NO_NAMES) ? 12 : 0 : 17) + widest);
	}

	private void drawDiscord(OrbitGraphics graphics, Font font) {
		drawFrame(graphics, 0, 0, width(), height(), 1);
		int y = 2;
		for (DiscordCall.Member member : discordMembers()) {
			int x = 6;
			int talking = 0xFF3BA55D;
			if (!discord(DISCORD_NO_FACES)) {
				Identifier picture = sample ? null : dev.orbit.cosmetic.client.DiscordVoice.picture(member);
				if (member.talking()) {
					graphics.fill(x - 1, y, x + 13, y + 14, talking);
				}
				if (picture != null) {
					graphics.image(picture, x, y + 1, x + 12, y + 13, 0, 1, 0, 1);
				} else {
					graphics.fill(x, y + 1, x + 12, y + 13, 0xFF4E5058);
					Theme.icon(graphics, "player", x + 1, y + 2, Theme.TEXT);
				}
				x += 17;
			} else if (discord(DISCORD_NO_NAMES)) {
				// Neither: a dot that lights up.
				graphics.fill(x + 2, y + 4, x + 8, y + 10, member.talking() ? talking : 0xFF4E5058);
				x += 12;
			}
			if (showsName(member)) {
				String name = font.plainSubstrByWidth(member.name(), 120);
				graphics.text(font, name, x, y + 3, member.talking() && discord(DISCORD_NO_FACES) ? talking : member.talking() ? text() : fadedText(), false);
				x += font.width(name) + 5;
			}
			if (member.deafened() || member.muted()) {
				Theme.icon(graphics, member.deafened() ? "deaf" : "mic_off", x - 1, y + 2, 0xFFED4245);
			}
			y += 16;
		}
	}

	private int fadedText() {
		return 0xB0000000 | color;
	}

	private boolean media(int part) {
		return (mediaParts & part) != 0;
	}

	/** The big style's cover: as wide as the component, or nothing. */
	private int bigArt() {
		return media(MEDIA_ART) ? 110 : 0;
	}

	private int mediaWidth() {
		if (is("big")) {
			return 120;
		}
		if ((mediaParts & (MEDIA_TITLE | MEDIA_ARTIST | MEDIA_BAR | MEDIA_TIME)) == 0) {
			// Only the cover and the buttons.
			return Math.max(24, (media(MEDIA_ART) ? 46 : 8) + (media(MEDIA_BUTTONS) ? 42 : 0));
		}
		return media(MEDIA_ART) ? 170 : 129;
	}

	private int mediaHeight() {
		if (is("big")) {
			return Math.max(14, (media(MEDIA_ART) ? bigArt() + 9 : 5) + mediaTextHeight() + (media(MEDIA_BAR) ? 7 : 0)
				+ (media(MEDIA_TIME) ? 10 : 0) + (media(MEDIA_BUTTONS) ? 14 : 0) + 2);
		}
		boolean bottomRow = media(MEDIA_BAR) || media(MEDIA_TIME);
		int text = 4 + mediaTextHeight() + (bottomRow ? (media(MEDIA_BAR) ? 5 : 0) + (media(MEDIA_TIME) ? 10 : 2) : media(MEDIA_BUTTONS) ? 14 : 1);
		return Math.max(media(MEDIA_ART) ? 44 : 16, text);
	}

	private int mediaTextHeight() {
		return (media(MEDIA_TITLE) ? 10 : 0) + (media(MEDIA_ARTIST) ? 10 : 0);
	}

	/**
	 * The media playing: cover, title, artist, how far along, and the buttons (clicked with a screen open), each shown
	 * or not. The big style has the cover on top and the rest under it.
	 */
	private void drawMedia(OrbitGraphics graphics, Font font, int screenX, int screenY, float scale) {
		int w = width();
		int h = height();
		boolean big = is("big");
		drawFrame(graphics, 0, 0, w, h, 1);
		var track = sample ? null : dev.orbit.cosmetic.client.media.SystemMedia.track();
		boolean supported = dev.orbit.cosmetic.client.media.SystemMedia.supported();
		String title = track != null ? track.title() : supported ? Component.translatable("orbit_cosmetic.hud.sample.song").getString()
			: Component.translatable("orbit_cosmetic.hud.media.unsupported").getString();
		String artist = track != null ? track.artist() : supported ? "Orbit" : "";
		boolean playing = track == null || track.playing();
		if (media(MEDIA_ART)) {
			// The cover (a note while it loads, or for a player that has none).
			int size = big ? bigArt() : 36;
			int top = big ? 5 : Math.max(4, (h - size) / 2);
			Identifier cover = track == null ? null : dev.orbit.cosmetic.client.media.SystemMedia.cover(track);
			if (cover != null) {
				graphics.image(cover, 5, top, 5 + size, top + size, 0, 1, 0, 1);
			} else {
				graphics.fill(5, top, 5 + size, top + size, 0xFF26262C);
				Theme.icon(graphics, "play", 5 + (size - 9) / 2, top + (size - 9) / 2, Theme.FAINT);
			}
		}
		int x = !big && media(MEDIA_ART) ? 46 : 6;
		int textWidth = w - x - 5;
		int y = big ? media(MEDIA_ART) ? bigArt() + 9 : 5 : media(MEDIA_ART) && h == 44 ? Math.max(5, (h - mediaContentHeight()) / 2) : 4;
		long now = System.currentTimeMillis();
		if (media(MEDIA_TITLE)) {
			mediaText(graphics, font, title, x, y, textWidth, big, text(), now);
			y += 10;
		}
		if (media(MEDIA_ARTIST)) {
			mediaText(graphics, font, artist, x, y, textWidth, big, Theme.MUTED, now);
			y += 10;
		}
		long length = track != null ? track.lengthMs() : 214_000;
		long position = track != null ? track.positionNow(now) : 61_000;
		// Beside the bar and the time, or under them in the big style.
		boolean buttonsBeside = !big && media(MEDIA_BUTTONS);
		int barTop = y + 2;
		if (media(MEDIA_BAR)) {
			int barW = textWidth - (buttonsBeside ? 41 : 0);
			graphics.fill(x, barTop, x + barW, barTop + 2, 0x60FFFFFF);
			if (length > 0) {
				graphics.fill(x, barTop, x + Math.round(barW * Math.min(1F, position / (float) length)), barTop + 2, accentColor());
			}
			y += big ? 7 : 6;
		}
		if (media(MEDIA_TIME)) {
			String times = clock(position) + (length > 0 ? " / " + clock(length) : "");
			graphics.text(font, times, big ? x + Math.max(0, (textWidth - font.width(times)) / 2) : x, y + 1, Theme.FAINT, false);
			y += 10;
		}
		if (media(MEDIA_BUTTONS)) {
			boolean alone = !big && (mediaParts & (MEDIA_TITLE | MEDIA_ARTIST | MEDIA_BAR | MEDIA_TIME)) == 0;
			int bx = big ? (w - 35) / 2 : alone ? x + 2 : w - 40;
			int by = big ? y + 3 : alone ? (h - 9) / 2 : Math.max(barTop - 3, h - 19);
			Theme.icon(graphics, "back", bx, by, text());
			if (playing) {
				graphics.fill(bx + 15, by, bx + 17, by + 9, text());
				graphics.fill(bx + 19, by, bx + 21, by + 9, text());
			} else {
				Theme.icon(graphics, "play", bx + 13, by, text());
			}
			Theme.icon(graphics, "forward", bx + 26, by, text());
			if (track != null) {
				MediaButtons.place(this, screenX, screenY, scale, bx, by);
			}
		}
	}

	private int mediaContentHeight() {
		return mediaTextHeight() + (media(MEDIA_BAR) ? 6 : 0) + (media(MEDIA_TIME) ? 10 : 0);
	}

	private static void mediaText(OrbitGraphics graphics, Font font, String text, int x, int y, int width, boolean centred, int color, long now) {
		String shown = scrolled(font, text, width, now);
		graphics.text(font, shown, centred ? x + Math.max(0, (width - font.width(shown)) / 2) : x, y, color, false);
	}

	/**
	 * A text too long for its place, scrolling a character at a time: it waits at the start, moves until its end shows,
	 * waits there, and starts over.
	 */
	private static String scrolled(Font font, String text, int width, long now) {
		if (font.width(text) <= width) {
			return text;
		}
		int last = 0;
		while (last < text.length() - 1 && font.width(text.substring(last)) > width) {
			last++;
		}
		int wait = 2000;
		int step = 180;
		long at = now % (wait * 2L + last * (long) step);
		int start = at < wait ? 0 : (int) Math.min(last, (at - wait) / step);
		if (start > 0 && Character.isLowSurrogate(text.charAt(start))) {
			start--;
		}
		return font.plainSubstrByWidth(text.substring(start), width);
	}

	private static String clock(long millis) {
		long seconds = millis / 1000;
		return seconds >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
			: String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
	}

	/** An accent label and a value, at x; returns where it ends. */
	private int drawPart(OrbitGraphics graphics, Font font, String[] part, int x, int y) {
		if (part[1].isEmpty()) {
			graphics.text(font, part[0], x, y, Theme.MUTED, false);
			return x + font.width(part[0]);
		}
		graphics.text(font, part[0], x, y, accentColor(), false);
		x += font.width(part[0]) + 3;
		graphics.text(font, part[1], x, y, text(), false);
		return x + font.width(part[1]);
	}

	private static int lineWidth(List<String[]> parts) {
		Font font = font();
		int width = 12 - 7;
		for (String[] part : parts) {
			width += font.width(part[0]) + (part[1].isEmpty() ? 0 : 3 + font.width(part[1])) + 7;
		}
		return width;
	}

	private static int labelWidth(List<String[]> parts) {
		int width = 0;
		for (String[] part : parts) {
			if (!part[1].isEmpty()) {
				width = Math.max(width, font().width(part[0]));
			}
		}
		return width;
	}

	/** One part a line, the values lined up after the widest label (a part without a value takes the line alone). */
	private static int stackedWidth(List<String[]> parts) {
		Font font = font();
		int labels = labelWidth(parts);
		int width = 0;
		for (String[] part : parts) {
			width = Math.max(width, part[1].isEmpty() ? font.width(part[0]) : labels + 4 + font.width(part[1]));
		}
		return width + 12;
	}

	/** X, Y and Z, as labels and values. */
	private List<String[]> coordinateParts() {
		LocalPlayer player = player();
		double[] pos = player == null ? new double[] {128.5, 64, -42.5} : new double[] {player.getX(), player.getY(), player.getZ()};
		String[] axes = {"X", "Y", "Z"};
		String[][] parts = new String[3][];
		for (int i = 0; i < 3; i++) {
			parts[i] = new String[] {axes[i], String.format(Locale.ROOT, "%.1f", pos[i])};
		}
		return List.of(parts);
	}

	/** Yaw, pitch and the way the player faces. */
	private List<String[]> rotationParts() {
		LocalPlayer player = player();
		float yaw = player == null ? 90 : Mth.wrapDegrees(player.getYRot());
		float pitch = player == null ? 12 : player.getXRot();
		String facing = Component.translatable((is("line") ? "orbit_cosmetic.hud.dir." : "orbit_cosmetic.hud.facing.") + facing(yaw)).getString();
		return List.of(new String[] {Component.translatable("orbit_cosmetic.hud.yaw").getString(), String.format(Locale.ROOT, "%.1f°", yaw)},
			new String[] {Component.translatable("orbit_cosmetic.hud.pitch").getString(), String.format(Locale.ROOT, "%.1f°", pitch)},
			new String[] {facing, ""});
	}

	/**
	 * Whether it spins now like the game's compass or clock: the compass, or the world's time, in the Nether or the End
	 * (not set to work in every dimension; never as a sample).
	 */
	private boolean spins() {
		return !sample && !everyDimension && (type == Type.COMPASS || type == Type.TIME && !is("real_time")) && Spin.here();
	}

	/** The biome or the dimension the player is in, after its label. */
	private List<String[]> placeParts() {
		var level = Minecraft.getInstance().level;
		LocalPlayer player = player();
		String label = Component.translatable(type == Type.BIOME ? "orbit_cosmetic.hud.biome" : "orbit_cosmetic.hud.dimension").getString();
		String id;
		if (sample || level == null || player == null) {
			id = type == Type.BIOME ? "minecraft:cherry_grove" : "minecraft:overworld";
		} else if (type == Type.BIOME) {
			//? if >=1.21.11 {
			id = level.getBiome(player.blockPosition()).unwrapKey().map(key -> key.identifier().toString()).orElse("");
			//?} else
			/*id = level.getBiome(player.blockPosition()).unwrapKey().map(key -> key.location().toString()).orElse("");*/
		} else {
			id = dev.orbit.cosmetic.client.waypoint.Waypoints.dimension();
		}
		return List.<String[]>of(new String[] {label, placeName(id, type == Type.BIOME ? "biome" : "dimension")});
	}

	/**
	 * A biome's or dimension's name: the game's (or its mod's) translation ("biome.minecraft.cherry_grove"), Orbit's
	 * for the game's three dimensions, else its id made readable ("twilight_forest" as "Twilight Forest").
	 */
	private static String placeName(String id, String kind) {
		int colon = id.indexOf(':');
		String namespace = colon < 0 ? "minecraft" : id.substring(0, colon);
		String path = colon < 0 ? id : id.substring(colon + 1);
		var language = net.minecraft.locale.Language.getInstance();
		for (String key : new String[] {"orbit_cosmetic.hud." + kind + "." + namespace + "." + path.replace('/', '.'), kind + "." + namespace + "." + path.replace('/', '.')}) {
			if (language.has(key)) {
				return language.getOrDefault(key);
			}
		}
		StringBuilder name = new StringBuilder();
		for (String word : path.substring(path.lastIndexOf('/') + 1).split("_")) {
			if (!word.isEmpty()) {
				name.append(name.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
			}
		}
		return name.toString();
	}

	/** The world's day and time of day, or the time on the computer's clock. */
	private List<String[]> timeParts() {
		if (is("real_time")) {
			LocalTime now = sample ? LocalTime.of(21, 4) : LocalTime.now();
			return List.<String[]>of(new String[] {Component.translatable("orbit_cosmetic.hud.time.real").getString(), String.format(Locale.ROOT, "%02d:%02d", now.getHour(),
				now.getMinute())});
		}
		var level = Minecraft.getInstance().level;
		// The sample: day 12, 13:45.
		long ticks = sample || level == null ? 11 * 24000 + 7750 : level.getDefaultClockTime();
		if (spins()) {
			// In the Nether and the End the time of day spins like the game's clock, and the day count goes wild with it.
			double turn = Spin.CLOCK.turn();
			ticks = (long) (turn * 99_991) % 999 * 24000 + Math.round(turn * 24000) % 24000;
		}
		long day = ticks / 24000 + 1;
		// Tick 0 is six in the morning.
		long ofDay = Math.floorMod(ticks, 24000L);
		int hours = (int) ((ofDay / 1000 + 6) % 24);
		int minutes = (int) (ofDay % 1000 * 60 / 1000);
		return List.<String[]>of(new String[] {Component.translatable("orbit_cosmetic.hud.time.day", day).getString(), String.format(Locale.ROOT, "%02d:%02d", hours, minutes)});
	}

	/** W, A S D, the space bar, Sneak and Sprint: keys light up in the accent colour while pressed. */
	private void drawKeystrokes(OrbitGraphics graphics, Font font) {
		var options = Minecraft.getInstance().options;
		key(graphics, font, options.keyUp, 20, 0, 18, 18, null);
		key(graphics, font, options.keyLeft, 0, 20, 18, 18, null);
		key(graphics, font, options.keyDown, 20, 20, 18, 18, null);
		key(graphics, font, options.keyRight, 40, 20, 18, 18, null);
		key(graphics, font, options.keyJump, 0, 40, 58, 9, "");
		key(graphics, font, options.keyShift, 0, 51, 28, 13, Component.translatable("orbit_cosmetic.hud.sneak").getString());
		key(graphics, font, options.keySprint, 30, 51, 28, 13, Component.translatable("orbit_cosmetic.hud.sprint").getString());
	}

	private void key(OrbitGraphics graphics, Font font, KeyMapping mapping, int x, int y, int w, int h, @Nullable String label) {
		boolean down = !sample && mapping.isDown();
		keyBox(graphics, x, y, w, h, down);
		String text = label != null ? label : shortName(mapping);
		if (text.isEmpty()) {
			// The space bar: a line.
			graphics.fill(x + w / 2 - 8, y + h / 2, x + w / 2 + 8, y + h / 2 + 1, down ? 0xFFFFFFFF : text());
			return;
		}
		graphics.centeredText(font, text, x + w / 2, y + (h - 8) / 2 + 1, down ? 0xFFFFFFFF : text());
	}

	private void keyBox(OrbitGraphics graphics, int x, int y, int w, int h, boolean down) {
		if (background || down) {
			graphics.fill(x, y, x + w, y + h, down ? Theme.shade(accentColor(), 0.76F) : 0xB01C1C20);
			graphics.outline(x, y, w, h, down ? accentColor() : 0xC02E2E35);
		}
	}

	private static String shortName(KeyMapping mapping) {
		String name = mapping.getTranslatedKeyMessage().getString();
		return name.length() > 3 ? name.substring(0, 3) : name;
	}

	/**
	 * Every key and mouse button held, in the order they were pressed, each as a key that fades away when let go.
	 * They line up from the side of the screen the component is on.
	 */
	private void drawAllKeys(OrbitGraphics graphics, Font font, boolean preview) {
		List<HudInput.Held> held = sample ? List.of() : HudInput.heldKeys();
		if (held.isEmpty() && (preview || sample)) {
			held = List.of(new HudInput.Held("W", 1), new HudInput.Held("Left Shift", 1), new HudInput.Held("Space", 0.5F));
		}
		boolean fromRight = anchor == RIGHT && !sample;
		int w = width();
		int x = fromRight ? w : 0;
		for (HudInput.Held key : held) {
			int kw = font.width(key.name()) + 8;
			if (fromRight) {
				x -= kw;
				if (x < 0) {
					break;
				}
			} else if (x + kw > w) {
				break;
			}
			int alpha = Math.round(key.alpha() * 255);
			if (alpha > 8) {
				int fill = Theme.shade(accentColor(), 0.76F) & 0xFFFFFF | Math.round(key.alpha() * (background ? 255 : 220)) << 24;
				graphics.fill(x, 0, x + kw, 16, fill);
				graphics.outline(x, 0, kw, 16, accentColor() & 0xFFFFFF | alpha << 24);
				graphics.text(font, key.name(), x + 4, 4, 0xFFFFFF | alpha << 24, false);
			}
			x = fromRight ? x - 2 : x + kw + 2;
		}
	}

	/** Clicks a second on each mouse button, with a dot between them that follows the mouse and settles back. */
	private void drawCps(OrbitGraphics graphics, Font font) {
		int w = width();
		int h = height();
		drawFrame(graphics, 0, 0, w, h, 1);
		boolean live = !sample;
		if (!is("mouse")) {
			int leftColor = live && HudInput.leftDown() ? accentColor() : text();
			int rightColor = live && HudInput.rightDown() ? accentColor() : text();
			graphics.text(font, String.valueOf(live ? HudInput.leftCps() : 7), 6, 4, leftColor, false);
			String right = String.valueOf(live ? HudInput.rightCps() : 2);
			graphics.text(font, right, w - 5 - font.width(right), 4, rightColor, false);
		}
		if (is("cps")) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.hud.cps"), w / 2 + 1, 4, Theme.MUTED);
			return;
		}
		int cx = w / 2 + (is("mouse") ? 1 : 0);
		int cy = h / 2;
		int radius = is("mouse") ? 8 : 6;
		graphics.outline(cx - radius, cy - radius, radius * 2, radius * 2, 0x60FFFFFF);
		float reach = radius - 2;
		int dx = live ? Math.round(HudInput.dotX() * reach) : 2;
		int dy = live ? Math.round(HudInput.dotY() * reach) : -1;
		graphics.fill(cx - 1 + dx, cy - 1 + dy, cx + 1 + dx, cy + 1 + dy, text());
	}

	private static @Nullable String compassLetter(int degree) {
		return switch (degree) {
			case 0 -> "N";
			case 90 -> "E";
			case 180 -> "S";
			case 270 -> "W";
			case 45 -> "NE";
			case 135 -> "SE";
			case 225 -> "SW";
			case 315 -> "NW";
			default -> null;
		};
	}

	/** A ribbon of directions, the way the player looks in the middle. */
	private void drawCompass(OrbitGraphics graphics, Font font, float yRot) {
		int w = width();
		int h = height();
		drawFrame(graphics, 0, 0, w, h, 1);
		float heading = Mth.positiveModulo(yRot + 180, 360);
		float perDegree = (w - 8) / 180F;
		for (int degree = 0; degree < 360; degree += 15) {
			float delta = Mth.wrapDegrees(degree - heading);
			if (Math.abs(delta) > 88) {
				continue;
			}
			int px = Math.round(w / 2F + delta * perDegree);
			String letter = compassLetter(degree);
			if (letter != null) {
				graphics.centeredText(font, letter, px, 3, degree % 90 == 0 ? text() : Theme.MUTED);
			} else {
				graphics.fill(px, h - 7, px + 1, h - 3, 0x80FFFFFF);
			}
		}
		if (!spins()) {
			drawCompassMarks(graphics, heading, perDegree, w, h - 5);
		}
		graphics.fill(w / 2, h - 5, w / 2 + 1, h, accentColor());
		graphics.fill(w / 2 - 1, 0, w / 2 + 2, 1, accentColor());
	}

	/**
	 * The long compass: as wide as the screen, only the directions (the main ones in the accent colour) fading out
	 * towards its ends, and a thin line under them as wide as what the camera sees (zooming in shortens it).
	 */
	private void drawLongCompass(OrbitGraphics graphics, Font font, float yRot) {
		int w = width();
		int h = height();
		float half = w / 2F;
		if (background) {
			// Only a faint shade, so the directions read over a bright sky.
			int shade = 0x30000000;
			Theme.hGradient(graphics, 0, 0, w / 3, h, 0, shade);
			graphics.fill(w / 3, 0, w - w / 3, h, shade);
			Theme.hGradient(graphics, w - w / 3, 0, w, h, shade, 0);
		}
		float heading = Mth.positiveModulo(yRot + 180, 360);
		float perDegree = w / 360F * 1.6F;
		for (int degree = 0; degree < 360; degree += 45) {
			float delta = Mth.wrapDegrees(degree - heading);
			float px = half + delta * perDegree;
			if (px < 6 || px > w - 6) {
				continue;
			}
			float edge = 1 - Math.abs(px - half) / half;
			int alpha = Math.round(Clamp.clamp(edge * 1.5F, 0, 1) * 255);
			if (alpha < 8) {
				continue;
			}
			boolean main = degree % 90 == 0;
			int base = main ? accentColor() : text();
			int shown = main ? alpha : alpha * 3 / 5;
			graphics.centeredText(font, compassLetter(degree), Math.round(px), 2, base & 0xFFFFFF | shown << 24);
		}
		if (!spins()) {
			drawCompassMarks(graphics, heading, perDegree, w, h - 3);
		}
		// What the camera sees, across: from the vertical field of view and the window's shape.
		var window = Minecraft.getInstance().getWindow();
		double aspect = window.getWidth() / (double) Math.max(1, window.getHeight());
		double vertical = Math.toRadians(Clamp.clamp(sample ? 70 : Zoom.lastFov, 1, 170));
		float across = (float) Math.toDegrees(2 * Math.atan(Math.tan(vertical / 2) * aspect));
		int line = Math.min(w - 8, Math.round(across * perDegree));
		int left = Math.round(half - line / 2F);
		Theme.hGradient(graphics, left, h - 3, left + line / 2, h - 2, text() & 0xFFFFFF | 0x20 << 24, text() & 0xFFFFFF | 0xB0 << 24);
		Theme.hGradient(graphics, left + line / 2, h - 3, left + line, h - 2, text() & 0xFFFFFF | 0xB0 << 24, text() & 0xFFFFFF | 0x20 << 24);
	}

	// ---------------------------------------------------------------- items

	/** The four armour pieces (head first); null for each where there are no items to show (no world yet). */
	private @Nullable ItemStack[] armor() {
		LocalPlayer player = player();
		ItemStack[] stacks = new ItemStack[ARMOR_SLOTS.length];
		for (int i = 0; i < ARMOR_SLOTS.length; i++) {
			stacks[i] = player == null ? sampleArmor(i) : player.getItemBySlot(ARMOR_SLOTS[i]);
		}
		return stacks;
	}

	/** The armour slots shown (head first): all of them, or only those with something in them. */
	private List<Integer> armorSlots() {
		ItemStack[] armor = armor();
		List<Integer> slots = new java.util.ArrayList<>();
		for (int i = 0; i < armor.length; i++) {
			if ((armorParts & 1 << i) != 0 && (!hideEmptySlots || armor[i] == null || !armor[i].isEmpty())) {
				slots.add(i);
			}
		}
		return slots;
	}

	/** The rows of the inventory shown (0 is the top one). */
	private int[] inventoryRows() {
		return switch (variantId()) {
			case "top_row" -> new int[] {0};
			case "middle_row" -> new int[] {1};
			case "bottom_row" -> new int[] {2};
			default -> new int[] {0, 1, 2};
		};
	}

	private String[] armorTexts() {
		ItemStack[] armor = armor();
		String[] texts = new String[armor.length];
		for (int i = 0; i < armor.length; i++) {
			texts[i] = armor[i] == null ? SAMPLE_ARMOR[i] : detailText(armor[i]);
		}
		return texts;
	}

	/** The item in the hand; null where there are no items to show (no world yet). */
	private @Nullable ItemStack heldItem() {
		LocalPlayer player = player();
		boolean off = is("off_hand");
		if (player == null) {
			if (!itemsReady()) {
				return null;
			}
			return off ? new ItemStack(Items.SHIELD) : damaged(new ItemStack(Items.DIAMOND_PICKAXE), 0.3F);
		}
		return off ? player.getOffhandItem() : player.getMainHandItem();
	}

	private String itemText() {
		ItemStack stack = heldItem();
		return stack == null ? "1093/1561" : detailText(stack);
	}

	private static ItemStack damaged(ItemStack stack, float used) {
		stack.setDamageValue(Math.round(stack.getMaxDamage() * used));
		return stack;
	}

	private static @Nullable ItemStack sampleArmor(int slot) {
		if (!itemsReady()) {
			return null;
		}
		return switch (slot) {
			case 0 -> damaged(new ItemStack(Items.DIAMOND_HELMET), 0.1F);
			case 1 -> damaged(new ItemStack(Items.DIAMOND_CHESTPLATE), 0.45F);
			case 2 -> damaged(new ItemStack(Items.IRON_LEGGINGS), 0.2F);
			default -> damaged(new ItemStack(Items.IRON_BOOTS), 0.8F);
		};
	}

	private static ItemStack sampleInventory(int slot) {
		if (!itemsReady()) {
			return ItemStack.EMPTY;
		}
		return switch (slot) {
			case 0 -> new ItemStack(Items.DIAMOND, 12);
			case 4 -> new ItemStack(Items.DIAMOND_SWORD);
			case 11 -> new ItemStack(Items.OAK_LOG, 64);
			case 26 -> new ItemStack(Items.APPLE, 5);
			default -> ItemStack.EMPTY;
		};
	}

	/** A quarter or less of its durability left (and the text shows durability). */
	private boolean isLow(ItemStack stack) {
		return stack.isDamageableItem() && detail != Detail.NAME && stack.getDamageValue() * 4 >= stack.getMaxDamage() * 3;
	}

	/** What the full armour and item components write next to an item: durability, percent or name (the count for items without durability). */
	private String detailText(ItemStack stack) {
		if (stack.isEmpty()) {
			return "-";
		}
		if (detail == Detail.NAME) {
			return stack.getHoverName().getString();
		}
		if (!stack.isDamageableItem()) {
			return stack.getCount() > 1 || type == Type.ITEM ? String.valueOf(stack.getCount()) : "";
		}
		int left = stack.getMaxDamage() - stack.getDamageValue();
		if (detail == Detail.PERCENT) {
			return Math.round(left * 100F / stack.getMaxDamage()) + "%";
		}
		return left + "/" + stack.getMaxDamage();
	}

	/** An item and its text, one row of the full armour or item component (a grey square for the item when there is none to show). */
	private void drawItemRow(OrbitGraphics graphics, Font font, @Nullable ItemStack stack, String text, boolean low, int x, int y) {
		drawItemRow(graphics, font, stack, text, low, x, y, false, 0);
	}

	/** The same, the item {@code x} from the right edge of {@code w} and the text before it when {@code mirrored}. */
	private void drawItemRow(OrbitGraphics graphics, Font font, @Nullable ItemStack stack, String text, boolean low, int x, int y, boolean mirrored, int w) {
		int itemX = mirrored ? w - x - 16 : x;
		if (stack == null || stack.isEmpty()) {
			graphics.fill(itemX, y, itemX + 16, y + 16, 0x30000000);
			if (stack != null) {
				rowText(graphics, font, "-", itemX, y + 4, 16, mirrored, Theme.FAINT);
				return;
			}
		} else {
			graphics.item(stack, itemX, y);
		}
		rowText(graphics, font, text, itemX, y + 4, 16, mirrored, rowColor(stack, low));
	}

	/** A row's text beside its item (from {@code itemX}, {@code itemW} wide): after it, or before it when mirrored. None with the item alone. */
	private void rowText(OrbitGraphics graphics, Font font, String text, int itemX, int y, int itemW, boolean mirrored, int color) {
		if (itemOnly()) {
			return;
		}
		// Without the dark panel, shadowed to stay readable over the world.
		graphics.text(font, text, mirrored ? itemX - 5 - font.width(text) : itemX + itemW + 5, y, color, !background);
	}

	/** The durability bar's colour (when chosen); a quarter or less left in the accent colour, to catch the eye. */
	private int rowColor(@Nullable ItemStack stack, boolean low) {
		if (durabilityColor && hasDurabilityColor() && stack != null && stack.isDamageableItem()) {
			return 0xFF000000 | stack.getBarColor();
		}
		return low ? accentColor() : text();
	}

	/**
	 * An item in one of the game's slots (a hotbar slot, or the off hand's own), and its text: a row of the held item
	 * or armour component with the vanilla slots, or of the party component's items with durability.
	 */
	private void drawSlotRow(OrbitGraphics graphics, Font font, @Nullable ItemStack stack, String text, boolean low, int x, int y, boolean offhand) {
		drawSlotRow(graphics, font, stack, text, low, x, y, offhand, false, 0);
	}

	/** The same, the slot {@code x} from the right edge of {@code w} and the text before it when {@code mirrored}. */
	private void drawSlotRow(OrbitGraphics graphics, Font font, @Nullable ItemStack stack, String text, boolean low, int x, int y, boolean offhand, boolean mirrored,
		int w) {
		int slotW = offhand ? 29 : 22;
		int slotX = mirrored ? w - x - slotW : x;
		// The off hand's slot sticks out from the hotbar on its side: its square is on the left of the left one's picture.
		int itemX = offhand && mirrored ? slotX + 10 : slotX + 3;
		if (offhand) {
			graphics.sprite(mirrored ? HOTBAR_OFFHAND_RIGHT : HOTBAR_OFFHAND, slotX, y, 29, 24);
		} else {
			graphics.spritePart(HOTBAR, 182, 22, 0, 0, slotX, y + 1, 21, 22);
			graphics.spritePart(HOTBAR, 182, 22, 181, 0, slotX + 21, y + 1, 1, 22);
		}
		if (stack != null && !stack.isEmpty()) {
			graphics.item(stack, itemX, y + 4);
			graphics.itemDecorations(font, stack, itemX, y + 4);
		}
		if (stack != null) {
			rowText(graphics, font, stack.isEmpty() ? "-" : text, mirrored ? slotX + 1 : slotX, y + 8, 26, mirrored, stack.isEmpty() ? Theme.FAINT : rowColor(stack, low));
		}
	}

	/** Armour in a small hotbar, like Minecraft's own (with durability bars). */
	private void drawArmorHotbar(OrbitGraphics graphics, Font font) {
		if (background) {
			int slots = Math.max(1, armorSlots().size());
			graphics.spritePart(HOTBAR, 182, 22, 0, 0, 0, 0, slots * 20 + 1, 22);
			graphics.spritePart(HOTBAR, 182, 22, 181, 0, slots * 20 + 1, 0, 1, 22);
		}
		ItemStack[] armor = armor();
		List<Integer> slots = armorSlots();
		for (int n = 0; n < slots.size(); n++) {
			ItemStack stack = armor[slots.get(n)];
			if (stack != null && !stack.isEmpty()) {
				graphics.item(stack, 3 + n * 20, 3);
				graphics.itemDecorations(font, stack, 3 + n * 20, 3);
			}
		}
	}

	// ---------------------------------------------------------------- looking at, last hit

	/**
	 * What the player looks at: a block or an entity, its name, what breaks it (or its health), the mod it is from,
	 * and how far its breaking (or its health) is along.
	 */
	private record Look(@Nullable ItemStack icon, @Nullable LivingEntity living, Component name, Component info, int infoColor, String mod, float bar,
		boolean health, @Nullable ItemStack tool, boolean toolOk, LookDetails.Extras extras) {
	}

	/** The look, worked out once a frame (the size and the drawing each ask for it). */
	private @Nullable Look cachedLook;
	private long cachedLookAt;

	private @Nullable Look look() {
		long now = System.nanoTime();
		if (now - cachedLookAt < 15_000_000L) {
			return cachedLook;
		}
		cachedLookAt = now;
		cachedLook = findLook();
		return cachedLook;
	}

	private @Nullable Look findLook() {
		if (sample || Minecraft.getInstance().player == null) {
			return null;
		}
		Minecraft minecraft = Minecraft.getInstance();
		HitResult hit = minecraft.hitResult;
		var level = minecraft.level;
		if (hit instanceof EntityHitResult entityHit) {
			Entity entity = entityHit.getEntity();
			String mod = modName(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
			if (entity instanceof LivingEntity living) {
				Component health = Component.literal("❤ " + healthText(living));
				return new Look(null, living, entity.getDisplayName(), health, 0xFFFF5555, mod, living.getHealth() / Math.max(1, living.getMaxHealth()), true, null,
					false, LookDetails.of(hit, lookParts));
			}
			ItemStack pick = entity.getPickResult();
			return new Look(pick, null, entity.getDisplayName(), Component.empty(), Theme.MUTED, mod, 0, false, null, false, LookDetails.of(hit, lookParts));
		}
		if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK && level != null) {
			BlockPos pos = blockHit.getBlockPos();
			BlockState state = level.getBlockState(pos);
			if (state.isAir()) {
				return null;
			}
			ItemStack icon = new ItemStack(state.getBlock());
			float progress = 0;
			if (minecraft.gameMode != null && minecraft.gameMode.isDestroying()) {
				MultiPlayerGameModeAccessor mode = (MultiPlayerGameModeAccessor) minecraft.gameMode;
				if (pos.equals(mode.orbit$destroyBlockPos())) {
					progress = Clamp.clamp(mode.orbit$destroyProgress(), 0, 1);
				}
			}
			boolean unbreakable = state.getDestroySpeed(level, pos) < 0;
			ItemStack tool = unbreakable ? null : neededTool(state);
			boolean canDrop = !state.requiresCorrectToolForDrops() || minecraft.player.getMainHandItem().isCorrectToolForDrops(state);
			Component info = unbreakable ? Component.translatable("orbit_cosmetic.hud.tool.unbreakable") : Component.empty();
			return new Look(icon.isEmpty() ? null : icon, null, state.getBlock().getName(), info, Theme.MUTED,
				modName(BuiltInRegistries.BLOCK.getKey(state.getBlock())), progress, false, tool, canDrop, LookDetails.of(hit, lookParts));
		}
		return null;
	}

	/**
	 * The weakest tool that makes a block drop (a diamond pickaxe for ancient debris, a wooden axe for logs), or null
	 * when no tool is better than another for it.
	 */
	private static @Nullable ItemStack neededTool(BlockState state) {
		int tool = state.is(BlockTags.MINEABLE_WITH_PICKAXE) ? 0 : state.is(BlockTags.MINEABLE_WITH_AXE) ? 1
			: state.is(BlockTags.MINEABLE_WITH_SHOVEL) ? 2 : state.is(BlockTags.MINEABLE_WITH_HOE) ? 3 : -1;
		if (tool < 0) {
			return null;
		}
		int tier = !state.requiresCorrectToolForDrops() ? 0 : state.is(BlockTags.NEEDS_DIAMOND_TOOL) ? 3 : state.is(BlockTags.NEEDS_IRON_TOOL) ? 2
			: state.is(BlockTags.NEEDS_STONE_TOOL) ? 1 : 0;
		net.minecraft.world.item.Item[][] tools = {
			{Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE},
			{Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE, Items.DIAMOND_AXE},
			{Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL, Items.DIAMOND_SHOVEL},
			{Items.WOODEN_HOE, Items.STONE_HOE, Items.IRON_HOE, Items.DIAMOND_HOE}};
		return new ItemStack(tools[tool][tier]);
	}

	/** The mod something is from, by the namespace of its ID ("Minecraft" for Minecraft's own). */
	private static String modName(Identifier id) {
		String namespace = id.getNamespace();
		if (namespace.equals("minecraft")) {
			return "Minecraft";
		}
		return OrbitPlatform.modName(namespace);
	}

	private static String healthText(LivingEntity living) {
		return formatHealth(living.getHealth()) + "/" + formatHealth(living.getMaxHealth());
	}

	private static String formatHealth(float health) {
		return health == Math.floor(health) ? String.valueOf((int) health) : String.format(Locale.ROOT, "%.1f", health);
	}

	private void drawLookingAt(OrbitGraphics graphics, Font font, boolean preview, int screenX, int screenY, float scale) {
		Look look = look();
		int w = width();
		int h = height();
		drawFrame(graphics, 0, 0, w, h, 1);
		Component name = look != null ? look.name() : Component.translatable("orbit_cosmetic.hud.sample.stone");
		Component info = look != null ? look.info() : Component.empty();
		int infoColor = look != null ? look.infoColor() : Theme.MUTED;
		String mod = look != null ? look.mod() : "Minecraft";
		float bar = look != null ? look.bar() : 0.4F;
		boolean health = look != null && look.health();
		// The icon (or the entity, in screen pixels), then the lines.
		if (look != null && look.living() != null) {
			graphics.pop();
			int x0 = screenX + Math.round(4 * scale);
			int y0 = screenY + Math.round(2 * scale);
			HudDoll.draw(graphics, look.living(), x0, y0, x0 + Math.round(18 * scale), y0 + Math.round(20 * scale), 20, 0, 0);
			graphics.push();
			graphics.translate(screenX, screenY);
			graphics.scale(scale, scale);
		} else if (look != null && look.icon() != null && !look.icon().isEmpty()) {
			graphics.item(look.icon(), 6, 3);
		} else if (look == null) {
			// The sample: a stone-coloured block.
			graphics.fill(6, 3, 22, 19, 0xFF7D7D7D);
			graphics.fill(8, 5, 12, 8, 0xFF6A6A6A);
			graphics.fill(15, 11, 20, 14, 0xFF8E8E8E);
		}
		// The name, its health (or "Unbreakable") beside it, and the mod under them.
		int modColor = accentColor() & 0xFFFFFF | 0xC0 << 24;
		graphics.text(font, name, 28, 3, text(), false);
		if (!info.getString().isEmpty()) {
			graphics.text(font, info, 28 + font.width(name) + 5, 3, infoColor, false);
		}
		graphics.text(font, mod, 28, 13, modColor, false);
		// The tool it needs, on the right, with a tick when the item in hand is enough (a cross when it is not).
		ItemStack tool = look != null ? look.tool() : itemsReady() ? new ItemStack(Items.WOODEN_PICKAXE) : null;
		if (tool != null || look == null) {
			int tx = w - 20;
			// In the first 24 pixels (more lines can follow under them).
			int ty = (24 - 16) / 2 - 1;
			if (tool != null) {
				graphics.item(tool, tx, ty);
			}
			drawCheck(graphics, tx + 11, ty + 11, look == null || look.toolOk());
		}
		if (bar > 0 || health) {
			int barW = w - 4;
			graphics.fill(2, 22, w - 1, 23, 0x60000000);
			graphics.fill(2, 22, 2 + Math.round(barW * bar), 23, health ? 0xFFFF5555 : accentColor());
		}
		if (look != null) {
			drawExtras(graphics, font, look.extras(), 24, w);
		}
	}

	// The "looking at" component's extras, under its first 24 pixels.

	private static int extrasHeight(LookDetails.Extras extras) {
		if (extras.empty()) {
			return 0;
		}
		int height = 2;
		if (!extras.armor().isEmpty()) {
			height += 18;
		}
		if (extras.contents() != null) {
			height += 11 + (extras.contents().stream().allMatch(ItemStack::isEmpty) ? 0 : (extras.contents().size() + 8) / 9 * 18);
		}
		height += extras.bars().size() * 11 + extras.stats().size() * 10;
		return height;
	}

	/** The line over a container's items: "Contents" or "Empty", and when they were last seen. */
	private static String contentsLabel(LookDetails.Extras extras, boolean empty) {
		String label = Component.translatable(empty ? "orbit_cosmetic.hud.look.empty" : "orbit_cosmetic.hud.look.contents").getString();
		if (extras.seenAt() > 0) {
			long minutes = (System.currentTimeMillis() - extras.seenAt()) / 60_000;
			label += " · " + Component.translatable("orbit_cosmetic.hud.look.seen", minutes < 1 ? Component.translatable("orbit_cosmetic.hud.look.seen.now").getString()
				: Component.translatable("orbit_cosmetic.hud.look.seen.minutes", minutes).getString()).getString();
		}
		return label;
	}

	private static int extrasWidth(LookDetails.Extras extras, Font font) {
		int width = 0;
		if (extras.contents() != null) {
			boolean empty = extras.contents().stream().allMatch(ItemStack::isEmpty);
			width = Math.max(font.width(contentsLabel(extras, empty)) + 12, empty ? 0 : 9 * 18 + 12);
		}
		width = Math.max(width, extras.armor().isEmpty() ? 0 : extras.armor().size() * 18 + 10);
		for (LookDetails.Bar bar : extras.bars()) {
			// Its label, and room for the bar after it.
			width = Math.max(width, font.width(bar.label()) + 62);
		}
		for (Component stat : extras.stats()) {
			width = Math.max(width, font.width(stat) + 12);
		}
		if (!extras.bars().isEmpty()) {
			width = Math.max(width, 140);
		}
		return width;
	}

	private void drawExtras(OrbitGraphics graphics, Font font, LookDetails.Extras extras, int y, int w) {
		if (extras.empty()) {
			return;
		}
		graphics.fill(6, y, w - 4, y + 1, 0x40FFFFFF);
		y += 2;
		if (!extras.armor().isEmpty()) {
			int x = 6;
			for (ItemStack stack : extras.armor()) {
				graphics.item(stack, x, y + 1);
				graphics.itemDecorations(font, stack, x, y + 1);
				x += 18;
			}
			y += 18;
		}
		if (extras.contents() != null) {
			List<ItemStack> contents = extras.contents();
			boolean empty = contents.stream().allMatch(ItemStack::isEmpty);
			graphics.text(font, contentsLabel(extras, empty), 6, y + 2, Theme.FAINT, false);
			y += 11;
			if (!empty) {
				for (int i = 0; i < contents.size(); i++) {
					int x = 6 + i % 9 * 18;
					int row = y + i / 9 * 18;
					graphics.fill(x, row, x + 17, row + 17, 0x30FFFFFF);
					ItemStack stack = contents.get(i);
					if (!stack.isEmpty()) {
						graphics.item(stack, x, row);
						graphics.itemDecorations(font, stack, x, row);
					}
				}
				y += (contents.size() + 8) / 9 * 18;
			}
		}
		for (LookDetails.Bar bar : extras.bars()) {
			graphics.text(font, bar.label(), 6, y + 1, Theme.MUTED, false);
			int left = Math.max(70, 6 + font.width(bar.label()) + 6);
			graphics.fill(left, y + 4, w - 6, y + 7, 0x60000000);
			graphics.fill(left, y + 4, left + Math.round((w - 6 - left) * Math.max(0, Math.min(1, bar.progress()))), y + 7, bar.color());
			y += 11;
		}
		for (Component stat : extras.stats()) {
			graphics.text(font, stat, 6, y + 1, text(), false);
			y += 10;
		}
	}

	/** A small tick (green) or cross (red) on a dark square, 7 pixels wide. */
	private static void drawCheck(OrbitGraphics graphics, int x, int y, boolean ok) {
		graphics.fill(x - 1, y - 1, x + 8, y + 8, 0xE0101012);
		int color = ok ? 0xFF7CE38B : 0xFFFF5555;
		if (ok) {
			int[][] tick = {{0, 3}, {1, 4}, {2, 5}, {3, 4}, {4, 3}, {5, 2}, {6, 1}};
			for (int[] p : tick) {
				graphics.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 2, color);
			}
		} else {
			for (int i = 0; i < 7; i++) {
				graphics.fill(x + i, y + i, x + i + 1, y + i + 1, color);
				graphics.fill(x + 6 - i, y + i, x + 7 - i, y + i + 1, color);
			}
		}
	}

	private @Nullable LivingEntity lastHit() {
		return sample ? null : HudTargets.lastHit();
	}

	private void drawLastHit(OrbitGraphics graphics, Font font, int screenX, int screenY, float scale) {
		LivingEntity target = lastHit();
		int w = width();
		int h = height();
		drawFrame(graphics, 0, 0, w, h, 1);
		if (target != null) {
			graphics.pop();
			int x0 = screenX + Math.round(5 * scale);
			int y0 = screenY + Math.round(3 * scale);
			HudDoll.draw(graphics, target, x0, y0, x0 + Math.round(28 * scale), y0 + Math.round(36 * scale), 25, 0, 0);
			graphics.push();
			graphics.translate(screenX, screenY);
			graphics.scale(scale, scale);
		} else {
			graphics.pop();
			drawDollPlaceholder(graphics, screenX + Math.round(5 * scale), screenY + Math.round(3 * scale), Math.round(28 * scale), Math.round(36 * scale));
			graphics.push();
			graphics.translate(screenX, screenY);
			graphics.scale(scale, scale);
		}
		Component name = target != null ? target.getDisplayName() : Component.translatable("orbit_cosmetic.hud.sample.zombie");
		float health = target != null ? target.getHealth() : 14;
		float max = target != null ? Math.max(1, target.getMaxHealth()) : 20;
		graphics.text(font, name, 38, 5, text(), false);
		int barX = 38;
		int barW = w - barX - 6;
		graphics.fill(barX, 17, barX + barW, 22, 0x80000000);
		graphics.fill(barX, 17, barX + Math.round(barW * Clamp.clamp(health / max, 0, 1)), 22, accentColor());
		graphics.outline(barX - 1, 16, barW + 2, 7, 0x60000000);
		String hearts = "❤ " + formatHealth(Math.max(0, health)) + "/" + formatHealth(max);
		graphics.text(font, hearts, barX, 27, Theme.MUTED, false);
	}

	// ---------------------------------------------------------------- party

	/** A party member as the component shows them (a sample in the editor when not in a party). */
	private record Member(UUID uuid, String name, dev.orbit.cosmetic.client.social.PartyLink.@Nullable Status status) {
	}

	/** The other members of the player's party (or samples, for the add menu and the editor out of a party). */
	private List<Member> partyMembers() {
		var social = dev.orbit.cosmetic.client.OrbitClient.get().social();
		var party = sample ? null : social.party();
		if (party == null) {
			if (!sample && !(dev.orbit.cosmetic.client.compat.Compat.screen() instanceof HudEditorScreen)) {
				return List.of();
			}
			return List.of(new Member(new UUID(0, 1), "Alex", new dev.orbit.cosmetic.client.social.PartyLink.Status(16, 20, 4, 18, 5, 0, 0, "survival", 0, 0,
				new dev.orbit.cosmetic.client.social.PartyLink.Extra(23, 0.6F, 15, 300, 300, false, false, "", sampleItems(), "",
					List.of(new dev.orbit.cosmetic.client.social.PartyLink.Effect("minecraft:speed", 1, 1500, 2400, false),
						new dev.orbit.cosmetic.client.social.PartyLink.Effect("minecraft:regeneration", 0, 300, 900, false))), true, "play.example.net", "",
					System.currentTimeMillis())),
				new Member(new UUID(0, 2), "Steve", new dev.orbit.cosmetic.client.social.PartyLink.Status(7, 20, 0, 9, 0, 0, dev.orbit.cosmetic.client.social.PartyLink.POISON, "survival", 0, 0,
					new dev.orbit.cosmetic.client.social.PartyLink.Extra(4, 0.2F, 6, 120, 300, true, true, "", java.util.Map.of(), "",
						List.of(new dev.orbit.cosmetic.client.social.PartyLink.Effect("minecraft:poison", 0, 160, 900, false))), true,
					ownPlace(), "", System.currentTimeMillis())));
		}
		List<Member> members = new java.util.ArrayList<>();
		for (var person : party.members()) {
			if (!person.uuid().equals(social.me())) {
				members.add(new Member(person.uuid(), person.name(), dev.orbit.cosmetic.client.social.PartyLink.get().status(person.uuid())));
			}
		}
		return members;
	}

	/** The sample's armour and sword (made once a world is there to make items in). */
	private static java.util.Map<String, JsonObject> sampleItems() {
		java.util.Map<String, JsonObject> items = new java.util.HashMap<>();
		// Their durability written here: items cannot be made before a world has loaded (to ask them).
		String[][] sample = {{"head", "minecraft:iron_helmet", "165"}, {"chest", "minecraft:diamond_chestplate", "528"}, {"legs", "minecraft:iron_leggings", "225"},
			{"feet", "minecraft:iron_boots", "195"}, {"mainhand", "minecraft:diamond_sword", "1561"}, {"offhand", "minecraft:shield", "0"}};
		for (String[] slot : sample) {
			JsonObject item = new JsonObject();
			item.addProperty("id", slot[1]);
			item.addProperty("glint", slot[0].equals("mainhand"));
			int max = Integer.parseInt(slot[2]);
			if (max > 0) {
				item.addProperty("max_damage", max);
				item.addProperty("damage", max * (slot[0].equals("mainhand") ? 3 : 1) / 10);
			}
			items.put(slot[0], item);
		}
		return items;
	}

	/**
	 * A member's name: as this server shows it, faded while they are invisible or in spectator (in italics then,
	 * as the player list shows spectators).
	 */
	private Component partyName(Member member) {
		boolean sample = member.uuid().getMostSignificantBits() == 0;
		Component name = sample ? Component.literal(member.name()) : dev.orbit.cosmetic.client.social.PartyLink.displayName(member.uuid(), member.name());
		var status = member.status();
		if (status != null && status.playing() && status.mode().equals("spectator")) {
			return name.copy().withStyle(net.minecraft.ChatFormatting.ITALIC);
		}
		return name;
	}

	/**
	 * What shows beside a member's name: the server (or world) they play on when it is not this one, or, on the same
	 * network but another of its servers (another lobby or game), the top of their sidebar, which often names it.
	 */
	private static String shownPlace(Member member, boolean elsewhere) {
		var status = member.status();
		if (status == null || !status.playing()) {
			return "";
		}
		if (elsewhere) {
			return status.place();
		}
		boolean sample = member.uuid().getMostSignificantBits() == 0;
		if (!sample && dev.orbit.cosmetic.client.social.PartyLink.tabEntry(member.uuid()) == null && !status.server().isEmpty()) {
			return status.extra().scoreboard();
		}
		return "";
	}

	/** Invisible and spectating members' names are drawn faded. */
	private static boolean faded(Member member) {
		var status = member.status();
		return status != null && status.playing() && (status.extra().invisible() || status.mode().equals("spectator"));
	}

	/**
	 * Each other member: head (marked when they are dead, away from the game, or on another server), name (as this
	 * server shows it, the leader's party mark in gold), what the toggles show of them (bars, or the game's own
	 * hearts, shanks, armour, air and experience), their items, and where they play when it is not here.
	 */
	private void drawParty(OrbitGraphics graphics, Font font) {
		int w = width();
		int h = height();
		drawFrame(graphics, 0, 0, w, h, 1);
		boolean compact = is("compact");
		boolean vanilla = is("vanilla");
		List<Member> members = partyMembers();
		int y = 2;
		for (Member member : members) {
			int size = compact ? 10 : 16;
			var status = member.status();
			boolean away = status == null || !status.playing();
			boolean sample = member.uuid().getMostSignificantBits() == 0;
			boolean elsewhere = !away && (sample ? !status.place().equals(ownPlace()) : !dev.orbit.cosmetic.client.social.PartyLink.playsHere(member.uuid(), status));
			drawPartyHead(graphics, member, 5, y + 1, size, away, elsewhere);
			int barX = 5 + size + 4;
			int barW = w - barX - 5;
			if (!compact) {
				int room = barW;
				String place = shownPlace(member, elsewhere);
				String shownPlace = place.isEmpty() ? "" : font.plainSubstrByWidth(place, Math.min(90, Math.max(0, barW / 2)));
				if (!shownPlace.isEmpty()) {
					room -= font.width(shownPlace) + 4;
					graphics.text(font, shownPlace, w - 5 - font.width(shownPlace), y + 1, Theme.FAINT, false);
				}
				Component name = partyName(member);
				int color = away ? Theme.FAINT : text();
				if (faded(member)) {
					color = (color & 0xFFFFFF) | 0x80000000;
				}
				graphics.text(font, clipStyled(font, name, room), barX, y + 1, color, false);
			}
			int below;
			if (vanilla) {
				PartyBars.drawVanilla(graphics, font, member.uuid(), status, partyParts, barX, y + 11, w - 5);
				below = y + 11 + PartyBars.vanillaHeight(member.uuid(), status, partyParts) + 1;
			} else if (!compact && status != null && status.playing() && !status.showsHealth()) {
				// Creative or spectator: no health or hunger to show.
				graphics.text(font, Component.translatable("orbit_cosmetic.hud.party.mode." + status.mode()), barX, y + 11, Theme.FAINT, false);
				below = y + 22;
			} else {
				PartyBars.drawBars(graphics, member.uuid(), status, partyParts, barX, compact ? y + 2 : y + 11, barW);
				below = (compact ? y + 2 : y + 11) + PartyBars.barsHeight(partyParts) + 2;
			}
			if (compact) {
				below = Math.max(y + 13, below);
			}
			int effects = PartyBars.effectsHeight(status, partyParts, barW);
			if (effects > 0) {
				PartyBars.drawEffects(graphics, font, status, partyParts, barX, below, barW);
				below += effects;
			}
			if (partySlotsHeight() > 0) {
				drawPartySlots(graphics, font, status, barX, below);
			}
			y += memberHeight(member);
		}
	}

	/** One member's height: their name, what the toggles show (in the vanilla style, as tall as the game's), their items. */
	private int memberHeight(Member member) {
		var status = member.status();
		int effects = PartyBars.effectsHeight(status, partyParts, width() - (5 + (is("compact") ? 10 : 16) + 4) - 5);
		if (is("compact")) {
			int top = Math.max(14, 2 + PartyBars.barsHeight(partyParts) + 4);
			return partySlotsHeight() > 0 || effects > 0 ? Math.max(13, 2 + PartyBars.barsHeight(partyParts) + 2) + effects + partySlotsHeight() + 2 : top;
		}
		int shown;
		if (is("vanilla")) {
			shown = PartyBars.vanillaHeight(member.uuid(), status, partyParts) + 1;
		} else if (status != null && status.playing() && !status.showsHealth()) {
			shown = 11;
		} else {
			shown = Math.max(6, PartyBars.barsHeight(partyParts)) + 2;
		}
		return 11 + shown + effects + partySlotsHeight() + 3;
	}

	private int partyHeight() {
		List<Member> members = partyMembers();
		if (members.isEmpty()) {
			return (is("compact") ? 14 : 22) + 4;
		}
		int height = 4;
		for (Member member : members) {
			height += memberHeight(member);
		}
		return height;
	}

	/** The member's slots shown (off hand, main hand, then the armour from head to feet), as the toggles have them. */
	private List<String> partySlots() {
		List<String> slots = new java.util.ArrayList<>();
		if ((partyParts & PartyBars.OFFHAND_PART) != 0) {
			slots.add("offhand");
		}
		if ((partyParts & PartyBars.HELD_PART) != 0) {
			slots.add("mainhand");
		}
		if ((partyParts & PartyBars.ARMOR_SLOTS_PART) != 0) {
			slots.addAll(List.of("head", "chest", "legs", "feet"));
		}
		return slots;
	}

	private boolean partyDurability() {
		return (partyParts & PartyBars.DURABILITY_PART) != 0;
	}

	/** How tall the member's items are: one row of slots, or (with durability) one row per item. */
	private int partySlotsHeight() {
		List<String> slots = partySlots();
		if (slots.isEmpty()) {
			return 0;
		}
		boolean vanilla = is("vanilla");
		if (partyDurability()) {
			return slots.size() * (vanilla ? SLOT_ROW : 18) + 1;
		}
		return vanilla ? 25 : 19;
	}

	private int partySlotsWidth(Font font) {
		List<String> slots = partySlots();
		if (slots.isEmpty()) {
			return 0;
		}
		boolean vanilla = is("vanilla");
		if (partyDurability()) {
			return (vanilla ? 31 : 21) + font.width("0000/0000");
		}
		if (vanilla) {
			return PartyBars.slotsWidth(partyParts, true);
		}
		int groups = (int) java.util.stream.Stream.of(PartyBars.OFFHAND_PART, PartyBars.HELD_PART, PartyBars.ARMOR_SLOTS_PART).filter(part -> (partyParts & part) != 0).count();
		return slots.size() * 18 + (groups - 1) * 4;
	}

	/**
	 * The member's items: in a row (bare, as the held item component draws them; the game's hotbar in the vanilla
	 * style), or with durability one per row (off hand, main hand, armour), as the armour component shows them.
	 */
	private void drawPartySlots(OrbitGraphics graphics, Font font, dev.orbit.cosmetic.client.social.PartyLink.@Nullable Status status, int x, int y) {
		boolean known = itemsReady() && status != null && status.playing();
		boolean vanilla = is("vanilla");
		List<String> slots = partySlots();
		if (partyDurability()) {
			for (String slot : slots) {
				ItemStack stack = known ? itemOrEmpty(status.extra().items().get(slot)) : null;
				String text = stack == null ? "" : detailText(stack);
				boolean low = stack != null && isLow(stack);
				if (vanilla) {
					drawSlotRow(graphics, font, stack, text, low, x, y, slot.equals("offhand"));
					y += SLOT_ROW;
				} else {
					drawItemRow(graphics, font, stack, text, low, x, y);
					y += 18;
				}
			}
			return;
		}
		if (vanilla) {
			PartyBars.drawSlots(graphics, font, status, partyParts, x, y, itemsReady(), true);
			return;
		}
		String previous = null;
		for (String slot : slots) {
			if (previous != null && (previous.equals("offhand") || previous.equals("mainhand"))) {
				x += 4; // a gap between the hands and the armour
			}
			ItemStack stack = known ? itemOrEmpty(status.extra().items().get(slot)) : null;
			if (stack == null || stack.isEmpty()) {
				graphics.fill(x, y, x + 16, y + 16, 0x30000000);
			} else {
				graphics.item(stack, x, y);
				graphics.itemDecorations(font, stack, x, y);
			}
			x += 18;
			previous = slot;
		}
	}

	/** The item a member's game sent for a slot, or an empty stack (nothing there). */
	private static ItemStack itemOrEmpty(@Nullable JsonObject item) {
		ItemStack stack = PartyBars.stack(item);
		return stack == null ? ItemStack.EMPTY : stack;
	}

	/** The widest member line (head, name as the server shows it, leader mark, and where they play), to fit long ranks. */
	private int partyTextWidth(Font font) {
		int widest = 0;
		for (Member member : partyMembers()) {
			var status = member.status();
			boolean sample = member.uuid().getMostSignificantBits() == 0;
			Component name = sample ? Component.literal(member.name()) : dev.orbit.cosmetic.client.social.PartyLink.displayName(member.uuid(), member.name());
			int line = 25 + font.width(name) + 5;
			boolean elsewhere = !sample && status != null && status.playing() && !dev.orbit.cosmetic.client.social.PartyLink.playsHere(member.uuid(), status);
			String place = sample ? "" : shownPlace(member, elsewhere);
			if (!place.isEmpty()) {
				line += Math.min(90, font.width(place)) + 4;
			}
			widest = Math.max(widest, line);
		}
		return Math.min(widest, 260);
	}

	/** Text cut to a width with an ellipsis, keeping its colours (a server's ranks: "[VIP] Name"). */
	private static net.minecraft.util.FormattedCharSequence clipStyled(Font font, Component text, int width) {
		if (font.width(text) <= width) {
			return text.getVisualOrderText();
		}
		var cut = font.substrByWidth(text, Math.max(0, width - font.width("...")));
		return net.minecraft.locale.Language.getInstance().getVisualOrder(net.minecraft.network.chat.FormattedText.composite(cut, net.minecraft.network.chat.FormattedText.of("...")));
	}

	/**
	 * A member's head, darkened and marked (twice the icons' size on full-size heads): a red cross when dead, grey
	 * when away from the game, yellow on another server.
	 */
	private static void drawPartyHead(OrbitGraphics graphics, Member member, int x, int y, int size, boolean away, boolean elsewhere) {
		if (member.uuid().getMostSignificantBits() == 0) {
			graphics.fill(x, y, x + size, y + size, member.uuid().getLeastSignificantBits() == 1 ? 0xFFB07A4A : 0xFF4A6FB0);
		} else {
			dev.orbit.cosmetic.client.social.SocialPopups.face(graphics, member.uuid(), member.name(), x, y, size);
		}
		var status = member.status();
		String icon = null;
		int color = 0;
		if (away) {
			icon = "disconnected";
			color = 0xFFB0B0B0;
		} else if (status.dead()) {
			icon = "close";
			color = 0xFFFF4A4A;
		} else if (elsewhere) {
			icon = "other_server";
			color = 0xFFF5D24A;
		}
		if (icon == null) {
			return;
		}
		graphics.fill(x, y, x + size, y + size, 0x90000000);
		int iconSize = size >= 16 ? 18 : 9;
		int offset = (size - iconSize) / 2;
		graphics.sprite(Theme.icon(icon), x + offset, y + offset, iconSize, iconSize, color);
	}

	/** Where this player plays: the server's address, or the singleplayer world's name. */
	private static String ownPlace() {
		Minecraft minecraft = Minecraft.getInstance();
		var server = minecraft.getCurrentServer();
		if (server != null && !minecraft.isLocalServer()) {
			return server.ip;
		}
		var integrated = minecraft.getSingleplayerServer();
		return integrated != null ? integrated.getWorldData().getLevelName() : "";
	}

	private static String facing(float yaw) {
		int index = Math.floorMod(Math.round(yaw / 90F), 4);
		return new String[] {"south", "west", "north", "east"}[index];
	}

	private static String fpsText() {
		return Component.translatable("orbit_cosmetic.hud.fps", Minecraft.getInstance().getFps()).getString();
	}

	// ---------------------------------------------------------------- saving

	JsonObject toJson() {
		JsonObject json = new JsonObject();
		json.addProperty("id", id.toString());
		json.addProperty("type", type.name());
		if (legacyX >= 0) {
			json.addProperty("x", legacyX);
		} else {
			json.addProperty("anchor", anchor);
			json.addProperty("ax", ax);
		}
		json.addProperty("y", fy);
		json.addProperty("scale", scale);
		json.addProperty("variant", variantId());
		json.addProperty("detail", detail.name());
		json.addProperty("menus", inMenus);
		json.addProperty("background", background);
		json.addProperty("hidden", hidden);
		json.addProperty("color", color);
		json.addProperty("accent", accent);
		json.addProperty("rotation", rotation);
		json.addProperty("pinned", pinned);
		json.addProperty("hideEmpty", hideEmpty);
		json.addProperty("everyDimension", everyDimension);
		json.addProperty("hideEmptySlots", hideEmptySlots);
		json.addProperty("armorParts", armorParts);
		json.addProperty("itemRight", itemRight);
		json.addProperty("durabilityColor", durabilityColor);
		json.addProperty("partyParts", partyParts);
		json.addProperty("vanillaSlots", vanillaSlots);
		json.addProperty("countItem", countItem);
		json.addProperty("lookParts", lookParts);
		json.addProperty("mediaParts", mediaParts);
		json.addProperty("discordParts", discordParts);
		json.addProperty("noteText", noteText);
		json.addProperty("noteW", noteW);
		json.addProperty("noteH", noteH);
		json.addProperty("batteryMost", batteryMost);
		json.addProperty("browserW", browserW);
		json.addProperty("browserH", browserH);
		json.addProperty("browserVideo", browserVideo);
		json.addProperty("entityRadius", entityRadius);
		json.addProperty("rowsMost", rowsMost);
		if (type == Type.MINIMAP) {
			JsonObject look = new JsonObject();
			look.addProperty("width", map.width);
			look.addProperty("height", map.height);
			look.addProperty("round", map.round);
			look.addProperty("turns", map.turns);
			look.addProperty("compass", map.compass);
			look.addProperty("waypoints", map.waypoints);
			look.addProperty("entities", map.entities);
			look.addProperty("party", map.party);
			look.addProperty("style", map.style.name());
			look.addProperty("zoom", map.zoom);
			json.add("map", look);
		}
		json.addProperty("dock", dock);
		if (dock == DOCK_GAME && game != null) {
			json.addProperty("game", game);
			json.addProperty("gameSide", gameSide);
			json.addProperty("gameEdge", gameEdge);
			json.addProperty("gameOffset", gameOffset);
		}
		json.addProperty("align", align);
		json.addProperty("avoid", avoid);
		if (chat != null) {
			json.addProperty("friend", chat.friend().toString());
			json.addProperty("name", chat.name());
			json.addProperty("w", chatW);
			json.addProperty("h", chatH);
			json.addProperty("autoHide", autoHide);
			if (chat.lastId() != null) {
				json.addProperty("last", chat.lastId());
			}
			if (legacyAt != null) {
				json.addProperty("atX", legacyAt[0]);
				json.addProperty("atY", legacyAt[1]);
			}
		}
		if (parent != null) {
			json.addProperty("parent", parent.toString());
			json.addProperty("side", side);
			json.addProperty("gap", gap);
			json.addProperty("offset", offset);
		}
		return json;
	}

	static @Nullable HudComponent fromJson(JsonObject json) {
		try {
			HudComponent component = new HudComponent(UUID.fromString(json.get("id").getAsString()), Type.valueOf(json.get("type").getAsString()));
			if (json.has("anchor")) {
				component.anchor = Clamp.clamp(json.get("anchor").getAsInt(), LEFT, RIGHT);
				component.ax = Clamp.clamp(json.get("ax").getAsFloat(), 0, 1);
			} else {
				component.legacyX = Clamp.clamp(json.get("x").getAsFloat(), 0, 1);
			}
			component.fy = Clamp.clamp(json.get("y").getAsFloat(), 0, 1);
			component.scale = Clamp.clamp(json.get("scale").getAsFloat(), MIN_SCALE, MAX_SCALE);
			if (json.has("variant")) {
				component.variant = Math.max(0, List.of(component.type.variants).indexOf(json.get("variant").getAsString()));
			}
			if (json.has("detail")) {
				component.detail = Detail.valueOf(json.get("detail").getAsString());
			}
			component.inMenus = json.has("menus") && json.get("menus").getAsBoolean();
			component.background = !json.has("background") || json.get("background").getAsBoolean();
			component.hidden = json.has("hidden") && json.get("hidden").getAsBoolean();
			component.color = json.has("color") ? json.get("color").getAsInt() & 0xFFFFFF : 0xFFFFFF;
			component.accent = json.has("accent") ? json.get("accent").getAsInt() & 0xFFFFFF : DEFAULT_ACCENT;
			component.rotation = json.has("rotation") ? Math.floorMod(json.get("rotation").getAsInt() + 180, 360) - 180 : 20;
			component.pinned = json.has("pinned") && json.get("pinned").getAsBoolean();
			component.hideEmpty = json.has("hideEmpty") && json.get("hideEmpty").getAsBoolean();
			component.everyDimension = json.has("everyDimension") && json.get("everyDimension").getAsBoolean();
			component.hideEmptySlots = json.has("hideEmptySlots") && json.get("hideEmptySlots").getAsBoolean();
			component.armorParts = json.has("armorParts") && (json.get("armorParts").getAsInt() & ARMOR_ALL) != 0 ? json.get("armorParts").getAsInt() & ARMOR_ALL : ARMOR_ALL;
			component.itemRight = json.has("itemRight") && json.get("itemRight").getAsBoolean();
			component.durabilityColor = json.has("durabilityColor") && json.get("durabilityColor").getAsBoolean();
			component.partyParts = json.has("partyParts") ? json.get("partyParts").getAsInt() : PartyBars.DEFAULT_PARTS;
			component.vanillaSlots = json.has("vanillaSlots") && json.get("vanillaSlots").getAsBoolean();
			component.countItem = json.has("countItem") ? json.get("countItem").getAsString() : "minecraft:arrow";
			component.lookParts = json.has("lookParts") ? json.get("lookParts").getAsInt() & LookDetails.ALL : LookDetails.ALL;
			component.noteText = json.has("noteText") ? json.get("noteText").getAsString() : "";
			component.noteW = json.has("noteW") ? Clamp.clamp(json.get("noteW").getAsInt(), 40, 400) : 120;
			component.noteH = json.has("noteH") ? Clamp.clamp(json.get("noteH").getAsInt(), 20, 300) : 60;
			component.batteryMost = json.has("batteryMost") ? Clamp.clamp(json.get("batteryMost").getAsInt(), 5, 100) : 100;
			component.browserW = json.has("browserW") ? Clamp.clamp(json.get("browserW").getAsInt(), BrowserWindow.MIN_W, 800) : BrowserWindow.DEFAULT_W;
			component.browserH = json.has("browserH") ? Clamp.clamp(json.get("browserH").getAsInt(), BrowserWindow.MIN_H, 600) : BrowserWindow.DEFAULT_H;
			component.browserVideo = !json.has("browserVideo") || json.get("browserVideo").getAsBoolean();
			component.entityRadius = json.has("entityRadius") ? Clamp.clamp(json.get("entityRadius").getAsInt(), 4, 128) : 32;
			component.rowsMost = json.has("rowsMost") ? Clamp.clamp(json.get("rowsMost").getAsInt(), 1, 12) : 5;
			if (json.get("map") instanceof JsonObject look) {
				component.map.width = Clamp.clamp(look.get("width").getAsInt(), 40, 600);
				component.map.height = Clamp.clamp(look.get("height").getAsInt(), 40, 600);
				component.map.round = look.get("round").getAsBoolean();
				component.map.turns = look.get("turns").getAsBoolean();
				component.map.compass = look.get("compass").getAsBoolean();
				component.map.waypoints = look.get("waypoints").getAsBoolean();
				component.map.entities = look.get("entities").getAsBoolean();
				component.map.party = !look.has("party") || look.get("party").getAsBoolean();
				component.map.style = dev.orbit.cosmetic.common.map.MapStyle.valueOf(look.get("style").getAsString());
				component.map.zoom = Clamp.clamp(look.get("zoom").getAsDouble(), 0.5, 16);
			}
			component.discordParts = json.has("discordParts") ? json.get("discordParts").getAsInt() & 15 : 0;
			component.mediaParts = json.has("mediaParts") ? json.get("mediaParts").getAsInt() & MEDIA_ALL : MEDIA_ALL;
			component.avoid = json.has("avoid") ? json.get("avoid").getAsInt() & 3 : 0;
			component.dock = json.has("dock") ? Clamp.clamp(json.get("dock").getAsInt(), DOCK_NONE, DOCK_GAME) : DOCK_NONE;
			if (component.dock == DOCK_GAME) {
				component.game = json.has("game") ? json.get("game").getAsString() : null;
				component.gameSide = json.has("gameSide") ? Clamp.clamp(json.get("gameSide").getAsInt(), SIDE_RIGHT, SIDE_ABOVE) : SIDE_RIGHT;
				component.gameEdge = json.has("gameEdge") ? Clamp.clamp(json.get("gameEdge").getAsInt(), 0, 2) : 1;
				component.gameOffset = json.has("gameOffset") ? json.get("gameOffset").getAsInt() : 0;
				if (!GameElements.IDS.contains(component.game)) {
					component.dock = DOCK_NONE;
				}
			}
			component.align = json.has("align") ? Clamp.clamp(json.get("align").getAsInt(), ALIGN_AUTO, ALIGN_RIGHT) : ALIGN_AUTO;
			if (component.type == Type.CHAT) {
				component.chatW = Clamp.clamp(json.get("w").getAsInt(), dev.orbit.cosmetic.client.social.FloatingChats.MIN_W, 800);
				component.chatH = Clamp.clamp(json.get("h").getAsInt(), dev.orbit.cosmetic.client.social.FloatingChats.MIN_H, 600);
				component.autoHide = json.get("autoHide").getAsBoolean();
				component.chat = new dev.orbit.cosmetic.client.social.FloatingChats.Window(component, UUID.fromString(json.get("friend").getAsString()), json.get("name").getAsString(),
					json.has("last") ? json.get("last").getAsString() : null);
				if (json.has("atX")) {
					component.legacyAt = new int[] {json.get("atX").getAsInt(), json.get("atY").getAsInt()};
				}
			}
			if (json.has("parent")) {
				component.parent = UUID.fromString(json.get("parent").getAsString());
				component.side = Clamp.clamp(json.get("side").getAsInt(), SIDE_RIGHT, SIDE_ABOVE);
				component.gap = Math.max(0, json.get("gap").getAsFloat());
				component.offset = json.get("offset").getAsFloat();
			}
			return component;
		} catch (RuntimeException e) {
			return null;
		}
	}
}
