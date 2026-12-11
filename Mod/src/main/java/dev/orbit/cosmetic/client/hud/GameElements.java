package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * The game's own HUD parts a component can be docked against (HudComponent#DOCK_GAME), and where each is now, so a
 * component on a side of the scoreboard moves as it grows, one under the boss bars goes down when another shows, one
 * by the crosshair goes where the crosshair goes.
 * <p>
 * The crosshair can be moved by other mods, looked up by name (no dependency on them): Crosshair Snapping moves it
 * onto what the player looks at, and Unanchored GUI, which sways the HUD (Orbit's components with it), can hold the
 * crosshair still; components by the crosshair are then held still the same way.
 */
public final class GameElements {
	public static final String CROSSHAIR = "crosshair";
	public static final String HOTBAR = "hotbar";
	public static final String HEARTS = "hearts";
	public static final String HUNGER = "hunger";
	public static final String SCOREBOARD = "scoreboard";
	public static final String BOSS_BARS = "boss_bars";
	public static final String EFFECTS = "effects";
	public static final String CHAT = "chat";
	public static final List<String> IDS = List.of(CROSSHAIR, HOTBAR, HEARTS, HUNGER, SCOREBOARD, BOSS_BARS, EFFECTS, CHAT);
	/** The space between a part and a component against it. */
	static final int GAP = 2;
	private static final int CROSSHAIR_SIZE = 15;

	private GameElements() {
	}

	/**
	 * Where a part is now: {left, top, width, height}. One that shows nothing now (no scoreboard, no boss bar, the
	 * hearts in creative) is an empty box where it would begin, so what is against it stays near its place.
	 */
	static int[] box(String id, int screenWidth, int screenHeight) {
		Minecraft minecraft = Minecraft.getInstance();
		var player = minecraft.player;
		boolean survival = player != null && (minecraft.gameMode == null || minecraft.gameMode.canHurtPlayer());
		int middle = screenWidth / 2;
		return switch (id) {
			case CROSSHAIR -> {
				float[] snap = CrosshairSnapping.offset();
				yield new int[] {(screenWidth - CROSSHAIR_SIZE) / 2 + Math.round(snap[0]), (screenHeight - CROSSHAIR_SIZE) / 2 + Math.round(snap[1]), CROSSHAIR_SIZE,
					CROSSHAIR_SIZE};
			}
			case HOTBAR -> new int[] {middle - 91, screenHeight - 22, 182, 22};
			case HEARTS -> {
				if (!survival) {
					yield new int[] {middle - 91, barTop(screenHeight), 81, 0};
				}
				// As the game: the rows get closer together the more there are; the armour bar over them.
				float health = player.getMaxHealth() + (float) Math.ceil(player.getAbsorptionAmount());
				int rows = Math.max(1, (int) Math.ceil(health / 2F / 10F));
				int rowHeight = Math.max(10 - (rows - 2), 3);
				int top = screenHeight - 39 - (rows - 1) * rowHeight;
				if (player.getArmorValue() > 0) {
					top -= 10;
				}
				yield new int[] {middle - 91, top, 81, screenHeight - 30 - top};
			}
			case HUNGER -> {
				int top = HudLayout.hungerTop(screenHeight);
				int bottom = screenHeight - 30;
				yield top < bottom ? new int[] {middle + 10, top, 81, bottom - top} : new int[] {middle + 10, top, 81, 0};
			}
			case SCOREBOARD -> {
				int[] at = VanillaHud.scoreboardBox();
				yield at != null ? at : new int[] {screenWidth - 1, screenHeight / 2, 0, 0};
			}
			case BOSS_BARS -> {
				int bars = player == null ? 0 : ((dev.orbit.cosmetic.client.mixin.BossHealthOverlayAccessor) dev.orbit.cosmetic.client.compat.Compat.bossOverlay()).orbit$events().size();
				if (bars == 0) {
					yield new int[] {middle - 91, 0, 182, 0};
				}
				// One every 19 pixels from 12 down (its name 9 over its bar), a third of the screen at most.
				int bottom = Math.min(12 + (bars - 1) * 19 + 5, screenHeight / 3 + 5);
				yield new int[] {middle - 91, 2, 182, bottom - 2};
			}
			case EFFECTS -> {
				HudComponent styled = VanillaHud.effects();
				if (styled != null && VanillaHud.drawn(HudComponent.Type.EFFECTS)) {
					yield VanillaHud.bounds(styled, screenWidth, screenHeight);
				}
				// The game's icons: good ones in a row along the top right, bad ones in a row under it.
				int[] rows = HudLayout.effectRows();
				int most = Math.max(rows[0], rows[1]);
				if (most == 0) {
					yield new int[] {screenWidth, 1, 0, 0};
				}
				int top = rows[0] > 0 ? 1 : 27;
				int bottom = rows[1] > 0 ? 51 : 25;
				yield new int[] {screenWidth - 25 * most, top, 25 * most, bottom - top};
			}
			case CHAT -> {
				boolean tabs = HudLayout.components().stream().anyMatch(component -> component.type == HudComponent.Type.CHAT_TABS && !component.hidden);
				yield tabs ? dev.orbit.cosmetic.client.chat.ChatTabs.bounds(screenWidth, screenHeight)
					: dev.orbit.cosmetic.client.chat.ChatTabs.shownArea(screenWidth, screenHeight);
			}
			default -> new int[] {0, 0, 0, 0};
		};
	}

	/** The top of the hotbar (its picked slot), or of the bar over it while one shows: the experience, a mount's jump, the locator. */
	private static int barTop(int screenHeight) {
		Minecraft minecraft = Minecraft.getInstance();
		var player = minecraft.player;
		boolean bar = player != null && (minecraft.gameMode == null || minecraft.gameMode.hasExperience() || player.jumpableVehicle() != null);
		return screenHeight - (bar ? 29 : 23);
	}

	/** Where a component docked against a part goes (its left, top). */
	static int[] position(HudComponent component, int screenWidth, int screenHeight) {
		int[] b = box(component.game == null ? "" : component.game, screenWidth, screenHeight);
		int w = component.scaledWidth();
		int h = component.scaledHeight();
		boolean across = component.gameSide == HudComponent.SIDE_ABOVE || component.gameSide == HudComponent.SIDE_BELOW;
		// Along the side: from its start, middle or end (the chosen alignment over or under it).
		int edge = component.gameEdge;
		if (across && component.align != HudComponent.ALIGN_AUTO) {
			edge = component.align == HudComponent.ALIGN_LEFT ? 0 : component.align == HudComponent.ALIGN_CENTER ? 1 : 2;
		}
		int offset = across && component.align != HudComponent.ALIGN_AUTO ? 0 : component.gameOffset;
		int start = across ? b[0] : b[1];
		int length = across ? b[2] : b[3];
		int size = across ? w : h;
		int along = switch (edge) {
			case 0 -> start + offset;
			case 2 -> start + length - size + offset;
			default -> start + (length - size) / 2 + offset;
		};
		int[] at = switch (component.gameSide) {
			case HudComponent.SIDE_LEFT -> new int[] {b[0] - w - GAP, along};
			case HudComponent.SIDE_ABOVE -> new int[] {along, b[1] - h - GAP};
			case HudComponent.SIDE_BELOW -> new int[] {along, b[1] + b[3] + GAP};
			default -> new int[] {b[0] + b[2] + GAP, along};
		};
		return new int[] {Math.max(0, Math.min(at[0], screenWidth - w)), Math.max(0, Math.min(at[1], screenHeight - h))};
	}

	/**
	 * Docks a component against a side of a part, keeping where it is now along that side: from the edge of the side
	 * it is nearest to.
	 */
	static void attach(HudComponent component, String id, int side, int x, int y, int screenWidth, int screenHeight) {
		int[] b = box(id, screenWidth, screenHeight);
		boolean across = side == HudComponent.SIDE_ABOVE || side == HudComponent.SIDE_BELOW;
		int start = across ? b[0] : b[1];
		int length = across ? b[2] : b[3];
		int size = across ? component.scaledWidth() : component.scaledHeight();
		int at = across ? x : y;
		int[] from = {start, start + (length - size) / 2, start + length - size};
		int edge = 1;
		for (int i = 0; i < 3; i++) {
			if (Math.abs(at - from[i]) < Math.abs(at - from[edge])) {
				edge = i;
			}
		}
		component.dock = HudComponent.DOCK_GAME;
		component.game = id;
		component.gameSide = side;
		component.gameEdge = edge;
		component.gameOffset = at - from[edge];
	}

	/** Whether a component is drawn with the crosshair (docked to it, or in a group that is). */
	static boolean byCrosshair(HudComponent component) {
		HudComponent root = HudLayout.root(component);
		return root.dock == HudComponent.DOCK_GAME && CROSSHAIR.equals(root.game);
	}

	/**
	 * Draws something by the crosshair as Unanchored GUI draws the crosshair: still while it holds the crosshair still
	 * (all the time, or while Crosshair Snapping pins it to a block), else swaying with the rest of the HUD.
	 */
	static void withCrosshair(OrbitGraphics graphics, Runnable draw) {
		boolean held = Unanchored.begin(graphics);
		try {
			draw.run();
		} finally {
			if (held) {
				Unanchored.end(graphics);
			}
		}
	}

	/** Crosshair Snapping's offset of the crosshair from the middle of the screen (0, 0 without it). */
	static final class CrosshairSnapping {
		private static boolean looked;
		private static @Nullable Method offsetX;
		private static @Nullable Method offsetY;
		private static @Nullable Method weight;

		private static void look() {
			if (looked) {
				return;
			}
			looked = true;
			try {
				Class<?> api = Class.forName("crosshairsnapping.api.CrosshairSnappingApi");
				offsetX = api.getMethod("offsetX");
				offsetY = api.getMethod("offsetY");
				weight = api.getMethod("snapWeight");
			} catch (ReflectiveOperationException | LinkageError absent) {
				offsetX = null;
			}
		}

		static float[] offset() {
			look();
			if (offsetX == null || offsetY == null) {
				return new float[2];
			}
			try {
				return new float[] {(Float) offsetX.invoke(null), (Float) offsetY.invoke(null)};
			} catch (ReflectiveOperationException | RuntimeException failed) {
				offsetX = null;
				return new float[2];
			}
		}

		/** How pinned to a block the crosshair is (0 to 1), as a HUD that moves should hold it still. */
		static float weight() {
			look();
			if (weight == null) {
				return 0;
			}
			try {
				return (Float) weight.invoke(null);
			} catch (ReflectiveOperationException | RuntimeException failed) {
				weight = null;
				return 0;
			}
		}
	}

	/** Unanchored GUI's way of drawing the crosshair (its HudRenderer and its Lock Crosshair setting). */
	private static final class Unanchored {
		private static boolean looked;
		private static @Nullable Method anchored;
		private static @Nullable Method partly;
		private static @Nullable Method end;
		private static @Nullable Method config;
		private static @Nullable Field lock;

		private static void look() {
			if (looked) {
				return;
			}
			looked = true;
			try {
				Class<?> renderer = Class.forName("unanchoredgui.hud.HudRenderer");
				for (Method method : renderer.getMethods()) {
					switch (method.getName()) {
						case "beginAnchored" -> anchored = method.getParameterCount() == 1 ? method : anchored;
						case "beginPartlyAnchored" -> partly = method.getParameterCount() == 2 ? method : partly;
						case "endAnchored" -> end = method.getParameterCount() == 1 ? method : end;
						default -> {
						}
					}
				}
				config = Class.forName("unanchoredgui.UnanchoredGuiClient").getMethod("config");
				lock = config.getReturnType().getField("anchorCrosshair");
			} catch (ReflectiveOperationException | LinkageError absent) {
				end = null;
			}
			if (end == null) {
				anchored = null;
				partly = null;
			} else {
				OrbitClient.LOGGER.info("Unanchored GUI: components by the crosshair are drawn as it draws the crosshair");
			}
		}

		/** Starts drawing as the crosshair; true when {@link #end} is needed. */
		static boolean begin(OrbitGraphics graphics) {
			look();
			if (end == null) {
				return false;
			}
			try {
				boolean locked = config != null && lock != null && lock.getBoolean(config.invoke(null));
				if (locked && anchored != null) {
					return (Boolean) anchored.invoke(null, graphics.raw());
				}
				float weight = CrosshairSnapping.weight();
				return partly != null && weight > 0 && (Boolean) partly.invoke(null, graphics.raw(), weight);
			} catch (ReflectiveOperationException | RuntimeException failed) {
				OrbitClient.LOGGER.warn("Unanchored GUI could not be asked how it draws the crosshair", failed);
				end = null;
				return false;
			}
		}

		static void end(OrbitGraphics graphics) {
			try {
				if (end != null) {
					end.invoke(null, graphics.raw());
				}
			} catch (ReflectiveOperationException | RuntimeException failed) {
				end = null;
			}
		}
	}
}
