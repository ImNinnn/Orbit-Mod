package dev.orbit.cosmetic.client.hud;

import dev.orbit.settings.ui.Widgets;
import dev.orbit.cosmetic.common.util.Lists;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import dev.orbit.settings.gfx.OrbitGraphics;
import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.DiscordVoice;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.discord.DiscordCall;
import dev.orbit.cosmetic.client.browser.Browser;
import dev.orbit.cosmetic.client.browser.BrowserWindow;
import dev.orbit.cosmetic.client.browser.Chromium;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.settings.ui.ColorRow;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.Hotspot;
import dev.orbit.settings.ui.SquareToggle;
import dev.orbit.settings.ui.SwitchButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.client.social.FloatingChats;
import dev.orbit.cosmetic.client.social.Social;
import dev.orbit.cosmetic.client.social.SocialPopups;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Places the HUD components.
 * <ul>
 *   <li>Click one to pick it (only it, linked or not: dragging it still moves its linked group), Shift-click to add
 *   to what is picked, or drag over empty space to pick everything in a rectangle.</li>
 *   <li>Drag what is picked to move it (it snaps to the screen's edges and middle and to the others), or its bottom
 *   right corner to resize it.</li>
 *   <li>Between two components next to each other, the link button links them: they move, resize and go together,
 *   and stay edge to edge when one grows.</li>
 *   <li>"+" adds a component (cards with a preview of each); Profiles switches between sets of
 *   components.</li>
 * </ul>
 */
public final class HudEditorScreen extends OrbitScreen {
	private static final int SNAP = 4;
	private static final int GRIP = 6;
	private static final int LINK = 9;
	/** How many squares every component has (see sharedSquares): the settings box is at least as wide as their row. */
	private static final int SHARED_SQUARES = 11;
	private static final int SETTINGS_W = Math.max(ColorRow.WIDTH, SHARED_SQUARES * (SquareToggle.SIZE + 5) - 5) + 16;
	private static final int CARD_W = 92;
	private static final int CARD_H = 62;
	private static final int CARD_GAP = 5;
	/** A bundle's card: two rows high, for its picture around the hotbar. */
	private static final int BUNDLE_H = CARD_H * 2 + CARD_GAP;
	private static final int ADD_HEADER = 24;
	private static final int LIST_W = 260;
	private static final int ROW = 16;
	private static final int LIST_ROWS = 8;
	/** The text colours offered: white and Orbit's red first. */
	private static final int[] TEXT_COLORS = {0xFFFFFF, 0xFF2626, 0xE0701E, 0xD6B21E, 0x3A9D4A, 0x1E9D9D, 0x2B5FD6, 0x8A3BD6, 0xA3A3AD};
	/** The accent colours offered: Orbit's red first. */
	private static final int[] ACCENT_COLORS = {0xFF2626, 0xE0701E, 0xD6B21E, 0x3A9D4A, 0x1E9D9D, 0x2B5FD6, 0x8A3BD6, 0xD63B8A, 0xFFFFFF};
	private static final Map<HudComponent.Type, HudComponent> SAMPLES = new EnumMap<>(HudComponent.Type.class);

	private enum Mode {
		EDIT, ADD, ADD_CHAT, PROFILES, LAYERS
	}

	private enum Drag {
		NONE, MOVE, RESIZE, RECTANGLE
	}

	/** A label drawn above a colour row of the settings. */
	private record Label(Component text, int x, int y) {
	}

	/** A card of the add menu: a component, or a bundle of them (as wide as the menu). */
	private record Card(HudComponent.@Nullable Type type, @Nullable HudBundles bundle, Hotspot spot) {
	}

	/** A link button between two components next to each other (linked or not). */
	private record LinkSpot(HudComponent a, HudComponent b, int x, int y, boolean linked) {
	}

	private Mode mode = Mode.EDIT;
	/** What is picked. */
	private final Set<HudComponent> selection = new LinkedHashSet<>();
	/** A member of a linked group clicked again: its own settings. */
	private @Nullable HudComponent focused;
	private Drag drag = Drag.NONE;
	private int startX;
	private int startY;
	private int mouseX;
	private int mouseY;
	/** At the start of a drag: where each moved thing was, its scale, and the picked things' outline. */
	private final Map<HudComponent, int[]> startPositions = new IdentityHashMap<>();
	private final Map<HudComponent, Float> startScales = new IdentityHashMap<>();
	private int[] startBounds = new int[4];
	private int pendingDock = HudComponent.DOCK_NONE;
	/** The game's HUD part (GameElements) what is dragged would dock against, and on which side; null for none. */
	private @Nullable String pendingGame;
	private int pendingGameSide;
	private final List<ColorRow> colorRows = new ArrayList<>();
	private final List<Label> labels = new ArrayList<>();
	private final List<Hotspot> listRows = new ArrayList<>();
	private final List<Card> cards = new ArrayList<>();
	private List<Social.Person> conversations = List.of();
	private int listScroll;
	private @Nullable EditBox profileName;
	/** The buttons along the top (or bottom): out of the way while something is dragged under them. */
	private final List<FlatButton> toolbar = new ArrayList<>();
	/** The paperdoll's angle field, when its settings show. */
	private @Nullable EditBox angleBox;
	/** The snapping lines shown while dragging: x of a vertical one, y of a horizontal one (-1 for none). */
	private int guideX = -1;
	private int guideY = -1;

	public HudEditorScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.hud.title"), parent);
	}

	public static void open(@Nullable Screen parent) {
		Compat.setScreen(new HudEditorScreen(parent));
	}

	/** Unfolds down the whole window as it opens, like Orbit's other screens (the HUD is edited in place, over the game). */
	@Override
	protected boolean animatesOpening() {
		return true;
	}

	@Override
	protected int contentTop() {
		return 0;
	}

	@Override
	protected int[] contentSpan() {
		return new int[] {0, width};
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private boolean inWorld() {
		return minecraft != null && minecraft.level != null;
	}

	/** Friends' messages may show. */
	@Override
	public boolean isPrivate() {
		return inWorld() && HudLayout.components().stream().anyMatch(component -> component.chat != null);
	}

	// ---------------------------------------------------------------- items

	/** Everything placed, bottom first. */
	private static List<HudComponent> items() {
		return HudLayout.components();
	}

	private int[] bounds(HudComponent component) {
		int[] at = HudLayout.position(component, width, height);
		return new int[] {at[0], at[1], component.scaledWidth(), component.scaledHeight()};
	}

	/** The outline around several things. */
	private int[] bounds(Iterable<HudComponent> items) {
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		for (HudComponent item : items) {
			int[] b = bounds(item);
			minX = Math.min(minX, b[0]);
			minY = Math.min(minY, b[1]);
			maxX = Math.max(maxX, b[0] + b[2]);
			maxY = Math.max(maxY, b[1] + b[3]);
		}
		return minX == Integer.MAX_VALUE ? new int[4] : new int[] {minX, minY, maxX - minX, maxY - minY};
	}

	private boolean visible(HudComponent item) {
		return item.available() || !inWorld() && item.chat == null;
	}

	/** The things a move moves: each picked group's root. */
	private List<HudComponent> movers() {
		List<HudComponent> movers = new ArrayList<>();
		for (HudComponent item : selection) {
			HudComponent mover = HudLayout.root(item);
			if (!movers.contains(mover)) {
				movers.add(mover);
			}
		}
		return movers;
	}

	/** The one thing the settings are for, or null when they are for several. */
	private @Nullable HudComponent single() {
		if (focused != null && selection.contains(focused)) {
			return focused;
		}
		return selection.size() == 1 ? selection.iterator().next() : null;
	}

	private void select(Iterable<HudComponent> items) {
		selection.clear();
		items.forEach(selection::add);
		focused = null;
	}

	private void removeSelection() {
		List.copyOf(selection).forEach(HudLayout::remove);
		selection.clear();
		focused = null;
		rebuildWidgets();
	}

	private void moveTo(HudComponent item, int x, int y) {
		item.place(x, y, width, height);
	}

	/** Roots the moved groups again (on the side of the screen they are on now) and saves. */
	private void settle() {
		for (HudComponent component : List.copyOf(selection)) {
			if (HudLayout.linked(component) && HudLayout.root(component) == component) {
				HudLayout.reroot(component, width, height);
			}
		}
		HudLayout.save();
	}

	// ---------------------------------------------------------------- links

	/** The link buttons: between members linked together, and between components of different groups next to each other. */
	private List<LinkSpot> linkSpots() {
		List<LinkSpot> spots = new ArrayList<>();
		List<HudComponent> components = new ArrayList<>();
		for (HudComponent component : HudLayout.components()) {
			if (visible(component) && !component.isRestyle()) {
				components.add(component);
			}
		}
		for (int i = 0; i < components.size(); i++) {
			for (int j = i + 1; j < components.size(); j++) {
				HudComponent a = components.get(i);
				HudComponent b = components.get(j);
				boolean linked = HudLayout.linkedTogether(a, b);
				if (!linked && HudLayout.root(a) == HudLayout.root(b)) {
					continue;
				}
				int[] spot = between(bounds(a), bounds(b));
				if (spot != null) {
					spots.add(new LinkSpot(a, b, spot[0], spot[1], linked));
				}
			}
		}
		return spots;
	}

	/** The middle of the edge two boxes share (side by side or one on the other, at most 4 pixels apart), or null. */
	private static int @Nullable [] between(int[] a, int[] b) {
		int overlapY = Math.min(a[1] + a[3], b[1] + b[3]) - Math.max(a[1], b[1]);
		int overlapX = Math.min(a[0] + a[2], b[0] + b[2]) - Math.max(a[0], b[0]);
		if (overlapY >= 4) {
			int middleY = Math.max(a[1], b[1]) + overlapY / 2;
			int gapRight = b[0] - (a[0] + a[2]);
			if (gapRight >= -1 && gapRight <= SNAP) {
				return new int[] {a[0] + a[2] + gapRight / 2, middleY};
			}
			int gapLeft = a[0] - (b[0] + b[2]);
			if (gapLeft >= -1 && gapLeft <= SNAP) {
				return new int[] {b[0] + b[2] + gapLeft / 2, middleY};
			}
		}
		if (overlapX >= 4) {
			int middleX = Math.max(a[0], b[0]) + overlapX / 2;
			int gapBelow = b[1] - (a[1] + a[3]);
			if (gapBelow >= -1 && gapBelow <= SNAP) {
				return new int[] {middleX, a[1] + a[3] + gapBelow / 2};
			}
			int gapAbove = a[1] - (b[1] + b[3]);
			if (gapAbove >= -1 && gapAbove <= SNAP) {
				return new int[] {middleX, b[1] + b[3] + gapAbove / 2};
			}
		}
		return null;
	}

	/** Link buttons show near the mouse, and for what is picked. */
	private boolean showsLink(LinkSpot spot, double mouseX, double mouseY) {
		return Math.abs(mouseX - spot.x()) < 28 && Math.abs(mouseY - spot.y()) < 28 || selection.contains(spot.a()) || selection.contains(spot.b());
	}

	private @Nullable LinkSpot linkAt(double mouseX, double mouseY) {
		if (mode != Mode.EDIT || drag != Drag.NONE) {
			return null;
		}
		for (LinkSpot spot : linkSpots()) {
			if (showsLink(spot, mouseX, mouseY) && Math.abs(mouseX - spot.x()) <= LINK / 2 + 1 && Math.abs(mouseY - spot.y()) <= LINK / 2 + 1) {
				return spot;
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- widgets

	/** The buttons and the hint go at the top, or at the bottom when something is there under them. */
	private int toolbarY() {
		int x0 = width / 2 - 160;
		int x1 = width / 2 + 160;
		for (HudComponent item : items()) {
			int[] b = bounds(item);
			if (visible(item) && b[0] < x1 && b[0] + b[2] > x0 && b[1] < 40) {
				return height - 24;
			}
		}
		return 6;
	}

	private int[] clearArea() {
		boolean top = toolbarY() == 6;
		return new int[] {top ? 28 : 4, top ? height - 4 : height - 28};
	}

	@Override
	protected void init() {
		colorRows.clear();
		labels.clear();
		listRows.clear();
		cards.clear();
		categorySpots.clear();
		bundleSpot = null;
		profileName = null;
		angleBox = null;
		int ty = toolbarY();
		int bw = 104;
		int x = width / 2 - (bw * 2 + 80 + 8 + 22 + 22) / 2;
		toolbar.clear();
		toolbar.add(addRenderableWidget(new FlatButton(x, ty, bw, 18, Component.translatable("orbit_cosmetic.hud.add"), "plus", FlatButton.Style.PRIMARY,
			b -> setMode(mode == Mode.ADD ? Mode.EDIT : Mode.ADD))));
		Component profile = Component.literal(HudLayout.activeProfile().name);
		FlatButton profiles = addRenderableWidget(new FlatButton(x + bw + 4, ty, bw, 18, profile, "folder", FlatButton.Style.SECONDARY,
			b -> setMode(mode == Mode.PROFILES ? Mode.EDIT : Mode.PROFILES)));
		profiles.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.hud.profiles.tooltip")));
		toolbar.add(profiles);
		toolbar.add(addRenderableWidget(FlatButton.icon(x + bw * 2 + 8, ty, 18, "grid", Component.translatable("orbit_cosmetic.hud.layers"), FlatButton.Style.SECONDARY,
			b -> setMode(mode == Mode.LAYERS ? Mode.EDIT : Mode.LAYERS))));
		// Snapping (to the screen, other components, the hotbar and the game's HUD parts) on or off: lit while on.
		Component snapping = Component.translatable(HudLayout.snapping() ? "orbit_cosmetic.hud.snapping.on" : "orbit_cosmetic.hud.snapping.off");
		toolbar.add(addRenderableWidget(FlatButton.icon(x + bw * 2 + 30, ty, 18, "magnet", snapping, HudLayout.snapping() ? FlatButton.Style.PRIMARY : FlatButton.Style.SECONDARY,
			b -> {
				HudLayout.setSnapping(!HudLayout.snapping());
				rebuildWidgets();
			})));
		toolbar.add(addRenderableWidget(new FlatButton(x + bw * 2 + 52, ty, 80, 18, CommonComponents.GUI_DONE, null, FlatButton.Style.SECONDARY, b -> onClose())));
		selection.removeIf(item -> !items().contains(item));
		switch (mode) {
			case ADD -> initAdd();
			case ADD_CHAT -> initChats();
			case PROFILES -> initProfiles();
			case LAYERS -> initLayers();
			case EDIT -> {
				if (!selection.isEmpty() && drag == Drag.NONE) {
					initSettings();
				}
			}
		}
	}

	private void setMode(Mode mode) {
		this.mode = mode;
		listScroll = 0;
		addScroll = 0;
		addSearch = null;
		if (mode != Mode.EDIT) {
			selection.clear();
			focused = null;
		}
		rebuildWidgets();
	}

	// ---------------------------------------------------------------- the add menu

	/** The add menu's groups of components. */
	private enum Category {
		ALL("all"),
		INFO("hud", HudComponent.Type.FPS, HudComponent.Type.COORDINATES, HudComponent.Type.ROTATION, HudComponent.Type.COMPASS, HudComponent.Type.MINIMAP, HudComponent.Type.TIME,
			HudComponent.Type.BATTERY, HudComponent.Type.SCOREBOARD, HudComponent.Type.EFFECTS),
		PLAYER("player", HudComponent.Type.ARMOR, HudComponent.Type.ITEM, HudComponent.Type.ITEM_COUNT, HudComponent.Type.SPACE_LEFT, HudComponent.Type.INVENTORY, HudComponent.Type.PAPERDOLL,
			HudComponent.Type.PLAYER_NAME, HudComponent.Type.KEYSTROKES, HudComponent.Type.CPS_MOUSE),
		WORLD("web", HudComponent.Type.LOOKING_AT, HudComponent.Type.LAST_HIT, HudComponent.Type.ENTITIES, HudComponent.Type.LOCATIONS, HudComponent.Type.BIOME,
			HudComponent.Type.DIMENSION, HudComponent.Type.WEATHER),
		SOCIAL("social", HudComponent.Type.CHAT_TABS, HudComponent.Type.CHAT, HudComponent.Type.PARTY, HudComponent.Type.DISCORD),
		MEDIA("speaker", HudComponent.Type.MEDIA, HudComponent.Type.BROWSER, HudComponent.Type.RECORDING, HudComponent.Type.NOTES);

		final String icon;
		final List<HudComponent.Type> types;

		Category(String icon, HudComponent.Type... types) {
			this.icon = icon;
			this.types = List.of(types);
		}

		Component label() {
			return Component.translatable("orbit_cosmetic.hud.category." + name().toLowerCase(java.util.Locale.ROOT));
		}

		/** Its components; all of them, group by group (and any in no group last), for {@link #ALL}. */
		List<HudComponent.Type> components() {
			if (this != ALL) {
				return types;
			}
			Set<HudComponent.Type> all = new LinkedHashSet<>();
			for (Category category : values()) {
				all.addAll(category.types);
			}
			all.addAll(List.of(HudComponent.Type.values()));
			return List.copyOf(all);
		}
	}

	/** Kept while the game runs: the open category, or the bundles. */
	private static Category category = Category.ALL;
	private static boolean bundlesOpen;
	private final List<Hotspot> categorySpots = new ArrayList<>();
	/** The bundles, at the bottom of the categories' column. */
	private @Nullable Hotspot bundleSpot;
	/** Each bundle's samples, for its card. */
	private static final Map<HudBundles, List<HudComponent>> BUNDLE_SAMPLES = new EnumMap<>(HudBundles.class);
	private @Nullable EditBox addSearch;
	private int addScroll;

	/** The cards glide as they scroll. */
	private final dev.orbit.settings.ui.SmoothScroll addSmooth = smoothScroll(() -> addScroll, v -> addScroll = (int) Math.round(v), this::placeCards);

	/** The categories' column: with their names where there is room, else their icons alone. */
	private int addSidebar() {
		return width >= 400 ? 96 : 24;
	}

	/** Where the cards are: x, y, width and height. */
	private int[] cardArea() {
		int[] panel = menuPanel();
		int side = addSidebar();
		return new int[] {panel[0] + side + 8, panel[1] + ADD_HEADER + 7, panel[2] - side - 16, panel[3] - ADD_HEADER - 14};
	}

	private int cardColumns() {
		return Math.max(1, (cardArea()[2] + CARD_GAP) / (CARD_W + CARD_GAP));
	}

	/** The panel of the add menu, the conversations or the profiles. */
	private int[] menuPanel() {
		int[] area = clearArea();
		if (mode == Mode.ADD) {
			// Always the same size, whatever category is open.
			int w = Math.min(width - 12, addSidebar() + 16 + 4 * (CARD_W + CARD_GAP) - CARD_GAP + 4);
			int h = Math.min(area[1] - area[0], ADD_HEADER + 14 + 3 * (CARD_H + CARD_GAP) - CARD_GAP);
			return new int[] {(width - w) / 2, Math.max(area[0], Math.min((height - h) / 2, area[1] - h)), w, h};
		}
		int count = mode == Mode.ADD_CHAT ? conversations.size() : mode == Mode.LAYERS ? HudLayout.components().size() : HudLayout.profiles().size();
		int rows = Math.max(1, Math.min(LIST_ROWS, count));
		int h = 30 + rows * ROW + (mode == Mode.PROFILES ? 56 : mode == Mode.LAYERS ? 6 : 28);
		return new int[] {(width - LIST_W) / 2, Math.max(area[0], Math.min((height - h) / 2, area[1] - h)), LIST_W, h};
	}

	private void initAdd() {
		int[] panel = menuPanel();
		int side = addSidebar();
		for (Category each : Category.values()) {
			Hotspot spot = addRenderableWidget(new Hotspot(each.label(), h -> {
				category = each;
				bundlesOpen = false;
				addScroll = 0;
				if (addSearch != null) {
					addSearch.setValue("");
				}
				fillCards();
			}));
			spot.place(panel[0] + 2, panel[1] + ADD_HEADER + 3 + each.ordinal() * 18, side - 2, 17);
			if (side < 60) {
				spot.setTooltip(Tooltip.create(each.label()));
			}
			categorySpots.add(spot);
		}
		bundleSpot = addRenderableWidget(new Hotspot(Component.translatable("orbit_cosmetic.hud.bundles.short"), h -> {
			bundlesOpen = true;
			addScroll = 0;
			if (addSearch != null) {
				addSearch.setValue("");
			}
			fillCards();
		}));
		bundleSpot.place(panel[0] + 2, panel[1] + panel[3] - 21, side - 2, 17);
		bundleSpot.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.hud.bundles.tooltip")));
		addRenderableWidget(FlatButton.icon(panel[0] + panel[2] - 20, panel[1] + 4, 16, "close", CommonComponents.GUI_CANCEL, FlatButton.Style.GHOST, b -> setMode(Mode.EDIT)));
		String typed = addSearch == null ? "" : addSearch.getValue();
		int searchW = Math.min(110, panel[2] - 130);
		addSearch = new EditBox(font, panel[0] + panel[2] - 26 - searchW + 13, panel[1] + 8, searchW - 16, 10, Component.translatable("orbit_cosmetic.menu.search"));
		addSearch.setBordered(false);
		addSearch.setTextColor(Theme.TEXT);
		addSearch.setValue(typed);
		addSearch.setHint(Component.translatable("orbit_cosmetic.menu.search").withStyle(ChatFormatting.DARK_GRAY));
		addSearch.setResponder(text -> {
			addScroll = 0;
			fillCards();
		});
		addRenderableWidget(addSearch);
		fillCards();
	}

	/** What is searched for in the add menu ("" for nothing: the open category shows). */
	private String searched() {
		return addSearch == null ? "" : addSearch.getValue().strip().toLowerCase(java.util.Locale.ROOT);
	}

	/** The cards of the open category, or of what is searched for. */
	private void fillCards() {
		cards.forEach(card -> removeWidget(card.spot()));
		cards.clear();
		String search = searched();
		if (search.isEmpty() && bundlesOpen) {
			// The bundles alone.
		} else {
			for (HudComponent.Type type : (search.isEmpty() ? category : Category.ALL).components()) {
				if (type == HudComponent.Type.BROWSER && !Chromium.SUPPORTED) {
					continue;
				}
				if (!type.label().getString().toLowerCase(java.util.Locale.ROOT).contains(search)) {
					continue;
				}
				Hotspot spot = addRenderableWidget(new Hotspot(type.label(), h -> addComponent(type)));
				if (type == HudComponent.Type.CHAT && !FloatingChats.available()) {
					spot.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.hud.chat.world")));
				}
				cards.add(new Card(type, null, spot));
			}
		}
		if (bundlesOpen || !search.isEmpty()) {
			for (HudBundles bundle : HudBundles.values()) {
				if (!bundle.label().getString().toLowerCase(java.util.Locale.ROOT).contains(search)) {
					continue;
				}
				Hotspot spot = addRenderableWidget(new Hotspot(bundle.label(), h -> addBundle(bundle)));
				spot.setTooltip(Tooltip.create(bundle.description()));
				cards.add(new Card(null, bundle, spot));
			}
		}
		placeCards();
	}

	/**
	 * Each card's place before scrolling: x, y, width and height. Components go in a grid; a bundle has a row of its own, as
	 * wide as the cards' area.
	 */
	private int[][] cardPlaces() {
		int[] area = cardArea();
		int columns = cardColumns();
		int cardW = Math.min(CARD_W + 24, (area[2] - 5 + CARD_GAP) / columns - CARD_GAP);
		int[][] places = new int[cards.size()][];
		int column = 0;
		int top = 0;
		for (int i = 0; i < cards.size(); i++) {
			if (cards.get(i).bundle() != null) {
				if (column > 0) {
					top += CARD_H + CARD_GAP;
					column = 0;
				}
				places[i] = new int[] {area[0], area[1] + top, columns * (cardW + CARD_GAP) - CARD_GAP, BUNDLE_H};
				top += BUNDLE_H + CARD_GAP;
				continue;
			}
			places[i] = new int[] {area[0] + column * (cardW + CARD_GAP), area[1] + top, cardW, CARD_H};
			column++;
			if (column == columns) {
				column = 0;
				top += CARD_H + CARD_GAP;
			}
		}
		return places;
	}

	/** The add menu's scroll bar, which the mouse can drag. */
	private final dev.orbit.settings.ui.ScrollBar addBar = new dev.orbit.settings.ui.ScrollBar();

	/** The add menu's cards follow its scroll bar while it is held. */
	private void dragAddBar(double mouseY) {
		addScroll = (int) Math.round(addBar.drag(mouseY));
		placeCards();
	}

	private int maxAddScroll() {
		int[][] places = cardPlaces();
		int bottom = places.length == 0 ? 0 : places[places.length - 1][1] + places[places.length - 1][3] - cardArea()[1];
		return Math.max(0, bottom - cardArea()[3]);
	}

	/** Puts the cards where they are scrolled to; a card the keyboard moved to is brought into view. */
	private void placeCards() {
		int[] area = cardArea();
		int[][] places = cardPlaces();
		for (int i = 0; i < cards.size(); i++) {
			if (cards.get(i).spot() == getFocused()) {
				int top = places[i][1] - area[1];
				addScroll = Clamp.clamp(addScroll, top + places[i][3] - area[3], top);
			}
		}
		addScroll = Clamp.clamp(addScroll, 0, maxAddScroll());
		for (int i = 0; i < cards.size(); i++) {
			cards.get(i).spot().place(places[i][0], places[i][1] - addScroll, places[i][2], places[i][3], area[1], area[1] + area[3]);
		}
	}

	/** Adds a bundle (linked, docked by the hotbar) and picks all of it; nothing when there is no room left. */
	private void addBundle(HudBundles bundle) {
		List<HudComponent> members = new ArrayList<>(bundle.make(false));
		// The game's own HUD parts in Orbit's look (and the hotbar's ammunition) once each: the one there already stays.
		List<HudComponent> picked = new ArrayList<>();
		members.removeIf(member -> {
			if (!member.isRestyle() && !member.isItemCountHotbar()) {
				return false;
			}
			HudComponent there = HudLayout.components().stream()
				.filter(other -> other.type == member.type && other.isItemCountHotbar() == member.isItemCountHotbar()).findFirst().orElse(null);
			if (there != null) {
				picked.add(there);
			}
			return there != null;
		});
		if (!HudLayout.addAll(members)) {
			return;
		}
		picked.addAll(members);
		mode = Mode.EDIT;
		select(picked);
		rebuildWidgets();
	}

	/** Adds a component and picks it (a conversation is asked for first). */
	private void addComponent(HudComponent.Type type) {
		if (type == HudComponent.Type.BROWSER && !Browser.isInstalled()) {
			// What installs it.
			Browser.open(this);
			return;
		}
		// One of each restyle is enough, and there is one browser.
		HudComponent there = type != HudComponent.Type.BROWSER && type != HudComponent.Type.CHAT_TABS && type != HudComponent.Type.SCOREBOARD && type != HudComponent.Type.EFFECTS ? null
			: HudLayout.components().stream().filter(component -> component.type == type).findFirst().orElse(null);
		if (there != null) {
			// One is enough.
			mode = Mode.EDIT;
			select(List.of(there));
			rebuildWidgets();
		} else if (type != HudComponent.Type.CHAT) {
			HudComponent added = HudLayout.add(type, width, height);
			mode = Mode.EDIT;
			select(List.of(added));
			rebuildWidgets();
		} else if (FloatingChats.available()) {
			// Whose conversation?
			conversations = OrbitClient.get().social().conversations();
			setMode(Mode.ADD_CHAT);
		}
	}

	private void initChats() {
		int[] panel = menuPanel();
		listScroll = Clamp.clamp(listScroll, 0, Math.max(0, conversations.size() - LIST_ROWS));
		for (int i = 0; i < LIST_ROWS && listScroll + i < conversations.size(); i++) {
			Social.Person person = conversations.get(listScroll + i);
			Hotspot row = addRenderableWidget(new Hotspot(Component.literal(person.name()), h -> {
				HudComponent added = FloatingChats.open(person.uuid(), person.name());
				mode = Mode.EDIT;
				if (added != null) {
					select(List.of(added));
				}
				rebuildWidgets();
			}));
			row.place(panel[0] + 8, panel[1] + 24 + i * ROW, LIST_W - 16, ROW - 1);
			listRows.add(row);
		}
		addRenderableWidget(new FlatButton(panel[0] + 8, panel[1] + panel[3] - 26, LIST_W - 16, 18, CommonComponents.GUI_BACK, null, FlatButton.Style.GHOST,
			b -> setMode(Mode.ADD)));
	}

	// ---------------------------------------------------------------- profiles

	private void initProfiles() {
		int[] panel = menuPanel();
		List<HudLayout.Profile> profiles = HudLayout.profiles();
		listScroll = Clamp.clamp(listScroll, 0, Math.max(0, profiles.size() - LIST_ROWS));
		for (int i = 0; i < LIST_ROWS && listScroll + i < profiles.size(); i++) {
			HudLayout.Profile profile = profiles.get(listScroll + i);
			Hotspot row = addRenderableWidget(new Hotspot(Component.literal(profile.name), h -> {
				HudLayout.switchTo(profile);
				rebuildWidgets();
			}));
			row.place(panel[0] + 8, panel[1] + 24 + i * ROW, LIST_W - 16, ROW - 1);
			listRows.add(row);
		}
		int y = panel[1] + panel[3] - 50;
		int x = panel[0] + 8;
		int w = LIST_W - 16;
		profileName = new EditBox(font, x + 4, y + 4, w - 8 - 64, 10, Component.translatable("orbit_cosmetic.hud.profiles.name"));
		profileName.setBordered(false);
		profileName.setMaxLength(32);
		profileName.setTextColor(Theme.TEXT);
		profileName.setValue(HudLayout.activeProfile().name);
		addRenderableWidget(profileName);
		addRenderableWidget(new FlatButton(x + w - 60, y, 60, 18, Component.translatable("orbit_cosmetic.hud.profiles.rename"), null, FlatButton.Style.SECONDARY,
			b -> {
				HudLayout.rename(HudLayout.activeProfile(), profileName.getValue());
				rebuildWidgets();
			}));
		int third = (w - 8) / 3;
		int by = panel[1] + panel[3] - 26;
		addRenderableWidget(new FlatButton(x, by, third, 18, Component.translatable("orbit_cosmetic.hud.profiles.new"), "plus", FlatButton.Style.SECONDARY, b -> {
			HudLayout.create(Component.translatable("orbit_cosmetic.hud.profiles.default_name").getString(), false);
			rebuildWidgets();
		}));
		addRenderableWidget(new FlatButton(x + third + 4, by, third, 18, Component.translatable("orbit_cosmetic.hud.profiles.copy"), "copy", FlatButton.Style.SECONDARY,
			b -> {
				HudLayout.create(HudLayout.activeProfile().name, true);
				rebuildWidgets();
			}));
		FlatButton delete = addRenderableWidget(new FlatButton(x + (third + 4) * 2, by, w - (third + 4) * 2, 18, Component.translatable("orbit_cosmetic.hud.profiles.delete"),
			"trash", FlatButton.Style.DANGER, b -> {
				HudLayout.delete(HudLayout.activeProfile());
				rebuildWidgets();
			}));
		delete.active = HudLayout.profiles().size() > 1;
	}

	// ---------------------------------------------------------------- layers

	/** The components, the one drawn on top first. */
	private static List<HudComponent> layers() {
		List<HudComponent> layers = new ArrayList<>(HudLayout.components());
		java.util.Collections.reverse(layers);
		return layers;
	}

	/** The list of components, top first: click one to pick it, the arrows move it up or down a layer. */
	private void initLayers() {
		int[] panel = menuPanel();
		List<HudComponent> layers = layers();
		listScroll = Clamp.clamp(listScroll, 0, Math.max(0, layers.size() - LIST_ROWS));
		for (int i = 0; i < LIST_ROWS && listScroll + i < layers.size(); i++) {
			HudComponent component = layers.get(listScroll + i);
			int y = panel[1] + 24 + i * ROW;
			Hotspot row = addRenderableWidget(new Hotspot(component.name(), h -> {
				mode = Mode.EDIT;
				select(List.of(component));
				rebuildWidgets();
			}));
			row.place(panel[0] + 8, y, LIST_W - 16 - 34, ROW - 1);
			listRows.add(row);
			FlatButton up = addRenderableWidget(FlatButton.icon(panel[0] + LIST_W - 8 - 32, y, 15, "chevron_up", Component.translatable("orbit_cosmetic.hud.layers.up"),
				FlatButton.Style.GHOST, b -> moveLayer(component, 1)));
			up.active = listScroll + i > 0;
			FlatButton down = addRenderableWidget(FlatButton.icon(panel[0] + LIST_W - 8 - 15, y, 15, "chevron_down", Component.translatable("orbit_cosmetic.hud.layers.down"),
				FlatButton.Style.GHOST, b -> moveLayer(component, -1)));
			down.active = listScroll + i < layers.size() - 1;
		}
	}

	/** Moves a component a layer up (over the one above it) or down. */
	private void moveLayer(HudComponent component, int by) {
		List<HudComponent> components = HudLayout.components();
		int index = components.indexOf(component);
		int to = index + by;
		if (index < 0 || to < 0 || to >= components.size()) {
			return;
		}
		components.remove(index);
		components.add(to, component);
		HudLayout.save();
		rebuildWidgets();
	}

	// ---------------------------------------------------------------- settings

	/** A row of the settings: one button, or several side by side (they share a half). */
	private record Cell(List<AbstractWidget> widgets, boolean wide) {
		Cell(List<AbstractWidget> widgets) {
			this(widgets, false);
		}
	}

	private int settingsHeight(List<Cell> cells, int colors) {
		// A wide cell has a row of its own; others go two by two.
		int rows = 0;
		int waiting = 0;
		for (Cell cell : cells) {
			if (cell.wide()) {
				rows += waiting + 1;
				waiting = 0;
			} else if (++waiting == 2) {
				rows++;
				waiting = 0;
			}
		}
		return 22 + 22 + (rows + waiting) * 22 + colors * 30 + 4;
	}

	/** The colour row that is open: 0 none, 1 the text's, 2 the accent's. */
	private int openColor;

	/** The settings panel sits beside what is picked (right of it if there is room, else left), on screen. */
	private int[] settingsPanel(int h) {
		int[] b = bounds(selection);
		int x = b[0] + b[2] + 6;
		if (x + SETTINGS_W > width - 4) {
			x = b[0] - SETTINGS_W - 6;
		}
		int y;
		if (x < 4) {
			// No room on either side: under it, or over it.
			x = Clamp.clamp(b[0], 4, Math.max(4, width - SETTINGS_W - 4));
			int below = b[1] + b[3] + 6;
			y = below + h <= height - 4 ? below : b[1] - h - 6;
		} else {
			y = b[1];
		}
		int[] area = clearArea();
		return new int[] {x, Clamp.clamp(y, area[0], Math.max(area[0], area[1] - h)), SETTINGS_W, h};
	}

	private int[] currentSettingsPanel() {
		return settingsPanel(settingsHeightNow);
	}

	private int settingsHeightNow;

	private void initSettings() {
		int half = (SETTINGS_W - 16 - 4) / 2;
		List<Cell> cells = new ArrayList<>();
		List<Object[]> colors = new ArrayList<>();
		HudComponent single = single();
		if (single != null) {
			componentCells(single, half, cells);
		}
		List<HudComponent> shared = single != null ? List.of(single) : List.copyOf(selection);
		List<SquareToggle> squares = shared.isEmpty() ? List.of() : sharedSquares(shared);
		if (!shared.isEmpty() && openColor != 0) {
			HudComponent first = Lists.first(shared);
			colors.add(openColor == 1
				? new Object[] {"orbit_cosmetic.hud.color", first.color, TEXT_COLORS, (Consumer<Integer>) color -> shared.forEach(c -> c.color = color)}
				: new Object[] {"orbit_cosmetic.hud.accent", first.accent, ACCENT_COLORS, (Consumer<Integer>) color -> shared.forEach(c -> c.accent = color)});
		}
		settingsHeightNow = settingsHeight(cells, colors.size()) + (single != null && single.type == HudComponent.Type.DISCORD && DiscordVoice.allowed() ? 12 : 0);
		int[] panel = currentSettingsPanel();
		int x = panel[0] + 8;
		int y = panel[1] + 22;
		int sx = x;
		for (SquareToggle square : squares) {
			square.setPosition(sx, y);
			addRenderableWidget(square);
			sx += SquareToggle.SIZE + 5;
		}
		// The colour row right under the squares that open it.
		y = colorRows(colors, x, y + 22);
		boolean right = false;
		for (Cell cell : cells) {
			if (cell.wide() && right) {
				right = false;
				y += 22;
			}
			int cx = x + (right ? half + 4 : 0);
			for (AbstractWidget widget : cell.widgets()) {
				widget.setPosition(cx, y + (widget instanceof EditBox ? 5 : 0));
				addRenderableWidget(widget);
				cx += widget.getWidth() + 4;
			}
			if (cell.wide() || right) {
				y += 22;
			}
			right = !cell.wide() && !right;
		}
	}

	/** The open colour rows, from {@code y} down; returns where they end. */
	private int colorRows(List<Object[]> colors, int x, int y) {
		for (Object[] color : colors) {
			@SuppressWarnings("unchecked")
			Consumer<Integer> set = (Consumer<Integer>) color[3];
			labels.add(new Label(Component.translatable((String) color[0]), x, y + 2));
			colorRows.add(new ColorRow(font, x, y + 12, (Integer) color[1], (int[]) color[2], chosen -> {
				set.accept(chosen);
				HudLayout.save();
			}, this::addRenderableWidget));
			y += 30;
		}
		return y;
	}

	private void componentCells(HudComponent component, int half, List<Cell> cells) {
		int wide = half * 2 + 4;
		if (component.type.hasVariants()) {
			cells.add(cell(new FlatButton(0, 0, half, 18, setting("orbit_cosmetic.hud.style", component.type.variantLabel(component.variant)), "brush",
				FlatButton.Style.SECONDARY, b -> {
					int[] before = bounds(component);
					component.variant = (component.variant + 1) % component.type.variants.length;
					if (component.parent == null && component.dock == HudComponent.DOCK_NONE) {
						component.place(before[0], before[1], width, height);
					}
					if (component.isAttached()) {
						component.dock = HudComponent.DOCK_NONE;
					}
					HudLayout.save();
					rebuildWidgets();
				})));
		}
		if (component.hasDetail()) {
			cells.add(cell(new FlatButton(0, 0, half, 18, setting("orbit_cosmetic.hud.detail", component.detail.label()), "filter", FlatButton.Style.SECONDARY, b -> {
				HudComponent.Detail[] details = HudComponent.Detail.values();
				component.detail = details[(component.detail.ordinal() + 1) % details.length];
				// The party's rows always have their text.
				if (component.type == HudComponent.Type.PARTY && component.detail == HudComponent.Detail.ITEM_ONLY) {
					component.detail = details[0];
				}
				HudLayout.save();
				rebuildWidgets();
			})));
		}
		if (component.type == HudComponent.Type.COMPASS || component.type == HudComponent.Type.TIME && !component.isVariant("real_time")) {
			cells.add(cell(toggleButton(half, "web", "orbit_cosmetic.hud.every_dimension", () -> component.everyDimension, on -> component.everyDimension = on)));
		}
		if (component.type == HudComponent.Type.ARMOR || component.type == HudComponent.Type.ITEM) {
			cells.add(cell(toggleButton(half, "close", "orbit_cosmetic.hud.hide_empty", () -> component.hideEmpty, on -> component.hideEmpty = on)));
		}
		if (component.type == HudComponent.Type.ARMOR) {
			cells.add(cell(toggleButton(half, "empty_slot", "orbit_cosmetic.hud.hide_empty_slots", () -> component.hideEmptySlots, on -> component.hideEmptySlots = on)));
		}
		if (component.type == HudComponent.Type.ITEM || component.type == HudComponent.Type.ARMOR && !component.isVariant("hotbar")) {
			cells.add(cell(toggleButton(half, "slot", "orbit_cosmetic.hud.vanilla_slots", () -> component.vanillaSlots, on -> component.vanillaSlots = on)));
		}
		if (component.hasItemSide()) {
			cells.add(cell(toggleButton(half, "swap", "orbit_cosmetic.hud.item_right", () -> component.itemRight, on -> component.itemRight = on)));
		}
		if (component.hasDurabilityColor()) {
			cells.add(cell(toggleButton(half, "durability", "orbit_cosmetic.hud.durability_color", () -> component.durabilityColor, on -> component.durabilityColor = on)));
		}
		if (component.type == HudComponent.Type.ARMOR) {
			// Which pieces it shows (one at least).
			String[][] pieces = {{"helmet", "head"}, {"armor_slots", "chest"}, {"leggings", "legs"}, {"boots", "feet"}};
			for (int i = 0; i < pieces.length; i++) {
				int bit = 1 << i;
				cells.add(cell(toggleButton(half, pieces[i][0], "orbit_cosmetic.hud.armor." + pieces[i][1], () -> (component.armorParts & bit) != 0, on -> {
					int parts = on ? component.armorParts | bit : component.armorParts & ~bit;
					if (parts != 0) {
						component.armorParts = parts;
					}
				})));
			}
		}
		if (component.type == HudComponent.Type.PARTY) {
			// What it shows of each member, with the game's own icons where it has them.
			Object[][] parts = {{"minecraft:hud/heart/full", "health", PartyBars.HEALTH_PART}, {"minecraft:hud/food_full", "hunger", PartyBars.HUNGER_PART},
				{"xp", "xp", PartyBars.XP_PART}, {"minecraft:hud/armor_full", "armor", PartyBars.ARMOR_PART}, {"minecraft:hud/air", "air", PartyBars.AIR_PART},
				{"armor_slots", "armor_slots", PartyBars.ARMOR_SLOTS_PART}, {"held_item", "held", PartyBars.HELD_PART}, {"offhand", "offhand", PartyBars.OFFHAND_PART},
				{"durability", "durability", PartyBars.DURABILITY_PART}, {"star", "effects", PartyBars.EFFECTS_PART}};
			for (Object[] part : parts) {
				int bit = (Integer) part[2];
				cells.add(cell(toggleButton(half, (String) part[0], "orbit_cosmetic.hud.party." + part[1], () -> (component.partyParts & bit) != 0,
					on -> {
						component.partyParts = on ? component.partyParts | bit : component.partyParts & ~bit;
						// The durability setting (its detail) shows with it.
						rebuildWidgets();
					})));
			}
		}
		if (component.type == HudComponent.Type.LOOKING_AT) {
			// What it shows beyond the name.
			Object[][] parts = {{"armor_slots", "armor", LookDetails.ARMOR}, {"bundle", "contents", LookDetails.CONTENTS}, {"clock", "progress", LookDetails.PROGRESS},
				{"filter", "stats", LookDetails.STATS}};
			for (Object[] part : parts) {
				int bit = (Integer) part[2];
				cells.add(cell(toggleButton(half, (String) part[0], "orbit_cosmetic.hud.look.part." + part[1], () -> (component.lookParts & bit) != 0,
					on -> component.lookParts = on ? component.lookParts | bit : component.lookParts & ~bit)));
			}
		}
		if (component.type == HudComponent.Type.NOTES) {
			cells.add(new Cell(List.of(new FlatButton(0, 0, wide, 18, Component.translatable("orbit_cosmetic.hud.notes.write"), "edit", FlatButton.Style.PRIMARY,
				b -> Compat.setScreen(new NoteScreen(this, component)))), true));
			cells.add(stepper(wide, "orbit_cosmetic.hud.chat.width", () -> component.noteW, by -> component.noteW = Clamp.clamp(component.noteW + by, 40, 400)));
			cells.add(stepper(wide, "orbit_cosmetic.hud.chat.height", () -> component.noteH, by -> component.noteH = Clamp.clamp(component.noteH + by, 20, 300)));
		}
		if (component.type == HudComponent.Type.LOCATIONS) {
			cells.add(new Cell(List.of(new FlatButton(0, 0, wide, 18, Component.translatable("orbit_cosmetic.waypoints.title"), "pin", FlatButton.Style.SECONDARY,
				b -> Compat.setScreen(new dev.orbit.cosmetic.client.waypoint.WaypointsScreen(this)))), true));
		}
		if (component.type == HudComponent.Type.MINIMAP) {
			dev.orbit.cosmetic.client.map.Minimap.Look map = component.map;
			cells.add(stepper(wide, "orbit_cosmetic.hud.chat.width", () -> map.width, by -> map.width = Clamp.clamp(map.width + by, 40, 600)));
			cells.add(stepper(wide, "orbit_cosmetic.hud.chat.height", () -> map.height, by -> map.height = Clamp.clamp(map.height + by, 40, 600)));
			boolean accurate = map.style == dev.orbit.cosmetic.common.map.MapStyle.ACCURATE;
			cells.add(new Cell(List.of(new FlatButton(0, 0, wide, 18, setting("orbit_cosmetic.settings.map_style",
				Component.translatable("orbit_cosmetic.settings.map_style." + (accurate ? "accurate" : "vanilla"))), "image", FlatButton.Style.SECONDARY, b -> {
					map.style = accurate ? dev.orbit.cosmetic.common.map.MapStyle.VANILLA : dev.orbit.cosmetic.common.map.MapStyle.ACCURATE;
					HudLayout.save();
					rebuildWidgets();
				})), true));
			cells.add(cell(new FlatButton(0, 0, half, 18, setting("orbit_cosmetic.hud.minimap.zoom",
				Component.literal("x" + (map.zoom < 1 ? Double.toString(map.zoom) : Integer.toString((int) map.zoom)))), "search", FlatButton.Style.SECONDARY, b -> {
					double[] zooms = dev.orbit.cosmetic.client.map.Minimap.ZOOMS;
					int at = java.util.Arrays.binarySearch(zooms, map.zoom);
					map.zoom = zooms[at < 0 ? 0 : (at + 1) % zooms.length];
					HudLayout.save();
					rebuildWidgets();
				})));
			cells.add(cell(toggleButton(half, "record", "orbit_cosmetic.hud.minimap.round", () -> map.round, on -> map.round = on)));
			cells.add(cell(toggleButton(half, "rotate", "orbit_cosmetic.hud.minimap.turns", () -> map.turns, on -> map.turns = on)));
			cells.add(cell(toggleButton(half, "star", "orbit_cosmetic.hud.minimap.compass", () -> map.compass, on -> map.compass = on)));
			cells.add(cell(toggleButton(half, "pin", "orbit_cosmetic.hud.minimap.waypoints", () -> map.waypoints, on -> map.waypoints = on)));
			cells.add(cell(toggleButton(half, "eye", "orbit_cosmetic.hud.minimap.entities", () -> map.entities, on -> map.entities = on)));
			cells.add(cell(toggleButton(half, "party", "orbit_cosmetic.hud.minimap.party", () -> map.party, on -> map.party = on)));
		}
		if (component.type == HudComponent.Type.ENTITIES) {
			cells.add(stepper(wide, "orbit_cosmetic.hud.entities.radius", () -> component.entityRadius,
				by -> component.entityRadius = Clamp.clamp(component.entityRadius + Integer.signum(by) * 4, 4, 128)));
		}
		if (component.type == HudComponent.Type.LOCATIONS || component.type == HudComponent.Type.ENTITIES) {
			cells.add(stepper(wide, "orbit_cosmetic.hud.rows", () -> component.rowsMost, by -> component.rowsMost = Clamp.clamp(component.rowsMost + Integer.signum(by), 1, 12)));
		}
		if (component.type == HudComponent.Type.BATTERY) {
			cells.add(stepper(wide, "orbit_cosmetic.hud.battery.most", () -> component.batteryMost,
				by -> component.batteryMost = Clamp.clamp(component.batteryMost + Integer.signum(by) * 5, 5, 100)));
		}
		if (component.type == HudComponent.Type.CHAT) {
			cells.add(new Cell(List.of(toggleButton(wide, "clock", "orbit_cosmetic.hud.auto_hide", () -> component.autoHide, on -> component.autoHide = on)), true));
			cells.add(stepper(wide, "orbit_cosmetic.hud.chat.width", () -> component.chatW,
				by -> component.chatW = Clamp.clamp(component.chatW + by, FloatingChats.MIN_W, 800)));
			cells.add(stepper(wide, "orbit_cosmetic.hud.chat.height", () -> component.chatH,
				by -> component.chatH = Clamp.clamp(component.chatH + by, FloatingChats.MIN_H, 600)));
		}
		if (component.type == HudComponent.Type.BROWSER) {
			SwitchButton video = toggleButton(wide, "crop", "orbit_cosmetic.hud.browser.video", () -> component.browserVideo, on -> component.browserVideo = on);
			video.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.hud.browser.video.tooltip")));
			cells.add(new Cell(List.of(video), true));
			cells.add(stepper(wide, "orbit_cosmetic.hud.chat.width", () -> component.browserW,
				by -> component.browserW = Clamp.clamp(component.browserW + by, BrowserWindow.MIN_W, 800)));
			cells.add(stepper(wide, "orbit_cosmetic.hud.chat.height", () -> component.browserH,
				by -> component.browserH = Clamp.clamp(component.browserH + by, BrowserWindow.MIN_H, 600)));
		}
		if (component.type == HudComponent.Type.DISCORD) {
			Object[][] parts = {{"speaker", "talking", HudComponent.DISCORD_TALKING}, {"text", "talking_names", HudComponent.DISCORD_TALKING_NAMES},
				{"text", "no_names", HudComponent.DISCORD_NO_NAMES}, {"player", "no_faces", HudComponent.DISCORD_NO_FACES}};
			for (Object[] part : parts) {
				int bit = (Integer) part[2];
				cells.add(new Cell(List.of(toggleButton(wide, (String) part[0], "orbit_cosmetic.hud.discord." + part[1], () -> (component.discordParts & bit) != 0,
					on -> component.discordParts = on ? component.discordParts | bit : component.discordParts & ~bit)), true));
			}
			cells.add(new Cell(List.of(discordButton(wide)), true));
			FlatButton own = new FlatButton(0, 0, wide, 18, Component.translatable(DiscordVoice.ownApp() != null ? "orbit_cosmetic.discord_app.change" : "orbit_cosmetic.discord_app.use"),
				"settings", FlatButton.Style.SECONDARY, b -> Compat.setScreen(new dev.orbit.cosmetic.client.gui.DiscordAppScreen(this)));
			own.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.discord_app.explain")));
			cells.add(new Cell(List.of(own), true));
		}
		if (component.type == HudComponent.Type.MEDIA) {
			Object[][] parts = {{"image", "art", HudComponent.MEDIA_ART}, {"text", "title", HudComponent.MEDIA_TITLE}, {"player", "artist", HudComponent.MEDIA_ARTIST},
				{"play", "buttons", HudComponent.MEDIA_BUTTONS}, {"durability", "bar", HudComponent.MEDIA_BAR}, {"clock", "time", HudComponent.MEDIA_TIME}};
			for (Object[] part : parts) {
				int bit = (Integer) part[2];
				cells.add(cell(toggleButton(half, (String) part[0], "orbit_cosmetic.hud.media." + part[1], () -> (component.mediaParts & bit) != 0,
					on -> component.mediaParts = on ? component.mediaParts | bit : component.mediaParts & ~bit)));
			}
		}
		if (component.type == HudComponent.Type.ITEM_COUNT && !component.isItemCountHotbar()) {
			// The item counted: the one held when clicked.
			net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(component.countItem);
			String name = id != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)
				? net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(id).getDefaultInstance().getHoverName().getString() : component.countItem;
			FlatButton item = new FlatButton(0, 0, half, 18, Component.translatable("orbit_cosmetic.hud.count_item", name), "bundle", FlatButton.Style.SECONDARY, b -> {
				var player = net.minecraft.client.Minecraft.getInstance().player;
				if (player != null && !player.getMainHandItem().isEmpty()) {
					component.countItem = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).toString();
					HudLayout.save();
					rebuildWidgets();
				}
			});
			item.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("orbit_cosmetic.hud.count_item.tooltip")));
			cells.add(cell(item));
		}
		if (component.type == HudComponent.Type.PAPERDOLL) {
			// Its turn, typed in degrees, or 15 at a time with the arrows.
			EditBox angle = new EditBox(font, 0, 0, half - 44 - 8, 10, Component.translatable("orbit_cosmetic.hud.turn.label"));
			angle.setBordered(false);
			angle.setMaxLength(4);
			angle.setTextColor(Theme.TEXT);
			angle.setValue(String.valueOf(component.rotation));
			angle.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.hud.turn.tooltip")));
			angleBox = angle;
			angle.setResponder(text -> {
				try {
					component.rotation = Math.floorMod(Integer.parseInt(text) + 180, 360) - 180;
					HudLayout.save();
				} catch (NumberFormatException ignored) {
					// Still typing ("-" or nothing).
				}
			});
			FlatButton left = FlatButton.icon(0, 0, 18, "chevron_left", Component.translatable("orbit_cosmetic.hud.turn.left"), FlatButton.Style.SECONDARY, b -> {
				component.rotation = Math.floorMod(component.rotation - 15 + 180, 360) - 180;
				angle.setValue(String.valueOf(component.rotation));
			});
			FlatButton right = FlatButton.icon(0, 0, 18, "chevron_right", Component.translatable("orbit_cosmetic.hud.turn.right"), FlatButton.Style.SECONDARY, b -> {
				component.rotation = Math.floorMod(component.rotation + 15 + 180, 360) - 180;
				angle.setValue(String.valueOf(component.rotation));
			});
			cells.add(new Cell(List.of(left, angle, right)));
		}
	}

	/** Asks Discord for the call (or lets go of it); its tooltip says how that stands. */
	private FlatButton discordButton(int width) {
		boolean allowed = DiscordVoice.allowed();
		boolean again = DiscordVoice.state() == DiscordCall.State.DENIED || DiscordVoice.state() == DiscordCall.State.FAILED
			|| DiscordVoice.state() == DiscordCall.State.NOT_TESTER;
		FlatButton button = new FlatButton(0, 0, width, 18, Component.translatable(!allowed ? "orbit_cosmetic.discord_call.connect"
			: again ? "orbit_cosmetic.discord_call.again" : "orbit_cosmetic.discord_call.disconnect"), "discord", FlatButton.Style.SECONDARY, b -> {
				DiscordVoice.allow(!allowed || again);
				rebuildWidgets();
			});
		button.setTooltip(Tooltip.create(allowed ? DiscordVoice.status() : Component.translatable("orbit_cosmetic.discord_call.explain")));
		return button;
	}

	/** What every component has, as a row of squares: for one component, or all that are picked. */
	private List<SquareToggle> sharedSquares(List<HudComponent> components) {
		List<SquareToggle> squares = new ArrayList<>();
		// Pinning a linked member pins its whole group.
		List<HudComponent> groups = new ArrayList<>(new LinkedHashSet<>(components.stream().flatMap(component -> HudLayout.group(component).stream()).toList()));
		squares.add(square("window", "orbit_cosmetic.hud.menus", components, c -> c.inMenus, (c, on) -> c.inMenus = on));
		squares.add(square("fill", "orbit_cosmetic.hud.background", components, c -> c.background, (c, on) -> c.background = on));
		squares.add(square("eye", "orbit_cosmetic.hud.shown", components, c -> !c.hidden, (c, on) -> c.hidden = !on));
		squares.add(square("pin", "orbit_cosmetic.hud.pinned", groups, c -> c.pinned, (c, on) -> c.pinned = on));
		HudComponent first = Lists.first(components);
		// How it lines up: auto, then its left edge, middle or right edge (kept where it is now).
		squares.add(new SquareToggle(Component.translatable("orbit_cosmetic.hud.align"), "align_" + first.align, null, () -> first.align != HudComponent.ALIGN_AUTO,
			() -> tip("orbit_cosmetic.hud.align", Component.translatable("orbit_cosmetic.hud.align." + first.align)), () -> {
				int next = (first.align + 1) % 4;
				for (HudComponent component : components) {
					int[] at = bounds(component);
					component.align = next;
					if (component.parent == null && component.dock == HudComponent.DOCK_NONE && !component.isAttached()) {
						component.place(at[0], at[1], width, height);
					}
				}
				HudLayout.save();
				rebuildWidgets();
			}));
		squares.add(new SquareToggle(Component.translatable("orbit_cosmetic.hud.make_room"), "chevron_down", null, () -> first.avoid != 0,
			() -> tip("orbit_cosmetic.hud.make_room", Component.translatable("orbit_cosmetic.hud.make_room." + first.avoid)), () -> {
				int next = (first.avoid + 1) % 4;
				components.forEach(component -> component.avoid = next);
				HudLayout.save();
			}));
		squares.add(colorSquare("orbit_cosmetic.hud.color", "text", () -> first.color, 1));
		squares.add(colorSquare("orbit_cosmetic.hud.accent", null, () -> first.accent, 2));
		squares.add(new SquareToggle(Component.translatable("orbit_cosmetic.hud.reset_scale"), "undo", null, () -> false,
			() -> Component.translatable("orbit_cosmetic.hud.reset_scale"), () -> {
				components.forEach(HudComponent::resetSize);
				HudLayout.save();
				rebuildWidgets();
			}));
		Component remove = Component.translatable(components.size() > 1 ? "orbit_cosmetic.hud.remove_all" : "orbit_cosmetic.hud.remove");
		squares.add(new SquareToggle(remove, "trash", null, () -> false, () -> remove, this::removeSelection).danger());
		return squares;
	}

	/** Opens (or closes) the text colour's or the accent colour's row. */
	private SquareToggle colorSquare(String key, @Nullable String icon, java.util.function.IntSupplier color, int row) {
		return new SquareToggle(Component.translatable(key), icon, color, () -> openColor == row, () -> Component.translatable(key), () -> {
			openColor = openColor == row ? 0 : row;
			rebuildWidgets();
		});
	}

	/** On when all are; a click turns all on (or all off when all were on). */
	private SquareToggle square(String icon, String key, List<HudComponent> components, Function<HudComponent, Boolean> get,
		java.util.function.BiConsumer<HudComponent, Boolean> set) {
		java.util.function.BooleanSupplier all = () -> components.stream().allMatch(get::apply);
		return new SquareToggle(Component.translatable(key), icon, null, all, () -> tip(key, all.getAsBoolean() ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF), () -> {
			boolean on = !all.getAsBoolean();
			components.forEach(component -> set.accept(component, on));
			HudLayout.save();
		});
	}

	private static Component tip(String key, Component value) {
		return setting(key, value).copy().append("\n").append(Component.translatable(key + ".tooltip").withStyle(ChatFormatting.GRAY));
	}

	/** A size, ten pixels less or more at a time. */
	private Cell stepper(int width, String key, java.util.function.IntSupplier get, java.util.function.IntConsumer step) {
		FlatButton value = new FlatButton(0, 0, width - 44, 18, setting(key, Component.literal(Integer.toString(get.getAsInt()))), null, FlatButton.Style.SECONDARY, b -> {
		});
		value.active = false;
		Consumer<Integer> by = amount -> {
			step.accept(amount);
			HudLayout.save();
			value.setMessage(setting(key, Component.literal(Integer.toString(get.getAsInt()))));
		};
		return new Cell(List.of(FlatButton.icon(0, 0, 18, "chevron_left", Component.translatable("orbit_cosmetic.hud.chat.smaller"), FlatButton.Style.SECONDARY, b -> by.accept(-10)),
			value, FlatButton.icon(0, 0, 18, "chevron_right", Component.translatable("orbit_cosmetic.hud.chat.larger"), FlatButton.Style.SECONDARY, b -> by.accept(10))), true);
	}

	private static Cell cell(AbstractWidget widget) {
		return new Cell(List.of(widget));
	}

	/** An on/off setting: its icon, its name and the settings menu's switch, with a tooltip saying what it does. */
	private SwitchButton toggleButton(int width, String icon, String key, java.util.function.BooleanSupplier get, Consumer<Boolean> set) {
		return new SwitchButton(width, 18, icon, Component.translatable(key), Component.translatable(key + ".tooltip"), get, on -> {
			set.accept(on);
			HudLayout.save();
		});
	}

	private static Component setting(String key, Component value) {
		return Component.translatable(key).append(": ").append(value);
	}

	// ---------------------------------------------------------------- mouse

	private @Nullable HudComponent itemAt(double mouseX, double mouseY) {
		List<HudComponent> items = items();
		HudComponent under = null;
		for (int i = items.size() - 1; i >= 0; i--) {
			HudComponent item = items.get(i);
			int[] b = bounds(item);
			if (visible(item) && Theme.inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
				if (!item.isRestyle()) {
					return item;
				}
				// The chat's style is large and cannot be moved: what lies over it goes first.
				under = item;
			}
		}
		return under;
	}

	/** The corner of what is picked that resizes it. */
	private boolean onGrip(double mouseX, double mouseY) {
		if (selection.isEmpty() || selection.stream().allMatch(HudComponent::isAttached)) {
			return false;
		}
		int[] b = bounds(selection);
		int right = b[0] + b[2];
		int bottom = b[1] + b[3];
		return mouseX >= right - GRIP - 1 && mouseX < right + 2 && mouseY >= bottom - GRIP - 1 && mouseY < bottom + 2;
	}

	private boolean overPanel(double mouseX, double mouseY) {
		if (mode != Mode.EDIT) {
			int[] panel = menuPanel();
			return Theme.inside(mouseX, mouseY, panel[0], panel[1], panel[2], panel[3]);
		}
		if (!selection.isEmpty() && drag == Drag.NONE) {
			int[] panel = currentSettingsPanel();
			return Theme.inside(mouseX, mouseY, panel[0], panel[1], panel[2], panel[3]);
		}
		return false;
	}

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		if (mode != Mode.EDIT && event.button() == InputConstants.MOUSE_BUTTON_LEFT && addBar.press(event.x(), event.y())) {
			dragAddBar(event.y());
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (overPanel(event.x(), event.y())) {
			return true;
		}
		if (mode != Mode.EDIT) {
			// A click outside the menu closes it.
			setMode(Mode.EDIT);
			return true;
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return false;
		}
		LinkSpot link = linkAt(event.x(), event.y());
		if (link != null) {
			if (link.linked()) {
				HudLayout.unlink(link.a(), link.b(), width, height);
			} else {
				HudLayout.link(link.a(), link.b(), width, height);
				select(List.of(link.a()));
			}
			rebuildWidgets();
			return true;
		}
		startX = (int) event.x();
		startY = (int) event.y();
		if (onGrip(event.x(), event.y())) {
			beginDrag(Drag.RESIZE);
			return true;
		}
		HudComponent item = itemAt(event.x(), event.y());
		if (item == null) {
			// Empty space: a rectangle to pick with (Shift adds to what is picked).
			if (!event.hasShiftDown()) {
				selection.clear();
				focused = null;
			}
			drag = Drag.RECTANGLE;
			rebuildWidgets();
			return true;
		}
		// Only what is clicked is picked (its linked components are not): dragging still moves the linked group.
		if (event.hasShiftDown()) {
			if (!selection.remove(item)) {
				selection.add(item);
			}
			focused = null;
		} else if (!selection.contains(item)) {
			select(List.of(item));
		}
		setFocused(null);
		if (!selection.isEmpty()) {
			beginDrag(Drag.MOVE);
		}
		rebuildWidgets();
		return true;
	}

	private void beginDrag(Drag kind) {
		drag = kind;
		startPositions.clear();
		startScales.clear();
		startBounds = bounds(selection);
		for (HudComponent mover : movers()) {
			int[] b = bounds(mover);
			startPositions.put(mover, new int[] {b[0], b[1], b[2], b[3]});
		}
		for (HudComponent component : List.copyOf(selection)) {
			startScales.put(component, component.scale);
		}
		pendingDock = HudComponent.DOCK_NONE;
		pendingGame = null;
	}

	@Override
	public boolean mouseDragged(OrbitClick event, double dx, double dy) {
		mouseX = (int) event.x();
		mouseY = (int) event.y();
		if (addBar.dragging()) {
			dragAddBar(event.y());
			return true;
		}
		switch (drag) {
			case MOVE -> {
				dragMove(mouseX - startX, mouseY - startY);
				return true;
			}
			case RESIZE -> {
				dragResize();
				return true;
			}
			case RECTANGLE -> {
				return true;
			}
			default -> {
				return super.mouseDragged(event, dx, dy);
			}
		}
	}

	private void dragMove(int dx, int dy) {
		int[] b = startBounds;
		int x = Clamp.clamp(b[0] + dx, 0, Math.max(0, width - b[2]));
		int y = Clamp.clamp(b[1] + dy, 0, Math.max(0, height - b[3]));
		guideX = -1;
		guideY = -1;
		pendingDock = HudComponent.DOCK_NONE;
		pendingGame = null;
		// One thing moved (a component, or a group by its root): it docks beside the hotbar, either side of the off hand
		// slot, and follows it there.
		List<HudComponent> movers = movers();
		// Snapping off: it goes exactly where it is dragged.
		HudComponent dockable = HudLayout.snapping() && movers.size() == 1 && !Lists.first(movers).isAttached() && Lists.first(movers).type != HudComponent.Type.CHAT ? Lists.first(movers) : null;
		if (dockable != null && startPositions.containsKey(dockable)) {
			int[] start = startPositions.get(dockable);
			int rootX = start[0] + x - b[0];
			int rootY = start[1] + y - b[1];
			// The FPS and the name (alone) also go over the hunger bar, like the game's armour over the hearts.
			boolean overHunger = !HudLayout.linked(dockable) && (dockable.type == HudComponent.Type.FPS || dockable.type == HudComponent.Type.PLAYER_NAME);
			int[] docks = overHunger ? new int[] {HudComponent.DOCK_OPPOSITE, HudComponent.DOCK_BESIDE, HudComponent.DOCK_HUNGER}
				: new int[] {HudComponent.DOCK_OPPOSITE, HudComponent.DOCK_BESIDE};
			for (int dock : docks) {
				int[] at = HudLayout.dockPosition(dockable, dock, width, height);
				if (Math.abs(at[0] - rootX) <= SNAP * 2 && Math.abs(at[1] - rootY) <= SNAP * 2) {
					pendingDock = dock;
					x += at[0] - rootX;
					y += at[1] - rootY;
					rootX = at[0];
					rootY = at[1];
				}
			}
		}
		// Else against a side of one of the game's HUD parts (the scoreboard, the crosshair...), following it.
		if (dockable != null && pendingDock == HudComponent.DOCK_NONE && startPositions.containsKey(dockable) && inWorld()) {
			int[] start = startPositions.get(dockable);
			int rootX = start[0] + x - b[0];
			int rootY = start[1] + y - b[1];
			int[] moved = snapToGame(dockable, rootX, rootY);
			if (pendingGame != null) {
				x += moved[0] - rootX;
				y += moved[1] - rootY;
			}
		}
		if (pendingDock == HudComponent.DOCK_NONE && pendingGame == null && HudLayout.snapping()) {
			int[] snappedX = snap(x, b[2], width, true);
			int[] snappedY = snap(y, b[3], height, false);
			x = snappedX[0];
			y = snappedY[0];
			guideX = snappedX[1];
			guideY = snappedY[1];
		}
		int moveX = x - b[0];
		int moveY = y - b[1];
		for (Map.Entry<HudComponent, int[]> entry : startPositions.entrySet()) {
			int[] at = entry.getValue();
			moveTo(entry.getKey(), at[0] + moveX, at[1] + moveY);
		}
		if (dockable != null && pendingDock != HudComponent.DOCK_NONE) {
			dockable.dock = pendingDock;
		}
		if (dockable != null && pendingGame != null) {
			int[] at = HudLayout.position(dockable, width, height);
			GameElements.attach(dockable, pendingGame, pendingGameSide, at[0], at[1], width, height);
		}
	}

	/**
	 * Where a component (or group root) at x, y goes when it is near a side of one of the game's HUD parts (one showing
	 * nothing now by where it would begin): against it, lined up with its start, middle or end when near them. Sets
	 * {@link #pendingGame} when it is.
	 */
	private int[] snapToGame(HudComponent component, int x, int y) {
		int w = component.scaledWidth();
		int h = component.scaledHeight();
		int best = SNAP * 2 + 1;
		int[] result = {x, y};
		for (String id : GameElements.IDS) {
			int[] e = GameElements.box(id, width, height);
			boolean rows = y < e[1] + e[3] + SNAP && y + h > e[1] - SNAP;
			boolean columns = x < e[0] + e[2] + SNAP && x + w > e[0] - SNAP;
			// {side, the place on its axis}
			List<int[]> sides = new ArrayList<>();
			if (rows) {
				sides.add(new int[] {HudComponent.SIDE_RIGHT, e[0] + e[2] + GameElements.GAP});
				sides.add(new int[] {HudComponent.SIDE_LEFT, e[0] - w - GameElements.GAP});
			}
			if (columns) {
				sides.add(new int[] {HudComponent.SIDE_BELOW, e[1] + e[3] + GameElements.GAP});
				sides.add(new int[] {HudComponent.SIDE_ABOVE, e[1] - h - GameElements.GAP});
			}
			for (int[] side : sides) {
				boolean sideways = side[0] == HudComponent.SIDE_RIGHT || side[0] == HudComponent.SIDE_LEFT;
				int distance = Math.abs((sideways ? x : y) - side[1]);
				if (distance >= best || side[1] < 0 || side[1] + (sideways ? w : h) > (sideways ? width : height)) {
					continue;
				}
				best = distance;
				pendingGame = id;
				pendingGameSide = side[0];
				// Along the side: its start, middle or end when near, the nearest (on a part about its size they are all
				// near; the middle first when as near).
				int along = sideways ? y : x;
				int start = sideways ? e[1] : e[0];
				int length = sideways ? e[3] : e[2];
				int size = sideways ? h : w;
				int nearest = along;
				int nearestDistance = SNAP + 1;
				for (int edge : new int[] {start + (length - size) / 2, start, start + length - size}) {
					if (Math.abs(along - edge) < nearestDistance) {
						nearest = edge;
						nearestDistance = Math.abs(along - edge);
					}
				}
				along = nearest;
				result = sideways ? new int[] {side[1], along} : new int[] {along, side[1]};
			}
		}
		return result;
	}

	/**
	 * The game's HUD parts components dock against: outlined while something is dragged, the one it would dock to lit
	 * (one showing nothing now, a line where it would begin).
	 */
	private void drawGameParts(OrbitGraphics graphics) {
		boolean dragging = drag == Drag.MOVE;
		String docked = null;
		HudComponent picked = single();
		if (picked != null && HudLayout.root(picked).dock == HudComponent.DOCK_GAME) {
			docked = HudLayout.root(picked).game;
		}
		for (String id : GameElements.IDS) {
			boolean lit = id.equals(dragging ? pendingGame : docked);
			if (!lit && !dragging) {
				continue;
			}
			int[] e = GameElements.box(id, width, height);
			int ex = Math.min(e[0], width - 2);
			Theme.dashed(graphics, ex - 1, e[1] - 1, Math.max(e[2], 1) + 2, Math.max(e[3], 0) + 2, lit ? 0xE0FF2626 : 0x70FFFFFF);
			if (dragging) {
				Component name = Component.translatable("orbit_cosmetic.hud.game." + id);
				int ty = e[1] >= 11 ? e[1] - 10 : e[1] + e[3] + 2;
				graphics.text(font, name, Math.max(1, Math.min(ex, width - font.width(name) - 1)), ty, lit ? Theme.RED : 0xB0FFFFFF, true);
			}
		}
	}

	private void dragResize() {
		int[] b = startBounds;
		float factor = Math.max((mouseX - b[0]) / (float) Math.max(1, b[2]), (mouseY - b[1]) / (float) Math.max(1, b[3]));
		// Steps of a twentieth, and a whole size snaps (for a single component).
		if (startScales.size() == 1) {
			float start = startScales.values().iterator().next();
			float scale = Math.round(start * factor * 20) / 20F;
			if (Math.abs(scale - Math.round(scale)) < 0.08F) {
				scale = Math.round(scale);
			}
			factor = scale / start;
		}
		for (Map.Entry<HudComponent, Float> entry : startScales.entrySet()) {
			entry.getKey().scale = Clamp.clamp(entry.getValue() * factor, HudComponent.MIN_SCALE, HudComponent.MAX_SCALE);
		}
		// Everything picked grows from the outline's top left corner.
		for (Map.Entry<HudComponent, int[]> entry : startPositions.entrySet()) {
			HudComponent component = entry.getKey();
			int[] at = entry.getValue();
			int dock = component.dock;
			component.place(Math.round(b[0] + (at[0] - b[0]) * factor), Math.round(b[1] + (at[1] - b[1]) * factor), width, height);
			component.dock = dock;
		}
	}

	/** The position snapped (or as it is) and where its guide line goes (-1 for none). */
	private int[] snap(int position, int size, int screen, boolean horizontal) {
		List<int[]> targets = new ArrayList<>();
		// {where its start would go, where the guide is}
		targets.add(new int[] {0, -1});
		targets.add(new int[] {screen - size, -1});
		targets.add(new int[] {screen / 2 - size / 2, screen / 2});
		for (HudComponent other : items()) {
			if (selection.contains(other) || !visible(other)) {
				continue;
			}
			int[] b = bounds(other);
			int start = horizontal ? b[0] : b[1];
			int end = start + (horizontal ? b[2] : b[3]);
			targets.add(new int[] {start, start});
			targets.add(new int[] {end - size, end});
			targets.add(new int[] {end + 2, end + 1});
			targets.add(new int[] {start - size - 2, start - 1});
		}
		int best = SNAP + 1;
		int[] result = {position, -1};
		for (int[] target : targets) {
			int distance = Math.abs(target[0] - position);
			if (distance < best && target[0] >= 0 && target[0] + size <= screen) {
				best = distance;
				result = target;
			}
		}
		return result;
	}

	@Override
	public boolean mouseReleased(OrbitClick event) {
		addBar.release();
		if (drag == Drag.RECTANGLE) {
			int[] r = rectangle();
			if (r[2] > 3 || r[3] > 3) {
				for (HudComponent item : items()) {
					int[] b = bounds(item);
					boolean touches = b[0] < r[0] + r[2] && b[0] + b[2] > r[0] && b[1] < r[1] + r[3] && b[1] + b[3] > r[1];
					if (visible(item) && touches) {
						selection.add(item);
					}
				}
			}
			drag = Drag.NONE;
			rebuildWidgets();
			return true;
		}
		if (drag != Drag.NONE) {
			drag = Drag.NONE;
			guideX = -1;
			guideY = -1;
			settle();
			rebuildWidgets();
			return true;
		}
		return super.mouseReleased(event);
	}

	private int[] rectangle() {
		int x0 = Math.min(startX, mouseX);
		int y0 = Math.min(startY, mouseY);
		return new int[] {x0, y0, Math.abs(mouseX - startX), Math.abs(mouseY - startY)};
	}

	@Override
	public void mouseMoved(double x, double y) {
		mouseX = (int) x;
		mouseY = (int) y;
		super.mouseMoved(x, y);
	}

	@Override
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (mode == Mode.ADD) {
			setFocused(getFocused() instanceof EditBox box ? box : null);
			addSmooth.by(-scrollY * 24, maxAddScroll());
			return true;
		}
		if (mode == Mode.ADD_CHAT || mode == Mode.PROFILES || mode == Mode.LAYERS) {
			listScroll -= (int) Math.signum(scrollY);
			rebuildWidgets();
			return true;
		}
		return super.wheelScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(OrbitKey event) {
		boolean typing = getFocused() instanceof EditBox;
		if (!typing && !selection.isEmpty() && mode == Mode.EDIT) {
			if (event.key() == InputConstants.KEY_DELETE || event.key() == InputConstants.KEY_BACKSPACE) {
				removeSelection();
				return true;
			}
			int step = event.hasShiftDown() ? 10 : 1;
			int dx = event.key() == InputConstants.KEY_LEFT ? -step : event.key() == InputConstants.KEY_RIGHT ? step : 0;
			int dy = event.key() == InputConstants.KEY_UP ? -step : event.key() == InputConstants.KEY_DOWN ? step : 0;
			if (dx != 0 || dy != 0) {
				for (HudComponent mover : movers()) {
					int[] b = bounds(mover);
					moveTo(mover, b[0] + dx, b[1] + dy);
				}
				settle();
				rebuildWidgets();
				return true;
			}
		}
		if (event.key() == InputConstants.KEY_ESCAPE && mode != Mode.EDIT) {
			setMode(Mode.EDIT);
			return true;
		}
		if (profileName != null && profileName.isFocused() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			HudLayout.rename(HudLayout.activeProfile(), profileName.getValue());
			rebuildWidgets();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		HudLayout.save();
		super.onClose();
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		if (inWorld()) {
			// The game shows through, a little darker.
			graphics.fill(0, 0, width, height, 0x40000000);
		} else {
			Theme.background(graphics, width, height);
		}
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		HudInput.frame();
		this.mouseX = mouseX;
		this.mouseY = mouseY;
		HudComponent hovered = mode == Mode.EDIT && drag == Drag.NONE && !overPanel(mouseX, mouseY) ? itemAt(mouseX, mouseY) : null;
		if (inWorld() && mode == Mode.EDIT) {
			drawGameParts(graphics);
		}
		for (HudComponent component : HudLayout.components()) {
			if (visible(component)) {
				component.draw(graphics, width, height, true, partialTick);
			}
		}
		graphics.layer();
		for (HudComponent item : items()) {
			if (!visible(item)) {
				continue;
			}
			int[] b = bounds(item);
			if (item.hidden || HudLayout.allHidden()) {
				// Hidden: dimmed, still there to move and set up.
				graphics.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], 0xA0101012);
				graphics.centeredText(font, Component.translatable("orbit_cosmetic.hud.hidden"), b[0] + b[2] / 2, b[1] + (b[3] - 8) / 2, Theme.MUTED);
			}
			if (selection.contains(item)) {
				graphics.outline(b[0] - 1, b[1] - 1, b[2] + 2, b[3] + 2, item == focused ? Theme.TEXT : Theme.RED);
			} else {
				Theme.dashed(graphics, b[0] - 1, b[1] - 1, b[2] + 2, b[3] + 2, item == hovered ? Theme.TEXT : 0x80FFFFFF);
			}
			if (item.inMenus) {
				graphics.fill(b[0] + b[2] - 3, b[1] - 1, b[0] + b[2] + 1, b[1] + 3, Theme.BLUE);
			}
			if (item.pinned) {
				graphics.fill(b[0] - 1, b[1] - 1, b[0] + 3, b[1] + 3, Theme.GOLD);
			}
		}
		if (!selection.isEmpty()) {
			int[] b = bounds(selection);
			if (selection.size() > 1) {
				Theme.dashed(graphics, b[0] - 3, b[1] - 3, b[2] + 6, b[3] + 6, 0xC0FF2626);
			}
			graphics.fill(b[0] + b[2] - GRIP + 1, b[1] + b[3] - GRIP + 1, b[0] + b[2] + 1, b[1] + b[3] + 1, Theme.RED);
		}
		if (mode == Mode.EDIT && drag == Drag.NONE) {
			for (LinkSpot spot : linkSpots()) {
				if (showsLink(spot, mouseX, mouseY)) {
					drawLink(graphics, spot, Math.abs(mouseX - spot.x()) <= LINK / 2 + 1 && Math.abs(mouseY - spot.y()) <= LINK / 2 + 1);
				}
			}
		}
		if (drag == Drag.RECTANGLE) {
			int[] r = rectangle();
			graphics.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], 0x20FF2626);
			graphics.outline(r[0], r[1], Math.max(1, r[2]), Math.max(1, r[3]), 0xA0FF2626);
		}
		if (guideX >= 0) {
			graphics.fill(guideX, 0, guideX + 1, height, 0x80FF2626);
		}
		if (guideY >= 0) {
			graphics.fill(0, guideY, width, guideY + 1, 0x80FF2626);
		}
		if (items().isEmpty() && mode == Mode.EDIT) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.hud.empty").withStyle(ChatFormatting.GRAY), width / 2, height / 2 - 4, Theme.TEXT);
		}
		// What is dragged under the buttons and the hint hides them until it is let go.
		boolean top = toolbar.isEmpty() || Lists.first(toolbar).getY() < height / 2;
		boolean underneath = false;
		if ((drag == Drag.MOVE || drag == Drag.RESIZE) && !selection.isEmpty()) {
			int[] b = bounds(selection);
			underneath = top ? b[1] < 40 : b[1] + b[3] > height - 40;
		}
		for (FlatButton button : toolbar) {
			Widgets.setVisible(button, !underneath);
		}
		if (!underneath) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.hud.hint").withStyle(ChatFormatting.GRAY), width / 2, top ? 28 : height - 36,
				Theme.TEXT);
		}
		graphics.layer();
		if (mode != Mode.EDIT) {
			drawMenu(graphics);
		} else if (!selection.isEmpty() && drag == Drag.NONE) {
			drawSettings(graphics);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}

	/** A link button: two chain links, filled in the accent red when linked, faint when not (a click links). */
	private static void drawLink(OrbitGraphics graphics, LinkSpot spot, boolean hot) {
		int x = spot.x() - LINK / 2;
		int y = spot.y() - LINK / 2;
		graphics.fill(x, y, x + LINK, y + LINK, spot.linked() ? 0xFFB81B1B : hot ? Theme.PANEL_HOVER : 0xE01C1C20);
		graphics.outline(x, y, LINK, LINK, spot.linked() || hot ? Theme.TEXT : Theme.BORDER_LIGHT);
		int color = spot.linked() || hot ? Theme.TEXT : Theme.MUTED;
		// Two small rings, crossing in the middle.
		graphics.outline(x + 1, y + 2, 4, 3, color);
		graphics.outline(x + 4, y + 4, 4, 3, color);
	}

	private void drawSettings(OrbitGraphics graphics) {
		int[] panel = currentSettingsPanel();
		Theme.panel(graphics, panel[0], panel[1], panel[2], panel[3]);
		graphics.fill(panel[0], panel[1], panel[0] + 2, panel[1] + panel[3], Theme.RED);
		HudComponent single = single();
		Component title;
		String size;
		if (single != null) {
			title = single.name();
			size = Math.round(single.scale * 100) + "%";
		} else {
			List<HudComponent> linked = selection.isEmpty() ? List.of() : HudLayout.group(selection.iterator().next());
			boolean group = linked.size() == selection.size() && selection.containsAll(linked);
			title = Component.translatable(group ? "orbit_cosmetic.hud.group" : "orbit_cosmetic.hud.several", selection.size());
			size = "";
		}
		graphics.text(font, Theme.clip(font, title, panel[2] - 24 - font.width(size)), panel[0] + 8, panel[1] + 8, Theme.TEXT, false);
		graphics.text(font, size, panel[0] + panel[2] - 8 - font.width(size), panel[1] + 8, Theme.MUTED, false);
		if (angleBox != null) {
			// The paperdoll's angle field, framed like a button.
			EditBox box = angleBox;
			graphics.fill(box.getX() - 4, box.getY() - 5, box.getX() + box.getWidth() + 4, box.getY() + 13, Theme.PANEL_2);
			graphics.outline(box.getX() - 4, box.getY() - 5, box.getWidth() + 8, 18, box.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
			graphics.text(font, "°", box.getX() + box.getWidth() - 2, box.getY(), Theme.MUTED, false);
		}
		if (single != null && single.type == HudComponent.Type.DISCORD && DiscordVoice.allowed()) {
			// How the connection stands.
			graphics.text(font, Theme.clip(font, DiscordVoice.status(), panel[2] - 16), panel[0] + 8, panel[1] + panel[3] - 12, Theme.MUTED, false);
		}
		for (Label label : labels) {
			graphics.text(font, label.text(), label.x(), label.y(), Theme.MUTED, false);
		}
		for (ColorRow row : colorRows) {
			row.draw(graphics);
		}
	}

	private void drawMenu(OrbitGraphics graphics) {
		int[] panel = menuPanel();
		Theme.panel(graphics, panel[0], panel[1], panel[2], panel[3]);
		graphics.fill(panel[0], panel[1], panel[0] + 2, panel[1] + panel[3], Theme.RED);
		String key = switch (mode) {
			case ADD -> "orbit_cosmetic.hud.add";
			case ADD_CHAT -> "orbit_cosmetic.hud.chat.pick";
			case LAYERS -> "orbit_cosmetic.hud.layers";
			default -> "orbit_cosmetic.hud.profiles";
		};
		graphics.text(font, Component.translatable(key), panel[0] + 8, panel[1] + 8, Theme.TEXT, false);
		if (mode == Mode.ADD) {
			drawAdd(graphics, panel);
			return;
		}
		if (mode == Mode.LAYERS) {
			List<HudComponent> layers = layers();
			if (layers.isEmpty()) {
				graphics.centeredText(font, Component.translatable("orbit_cosmetic.hud.empty.short").withStyle(ChatFormatting.GRAY), panel[0] + panel[2] / 2, panel[1] + 28,
					Theme.TEXT);
			}
			for (int i = 0; i < listRows.size(); i++) {
				Hotspot row = listRows.get(i);
				HudComponent component = layers.get(listScroll + i);
				if ((row.isHovered() || row.isFocused())) {
					graphics.fill(row.getX(), row.getY(), row.getRight(), row.getBottom(), Theme.PANEL_2);
				}
				// Its accent, its name and style, and what it is linked to or pinned in.
				graphics.fill(row.getX() + 3, row.getY() + 3, row.getX() + 5, row.getBottom() - 3, 0xFF000000 | component.accent);
				Component label = component.type.hasVariants() ? component.type.label().copy().append(" · ").append(component.type.variantLabel(component.variant))
					: component.name();
				boolean dim = component.hidden || !component.available() && inWorld();
				graphics.text(font, Theme.clip(font, label, row.getWidth() - 40), row.getX() + 10, row.getY() + 4, dim ? Theme.FAINT : Theme.TEXT, false);
				int mark = row.getRight() - 4;
				if (component.pinned) {
					graphics.fill(mark - 4, row.getY() + 5, mark, row.getY() + 9, Theme.GOLD);
					mark -= 7;
				}
				if (HudLayout.linked(component)) {
					graphics.outline(mark - 6, row.getY() + 4, 4, 3, Theme.MUTED);
					graphics.outline(mark - 3, row.getY() + 6, 4, 3, Theme.MUTED);
				}
				row.drawFocus(graphics);
			}
			return;
		}
		if (mode == Mode.PROFILES) {
			List<HudLayout.Profile> profiles = HudLayout.profiles();
			for (int i = 0; i < listRows.size(); i++) {
				Hotspot row = listRows.get(i);
				HudLayout.Profile profile = profiles.get(listScroll + i);
				boolean current = profile == HudLayout.activeProfile();
				if ((row.isHovered() || row.isFocused()) || current) {
					graphics.fill(row.getX(), row.getY(), row.getRight(), row.getBottom(), current ? Theme.PANEL_HOVER : Theme.PANEL_2);
				}
				graphics.text(font, Theme.clip(font, Component.literal(profile.name), LIST_W - 40), row.getX() + 6, row.getY() + 4, Theme.TEXT, false);
				if (current) {
					Theme.icon(graphics, "check_small", row.getRight() - 12, row.getY() + 3, Theme.GREEN);
				}
				row.drawFocus(graphics);
			}
			if (profileName != null) {
				graphics.fill(profileName.getX() - 4, profileName.getY() - 4, profileName.getX() + profileName.getWidth() + 4, profileName.getY() + 14, Theme.PANEL_2);
				graphics.outline(profileName.getX() - 4, profileName.getY() - 4, profileName.getWidth() + 8, 18, profileName.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
			}
			return;
		}
		if (conversations.isEmpty()) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.hud.chat.none").withStyle(ChatFormatting.GRAY), panel[0] + panel[2] / 2, panel[1] + 28,
				Theme.TEXT);
		}
		for (int i = 0; i < listRows.size(); i++) {
			Hotspot row = listRows.get(i);
			Social.Person person = conversations.get(listScroll + i);
			if ((row.isHovered() || row.isFocused())) {
				graphics.fill(row.getX(), row.getY(), row.getRight(), row.getBottom(), Theme.PANEL_2);
			}
			SocialPopups.face(graphics, person.uuid(), person.name(), row.getX() + 3, row.getY() + 2, 11);
			graphics.text(font, Theme.clip(font, Component.literal(person.name()), LIST_W - 50), row.getX() + 19, row.getY() + 4, Theme.TEXT, false);
			if (FloatingChats.has(person.uuid())) {
				Theme.icon(graphics, "check_small", row.getRight() - 12, row.getY() + 3, Theme.GREEN);
			}
			row.drawFocus(graphics);
		}
	}

	/** The add menu: the categories on the left, the search on top, the cards of one category (or what was found). */
	private void drawAdd(OrbitGraphics graphics, int[] panel) {
		int side = addSidebar();
		int right = panel[0] + panel[2];
		graphics.fill(panel[0] + 2, panel[1] + ADD_HEADER, right - 1, panel[1] + ADD_HEADER + 1, Theme.BORDER);
		graphics.fill(panel[0] + side, panel[1] + ADD_HEADER + 1, panel[0] + side + 1, panel[1] + panel[3] - 1, Theme.BORDER);
		boolean searching = !searched().isEmpty();
		for (int i = 0; i < categorySpots.size(); i++) {
			Hotspot spot = categorySpots.get(i);
			Category each = Category.values()[i];
			boolean open = !searching && !bundlesOpen && each == category;
			if (open || (spot.isHovered() || spot.isFocused())) {
				graphics.fill(spot.getX(), spot.getY(), spot.getRight(), spot.getBottom(), open ? Theme.PANEL_HOVER : Theme.PANEL_2);
			}
			if (open) {
				graphics.fill(spot.getX(), spot.getY(), spot.getX() + 2, spot.getBottom(), Theme.RED);
			}
			int color = open || (spot.isHovered() || spot.isFocused()) ? Theme.TEXT : Theme.MUTED;
			Theme.icon(graphics, each.icon, spot.getX() + 7, spot.getY() + 4, color);
			if (side >= 60) {
				graphics.text(font, Theme.clip(font, each.label(), side - 28), spot.getX() + 21, spot.getY() + 5, color, false);
			}
			spot.drawFocus(graphics);
		}
		if (bundleSpot != null) {
			Hotspot spot = bundleSpot;
			boolean open = !searching && bundlesOpen;
			graphics.fill(panel[0] + 2, spot.getY() - 3, panel[0] + side, spot.getY() - 2, Theme.BORDER);
			boolean hot = spot.isHovered() || spot.isFocused();
			if (open || hot) {
				graphics.fill(spot.getX(), spot.getY(), spot.getRight(), spot.getBottom(), open ? Theme.PANEL_HOVER : Theme.PANEL_2);
			}
			if (open) {
				graphics.fill(spot.getX(), spot.getY(), spot.getX() + 2, spot.getBottom(), Theme.RED);
			}
			int color = open || hot ? Theme.TEXT : Theme.MUTED;
			Theme.icon(graphics, "presets", spot.getX() + 7, spot.getY() + 4, color);
			if (side >= 60) {
				graphics.text(font, Theme.clip(font, spot.getMessage(), side - 28), spot.getX() + 21, spot.getY() + 5, color, false);
			}
			spot.drawFocus(graphics);
		}
		if (addSearch != null) {
			int x = addSearch.getX() - 13;
			graphics.fill(x, panel[1] + 4, x + addSearch.getWidth() + 16, panel[1] + 20, Theme.PANEL_2);
			graphics.outline(x, panel[1] + 4, addSearch.getWidth() + 16, 16, addSearch.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
			Theme.icon(graphics, "search", x + 2, panel[1] + 8, Theme.FAINT);
		}
		placeCards();
		int[] area = cardArea();
		graphics.enableScissor(area[0], area[1], area[0] + area[2], area[1] + area[3]);
		for (Card card : cards) {
			if (card.spot().getBottom() > area[1] && card.spot().getY() < area[1] + area[3]) {
				drawCard(graphics, card);
			}
		}
		graphics.disableScissor();
		if (cards.isEmpty()) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.menu.empty.search").withStyle(ChatFormatting.GRAY), area[0] + area[2] / 2, area[1] + 20, Theme.TEXT);
		}
		int most = maxAddScroll();
		addBar.draw(graphics, right - 5, area[1], area[1] + area[3], 2, Math.max(14, area[3] * area[3] / (area[3] + Math.max(0, most))), addScroll, most, mouseX, mouseY);
	}

	/** A card of the add menu: a small live preview of the component, its name under it. */
	private void drawCard(OrbitGraphics graphics, Card card) {
		Hotspot spot = card.spot();
		int x = spot.getX();
		int y = spot.getY();
		int cardW = spot.getWidth();
		int cardH = spot.getHeight();
		boolean on = card.type() != HudComponent.Type.CHAT || FloatingChats.available();
		if (card.bundle() != null) {
			drawBundleCard(graphics, card, card.bundle());
			return;
		}
		boolean hot = on && (spot.isHovered() || spot.isFocused());
		// The preview on a darker ground, the name in a strip under it.
		graphics.fill(x, y, x + cardW, y + cardH, hot ? Theme.PANEL_HOVER : Theme.PANEL_2);
		graphics.fill(x + 1, y + 1, x + cardW - 1, y + cardH - 14, Theme.BACKGROUND);
		graphics.outline(x, y, cardW, cardH, hot ? Theme.BORDER_LIGHT : Theme.BORDER);
		int areaW = cardW - 12;
		int areaH = cardH - 22;
		graphics.enableScissor(x + 1, y + 1, x + cardW - 1, y + cardH - 14);
		if (card.type() != HudComponent.Type.CHAT) {
			HudComponent sample = SAMPLES.computeIfAbsent(card.type(), HudComponent::sample);
			float scale = Math.min(1.25F, Math.min(areaW / (float) sample.width(), areaH / (float) sample.height()));
			int sw = Math.round(sample.width() * scale);
			int sh = Math.round(sample.height() * scale);
			sample.drawAt(graphics, x + (cardW - sw) / 2, y + 4 + (areaH - sh) / 2, scale, true);
		} else {
			drawChatSample(graphics, x + (cardW - 50) / 2, y + 5, on);
		}
		graphics.disableScissor();
		long there = card.type() == HudComponent.Type.CHAT ? 0 : HudLayout.components().stream().filter(component -> component.type == card.type()).count();
		if (there > 0) {
			// Already on the screen.
			Theme.icon(graphics, "check_small", x + cardW - 12, y + cardH - 12, Theme.GREEN);
		}
		graphics.text(font, Theme.clip(font, spot.getMessage(), cardW - (there > 0 ? 18 : 9)), x + 5, y + cardH - 11, on ? Theme.TEXT : Theme.FAINT, false);
		spot.drawFocus(graphics);
	}

	/** A bundle's card: its components around a hotbar, its name and what it is under them. */
	private void drawBundleCard(OrbitGraphics graphics, Card card, HudBundles bundle) {
		Hotspot spot = card.spot();
		int x = spot.getX();
		int y = spot.getY();
		int cardW = spot.getWidth();
		int cardH = spot.getHeight();
		boolean hot = spot.isHovered() || spot.isFocused();
		graphics.fill(x, y, x + cardW, y + cardH, hot ? Theme.PANEL_HOVER : Theme.PANEL_2);
		graphics.fill(x + 1, y + 1, x + cardW - 1, y + cardH - 14, Theme.BACKGROUND);
		graphics.outline(x, y, cardW, cardH, hot ? Theme.BORDER_LIGHT : Theme.BORDER);
		graphics.enableScissor(x + 1, y + 1, x + cardW - 1, y + cardH - 14);
		List<HudComponent> samples = BUNDLE_SAMPLES.computeIfAbsent(bundle, each -> each.make(true));
		HudBundles.drawPreview(graphics, samples, x + 6, y + 3, cardW - 12, cardH - 20);
		graphics.disableScissor();
		Theme.icon(graphics, bundle.icon, x + 5, y + cardH - 12, Theme.MUTED);
		graphics.text(font, Theme.clip(font, spot.getMessage(), cardW - 22), x + 17, y + cardH - 11, Theme.TEXT, false);
		spot.drawFocus(graphics);
	}

	/** A tiny chat window, for the chat window card. */
	private static void drawChatSample(OrbitGraphics graphics, int x, int y, boolean on) {
		int w = 50;
		int h = 36;
		int alpha = on ? 0xFF000000 : 0x80000000;
		graphics.fill(x, y, x + w, y + h, Theme.PANEL & 0xFFFFFF | alpha);
		graphics.outline(x, y, w, h, Theme.BORDER);
		graphics.fill(x, y, x + 2, y + h, 0xFF000000 | FloatingChats.DEFAULT_ACCENT);
		graphics.fill(x + 1, y + 8, x + w - 1, y + 9, Theme.BORDER);
		graphics.fill(x + 5, y + 2, x + 10, y + 7, Theme.MUTED);
		graphics.fill(x + 12, y + 4, x + 30, y + 5, Theme.MUTED);
		graphics.fill(x + 5, y + 12, x + 28, y + 18, 0xFF34343C);
		graphics.fill(x + 22, y + 21, x + w - 5, y + 27, 0xFF000000 | FloatingChats.DEFAULT_ACCENT);
		graphics.fill(x + 4, y + h - 6, x + w - 4, y + h - 3, Theme.PANEL_2);
	}
}
