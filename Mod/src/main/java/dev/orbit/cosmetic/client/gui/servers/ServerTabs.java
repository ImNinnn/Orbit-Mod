package dev.orbit.cosmetic.client.gui.servers;

import dev.orbit.settings.ui.Widgets;
import dev.orbit.cosmetic.common.util.Lists;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import dev.orbit.settings.ui.OrbitWidget;
import dev.orbit.settings.gfx.OrbitGraphics;
import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.EssentialMod;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.mixin.JoinMultiplayerScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Three tabs over Minecraft's Multiplayer screen, laid out and drawn like Minecraft's own tab bar (Create World):
 * Favorites (Minecraft's server list, as it is), Friends (worlds friends host) and Recommended (popular servers). The
 * top bar becomes as high as the tabs (they take the title's place), and the selected tab is filled with the list's
 * background, so it opens onto the list under it. With Essential, its own tabs are hidden and a fourth, Discover,
 * shows Essential's discovered servers on Minecraft's screen; Friends lists Essential friends' servers as well.
 */
public final class ServerTabs {
	public static final int FAVORITES = 0;
	public static final int FRIENDS = 1;
	public static final int RECOMMENDED = 2;
	/** Essential's Discover list (with Essential only). */
	public static final int DISCOVER = 3;
	private static final String[] KEYS = {"orbit_cosmetic.servers.favorites", "orbit_cosmetic.servers.friends", "orbit_cosmetic.servers.recommended",
		"orbit_cosmetic.servers.discover"};
	/** The top bar's height with the tabs in it. */
	public static final int TAB_HEIGHT = 24;
	private static final int MAX_WIDTH = 400;
	private static final int MARGIN = 14;

	/** Which of Favorites and Discover the Multiplayer screen is on (with Essential), as picked in Orbit's tabs. */
	private static int wanted = FAVORITES;

	private ServerTabs() {
	}

	public static void register() {
		OrbitPlatform.onScreenOpened((screen, hooks) -> {
			if (shownOn(screen)) {
				// The tabs take the title's place.
				for (var widget : hooks.widgets()) {
					if (widget instanceof StringWidget text && text.getMessage().getString().equals(screen.getTitle().getString())) {
						Widgets.setVisible(text, false);
					}
				}
				JoinMultiplayerScreenAccessor multiplayer = (JoinMultiplayerScreenAccessor) screen;
				Screen parent = multiplayer.orbit$lastScreen();
				// Essential's tabs give way to Orbit's: Favorites and Discover are its lists on this screen, its Friends
				// list is part of Orbit's Friends tab.
				int selected = FAVORITES;
				if (EssentialMod.hideTabs(screen)) {
					int essential = EssentialMod.multiplayerTab();
					if (essential == EssentialMod.FRIENDS_TAB) {
						Minecraft.getInstance().execute(() -> open(FRIENDS, parent));
					}
					if (essential == EssentialMod.DISCOVER_TAB && wanted != DISCOVER) {
						// Essential opens on Discover by itself while Minecraft's server list is empty: Favorites
						// stays the list Orbit opens on unless Discover was picked.
						Minecraft.getInstance().execute(() -> EssentialMod.switchTab(screen, EssentialMod.FAVORITES_TAB));
					} else if (essential == EssentialMod.DISCOVER_TAB) {
						selected = DISCOVER;
					}
				}
				// The top bar holds the tabs: as high as they are, with the list right under it.
				//? if >=1.21.9 {
				multiplayer.orbit$layout().setHeaderHeight(TAB_HEIGHT);
				multiplayer.orbit$layout().arrangeElements();
				if (multiplayer.orbit$serverList() != null) {
					multiplayer.orbit$serverList().updateSize(screen.width, multiplayer.orbit$layout());
				}
				//?} else if >=1.20.2 {
				/*// Before 1.21.9 the list sits at a fixed place: it starts under the tabs instead, ending where it did (the
				// title is not drawn: MultiplayerTitleMixin).
				var list = multiplayer.orbit$serverList();
				if (list != null) {
					list.updateSizeAndPosition(screen.width, list.getY() + list.getHeight() - TAB_HEIGHT, TAB_HEIGHT);
				}
				*///?} else {
				/*// Before 1.20.2 the list starts under the tabs and ends where the game puts it.
				var list = multiplayer.orbit$serverList();
				if (list != null) {
					list.updateSize(screen.width, screen.height, TAB_HEIGHT, screen.height - 64);
				}
				*///?}
				List<AbstractWidget> tabs = tabs(screen.width, selected, parent);
				underTabs(multiplayer.orbit$serverList(), tabs);
				hooks.widgets().addAll(tabs);
			}
		});
	}

	/** Whether Orbit's tabs are on this screen (the Multiplayer screen, while Orbit Cloud is used). */
	public static boolean shownOn(Screen screen) {
		return screen instanceof JoinMultiplayerScreen && OrbitClient.get().config().useBackend;
	}

	/**
	 * The tabs at the top of a screen {@code width} wide, as Minecraft lays out its tab bar (at most 400 wide, 14 from
	 * each side): three, or four with Essential; {@code parent} is where Back goes.
	 */
	public static List<AbstractWidget> tabs(int width, int selected, @Nullable Screen parent) {
		int count = EssentialMod.available() ? 4 : 3;
		int tabsWidth = Math.min(MAX_WIDTH, width) - MARGIN * 2;
		int tabWidth = tabsWidth / count / 2 * 2;
		int left = (width - tabWidth * count) / 2 / 2 * 2;
		List<AbstractWidget> tabs = new java.util.ArrayList<>();
		for (int tab = 0; tab < count; tab++) {
			tabs.add(new Tab(left + tabWidth * tab, tabWidth, tab, selected, parent));
		}
		return tabs;
	}

	/** Lists right under the tabs, and where the tabs are (their top line is drawn beside the tabs only). */
	private static final Map<AbstractSelectionList<?>, int[]> UNDER_TABS = new WeakHashMap<>();

	/** Marks a list as being right under these tabs. */
	public static void underTabs(@Nullable AbstractSelectionList<?> list, List<AbstractWidget> tabs) {
		if (list != null && !tabs.isEmpty()) {
			UNDER_TABS.put(list, new int[] {Lists.first(tabs).getX(), Lists.last(tabs).getRight()});
		}
	}

	/**
	 * Draws a list's top and bottom lines when it is under the tabs (the top one beside the tabs only, as Minecraft's
	 * tab bar does); false for any other list.
	 */
	public static boolean drawSeparators(AbstractSelectionList<?> list, OrbitGraphics graphics) {
		//? if >=1.20.5 {
		int[] tabs = UNDER_TABS.get(list);
		if (tabs == null) {
			return false;
		}
		boolean inWorld = Minecraft.getInstance().level != null;
		// (The game's own separators, named here: its in-world ones are private since 26.4.)
		Identifier header = inWorld ? Identifier.withDefaultNamespace("textures/gui/inworld_header_separator.png") : Screen.HEADER_SEPARATOR;
		Identifier footer = inWorld ? Identifier.withDefaultNamespace("textures/gui/inworld_footer_separator.png") : Screen.FOOTER_SEPARATOR;
		int y = list.getY() - 2;
		graphics.texture(header, list.getX(), y, 0, 0, Math.max(0, tabs[0] - list.getX()), 2, 32, 2);
		graphics.texture(header, tabs[1], y, 0, 0, Math.max(0, list.getRight() - tabs[1]), 2, 32, 2);
		graphics.texture(footer, list.getX(), list.getBottom(), 0, 0, list.getWidth(), 2, 32, 2);
		return true;
		//?} else {
		/*// Before 1.20.5 lists draw their own edges (and Orbit does not hook them).
		return false;
		*///?}
	}

	static void open(int tab, @Nullable Screen parent) {
		if (tab == FAVORITES || tab == DISCOVER) {
			wanted = tab;
			// Essential shows its list of the two on Minecraft's screen, as its setting says.
			EssentialMod.multiplayerTab(tab == DISCOVER ? EssentialMod.DISCOVER_TAB : EssentialMod.FAVORITES_TAB);
		}
		Compat.setScreen(switch (tab) {
			case FRIENDS -> new OrbitServersScreen(parent, FRIENDS);
			case RECOMMENDED -> new OrbitServersScreen(parent, RECOMMENDED);
			default -> new JoinMultiplayerScreen(parent);
		});
	}

	/** One tab, with Minecraft's tab textures. */
	private static final class Tab extends OrbitWidget {
		private static final Identifier SELECTED = Identifier.withDefaultNamespace("widget/tab_selected");
		private static final Identifier SELECTED_HOT = Identifier.withDefaultNamespace("widget/tab_selected_highlighted");
		private static final Identifier NORMAL = Identifier.withDefaultNamespace("widget/tab");
		private static final Identifier NORMAL_HOT = Identifier.withDefaultNamespace("widget/tab_highlighted");

		private final int tab;
		private final boolean selected;
		private final @Nullable Screen parent;

		private static final Identifier LIST_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/menu_list_background.png");
		private static final Identifier INWORLD_LIST_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/inworld_menu_list_background.png");

		Tab(int x, int width, int tab, int selected, @Nullable Screen parent) {
			super(x, 0, width, TAB_HEIGHT, Component.translatable(KEYS[tab]));
			this.tab = tab;
			this.selected = tab == selected;
			this.parent = parent;
		}

		@Override
		protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
			boolean hot = (isHovered() || isFocused());
			Identifier sprite = selected ? hot ? SELECTED_HOT : SELECTED : hot ? NORMAL_HOT : NORMAL;
			graphics.sprite(sprite, getX(), getY(), getWidth(), getHeight());
			Font font = Minecraft.getInstance().font;
			if (selected) {
				//? if >=1.20.5 {
				// Filled like the server list under it (over its top line), so the tab opens onto it.
				Identifier background = Minecraft.getInstance().level == null ? LIST_BACKGROUND : INWORLD_LIST_BACKGROUND;
				Screen.extractMenuBackgroundTexture(graphics.raw(), background, getX() + 2, getY() + 2, getX() + 2, getY() + 2, getWidth() - 4, getHeight() - 2);
				//?}
				int w = Math.min(font.width(getMessage()), getWidth() - 4);
				int left = getX() + (getWidth() - w) / 2;
				graphics.fill(left, getBottom() - 2, left + w, getBottom() - 1, -1);
			}
			int textY = getY() + (getHeight() - 8) / 2 + (selected ? 0 : 2);
			graphics.centeredText(font, getMessage(), getX() + getWidth() / 2, textY, selected ? -1 : 0xFFA0A0A0);
		}

		@Override
		public void onClick(OrbitClick event, boolean doubleClick) {
			if (!selected) {
				open(tab, parent);
			}
		}

		@Override
		public boolean keyPressed(OrbitKey event) {
			if (isFocused() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_SPACE || event.key() == InputConstants.KEY_NUMPADENTER)) {
				onClick((OrbitClick) null, false);
				return true;
			}
			return false;
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}
}
