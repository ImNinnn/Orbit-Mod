package dev.orbit.cosmetic.client.gui;

import dev.orbit.settings.ui.Widgets;
import dev.orbit.cosmetic.common.util.Lists;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.preview.PreviewBatch;
import dev.orbit.cosmetic.client.gui.preview.PreviewModel;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.client.host.HostScreen;
import dev.orbit.cosmetic.client.library.EmoteLibrary;
import dev.orbit.cosmetic.client.lobby.Lobby;
import dev.orbit.cosmetic.client.lobby.LobbyMenu;
import dev.orbit.cosmetic.common.library.OrbitState;
import dev.orbit.cosmetic.client.social.Social;
import dev.orbit.cosmetic.client.social.SocialScreen;
import dev.orbit.cosmetic.common.protocol.AssetId;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The player on the title and pause screens: your skin wearing your cosmetics, now and then playing one of your
 * emotes, with the Wardrobe button (and Players, in a world) under its feet. Opposite it, on the other side of the
 * vanilla buttons, is Orbit's stack of buttons: Host, Social, Screenshots, Settings and Statistics. With Essential
 * (when its menu cannot be switched off, see EssentialMenu),
 * which draws its own player there, the player moves to the left edge and the stack to the right edge.
 */
public final class MenuPlayer {
	private static final PreviewModel MODEL = new PreviewModel();
	private static final Random RANDOM = new Random();
	private static final boolean ESSENTIAL = OrbitPlatform.isModLoaded("essential") || OrbitPlatform.isModLoaded("essential-container");
	/**
	 * The Options button of each screen, and Orbit's buttons on it. Other mods (Essential, Mod Menu) may move the
	 * vanilla buttons after the screen is set up, so Orbit's follow the Options button every frame.
	 */
	private static final Map<Screen, AbstractWidget> OPTIONS = new WeakHashMap<>();
	private static final Map<Screen, List<FlatButton>> BUTTONS = new WeakHashMap<>();
	/** The buttons under the player: Wardrobe, and Players in a world. */
	private static final Map<Screen, List<FlatButton>> UNDER = new WeakHashMap<>();
	/** The arrow next to Settings while a newer Orbit can be installed. */
	private static final Map<Screen, FlatButton> EXTRA = new WeakHashMap<>();
	/** Menu time when the next random emote starts. */
	private static double nextEmote = 60;

	private MenuPlayer() {
	}

	public static void register() {
		OrbitPlatform.onScreenOpened((screen, hooks) -> {
			//? if >=1.20.2 {
			boolean menu = screen instanceof TitleScreen || screen instanceof PauseScreen pause && pause.showsPauseMenu();
			//?} else {
			/*// Before 1.20.2 the pause screen does not say whether it shows its menu (F3+Esc hides it): it has buttons then.
			boolean menu = screen instanceof TitleScreen || screen instanceof PauseScreen && !hooks.widgets().isEmpty();
			*///?}
			if (menu) {
				if (!settled) {
					settled = true;
					dev.orbit.cosmetic.client.EssentialMod.settle();
				}
				EssentialMenu.opened(screen);
				OPTIONS.put(screen, optionsButton(hooks.widgets()));
				boolean title = screen instanceof TitleScreen;
				addButtons(screen, hooks.widgets());
				addSwitch(screen, hooks.widgets());
				if (title) {
					// Where Minecraft put its buttons, and how wide Orbit's are: so when the lobby makes way for its menu.
					ORIGINAL.put(screen, rects(hooks.widgets()));
				}
				if (title) {
					LobbyMenu.opened(screen, hooks.widgets());
				}
				hooks.beforeDraw((graphics, mouseX, mouseY, partialTick) -> {
					boolean lobby = isLobby(screen);
					Boolean was = SHOWN.put(screen, lobby);
					if (was != null && was != lobby) {
						// The menu changed (a party began, the switch was pressed): the buttons move to their places.
						MOVING.put(screen, new Move(System.nanoTime(), rects(hooks.widgets())));
					}
					if (lobby) {
						LobbyMenu.place(screen, hooks.widgets(), BUTTONS.get(screen), UNDER.get(screen), EXTRA.get(screen));
					} else {
						if (title) {
							restore(screen);
							LobbyMenu.hide(screen);
						}
						placeButtons(screen);
					}
					move(screen);
					showOrbit(screen, !EssentialMenu.showing());
					if (!lobby) {
						placeSwitch(screen, hooks.widgets());
					}
				});
				hooks.afterDraw((graphics, mouseX, mouseY, partialTick) -> {
					if (EssentialMenu.showing()) {
						// Essential's menu: its player and buttons, not Orbit's.
						return;
					}
					if (isLobby(screen)) {
						badges(screen, graphics);
						LobbyMenu.draw(screen, graphics, mouseX, mouseY);
					} else {
						draw(screen, graphics, mouseX, mouseY, partialTick);
						PlayerMenu.draw(screen, graphics, mouseX, mouseY);
					}
				});
				// The wheel zooms on the lobby.
				hooks.onScroll((mouseX, mouseY, amount) -> isLobby(screen) && LobbyMenu.scroll(screen, mouseX, mouseY, amount));
				// Only the left button: another may be the sneak or jump key.
				hooks.onClick((mouseX, mouseY) -> dev.orbit.cosmetic.client.hud.HudInput.mouseDown(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT)
					&& !EssentialMenu.showing() && (isLobby(screen) ? LobbyMenu.click(screen, mouseX, mouseY) : clickPlayer(screen, hooks.widgets(), mouseX, mouseY)));
			}
		});
	}

	/** Essential's menu shows beside Orbit's (no switch to hide it): Orbit's player and buttons keep to the edges. */
	private static boolean essentialBeside() {
		return ESSENTIAL && !EssentialMenu.available();
	}

	private static boolean isLobby(Screen screen) {
		return screen instanceof TitleScreen && Lobby.on() && !EssentialMenu.showing();
	}

	// ---------------------------------------------------------------- Essential's buttons or Orbit's

	/** The square switch between Essential's buttons and Orbit's, on each menu (with Essential only). */
	private static final Map<Screen, FlatButton> SWITCH = new WeakHashMap<>();
	/** Essential's logo, drawn from Essential's own files (see EssentialMod.drawLogo). */
	private static final String ESSENTIAL_LOGO = "@essential";

	static {
		FlatButton.drawnIcon(ESSENTIAL_LOGO, (graphics, x, y, color) -> {
			if (!dev.orbit.cosmetic.client.EssentialMod.drawLogo(graphics, x + 1, y + 1, dev.orbit.cosmetic.client.EssentialMod.BLUE)) {
				graphics.text(net.minecraft.client.Minecraft.getInstance().font, "E", x + 2, y + 1, color, false);
			}
		});
	}

	/** Which came first was worked out in this game (see EssentialMod.settle). */
	private static boolean settled;

	private static void addSwitch(Screen screen, List<AbstractWidget> widgets) {
		if (!EssentialMenu.available()) {
			return;
		}
		boolean essential = EssentialMenu.showing();
		FlatButton button = FlatButton.icon(0, 0, 20, essential ? "orbit" : ESSENTIAL_LOGO,
			Component.translatable(essential ? "orbit_cosmetic.menu.show_orbit" : "orbit_cosmetic.menu.show_essential"), FlatButton.Style.SECONDARY,
			b -> EssentialMenu.toggle(screen));
		if (essential) {
			button.iconColor(Theme.RED);
		}
		widgets.add(button);
		SWITCH.put(screen, button);
	}

	/** Orbit's buttons shown, or hidden while Essential's are. */
	private static void showOrbit(Screen screen, boolean shown) {
		if (shown) {
			// (Shown as they are placed.)
			return;
		}
		for (Map<Screen, List<FlatButton>> each : List.of(BUTTONS, UNDER)) {
			List<FlatButton> buttons = each.get(screen);
			if (buttons != null) {
				buttons.forEach(button -> Widgets.setVisible(button, false));
			}
		}
		FlatButton extra = EXTRA.get(screen);
		if (extra != null) {
			Widgets.setVisible(extra, false);
		}
	}

	/** The switch beside the Options button, left of what is already there (the language button on the title screen). */
	private static void placeSwitch(Screen screen, List<AbstractWidget> widgets) {
		FlatButton button = SWITCH.get(screen);
		AbstractWidget options = OPTIONS.get(screen);
		if (button == null) {
			return;
		}
		if (options == null) {
			button.setPosition(4, 4);
			return;
		}
		int x = options.getX() - 24;
		int y = options.getY() + (options.getHeight() - 20) / 2;
		boolean taken = true;
		while (taken && x > 0) {
			taken = false;
			for (AbstractWidget widget : widgets) {
				if (widget != button && Widgets.visible(widget) && widget.getWidth() > 0 && widget.getX() < x + 20 && widget.getX() + widget.getWidth() > x
					&& widget.getY() < y + 20 && widget.getY() + widget.getHeight() > y) {
					taken = true;
					x -= 24;
					break;
				}
			}
		}
		button.setPosition(Math.max(2, x), y);
	}

	// ---------------------------------------------------------------- switching menus

	/** Buttons on their way to new places: since when, and where each was. */
	private record Move(long start, Map<AbstractWidget, int[]> from) {
	}

	private static final Map<Screen, Map<AbstractWidget, int[]>> ORIGINAL = new WeakHashMap<>();
	private static final Map<Screen, Boolean> SHOWN = new WeakHashMap<>();
	private static final Map<Screen, Move> MOVING = new WeakHashMap<>();

	private static Map<AbstractWidget, int[]> rects(List<AbstractWidget> widgets) {
		Map<AbstractWidget, int[]> rects = new java.util.IdentityHashMap<>();
		for (AbstractWidget widget : widgets) {
			rects.put(widget, new int[] {widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()});
		}
		return rects;
	}

	private static void restore(Screen screen) {
		Map<AbstractWidget, int[]> original = ORIGINAL.get(screen);
		if (original != null) {
			original.forEach((widget, rect) -> {
				widget.setPosition(rect[0], rect[1]);
				widget.setWidth(rect[2]);
			});
		}
	}

	/** Moves and resizes the buttons from where they were towards where they are now going (see Motion). */
	private static void move(Screen screen) {
		Move moving = MOVING.get(screen);
		if (moving == null) {
			return;
		}
		float e = dev.orbit.settings.ui.Motion.at((System.nanoTime() - moving.start()) / 1e9F);
		if (e >= 1) {
			MOVING.remove(screen);
			return;
		}
		moving.from().forEach((widget, from) -> {
			widget.setPosition(Math.round(from[0] + (widget.getX() - from[0]) * e), Math.round(from[1] + (widget.getY() - from[1]) * e));
			widget.setWidth(Math.max(1, Math.round(from[2] + (widget.getWidth() - from[2]) * e)));
		});
	}

	/** Keeps the files of the emote being shown loaded. */
	public static void assetsInUse(Set<AssetId> inUse) {
		if (MODEL.emote() != null) {
			inUse.add(MODEL.emote().asset);
		}
	}

	/** The screen's Options button, or null if it has none. */
	private static AbstractWidget optionsButton(List<AbstractWidget> widgets) {
		for (var widget : widgets) {
			if (widget.getMessage().getContents() instanceof TranslatableContents text && "menu.options".equals(text.getKey())) {
				return widget;
			}
		}
		return null;
	}

	/**
	 * Where the player stands (centre, feet, GUI pixels per block, Options row): left of the vanilla buttons, on its
	 * buttons in the Options row, or nowhere on very narrow windows.
	 */
	private static int[] area(Screen screen) {
		int width = screen.width;
		int height = screen.height;
		int space = width / 2 - 110;
		if (space < 70) {
			return null;
		}
		int row = row(screen);
		int feetY = row - 6;
		int size = Math.min(56, Math.min(essentialBeside() ? space / 4 : space / 2, height / 6));
		// The head (and raised arms) must stay on screen.
		size = Math.min(size, (feetY - 24) * 10 / 24);
		if (size < 12) {
			return null;
		}
		int centerX = essentialBeside() ? size * 3 / 2 + 6 : space / 2 + 4;
		return new int[] {centerX, feetY, size, row};
	}

	/** The names that take a whole row of the stack (Statistics shares its row with the square Settings button). */
	private static final String[] STACK_LABELS = {"orbit_cosmetic.menu.host", "orbit_cosmetic.menu.invite", "orbit_cosmetic.menu.social", "orbit_cosmetic.menu.hud", "orbit_cosmetic.menu.content",
		"orbit_cosmetic.menu.screenshots"};

	/** The square Settings button and Statistics: always the last two of the stack. */
	private static int settingsIndex(List<FlatButton> buttons) {
		return buttons.size() - 2;
	}

	private static int statsIndex(List<FlatButton> buttons) {
		return buttons.size() - 1;
	}

	/**
	 * How wide the stack's buttons are with their names, or 0 when a name would not fit whole: on small windows they
	 * are square, with only their icons (and their names as tooltips).
	 */
	private static int stackWidth(Screen screen) {
		int space = essentialBeside() ? 120 : screen.width / 2 - 110;
		var font = net.minecraft.client.Minecraft.getInstance().font;
		int needed = font.width(Component.translatable("orbit_cosmetic.menu.stats")) + 6 + 12 + 6 + 24;
		for (String key : STACK_LABELS) {
			needed = Math.max(needed, font.width(Component.translatable(key)) + 6 + 12 + 6);
		}
		int width = Math.min(Math.max(needed, 80), space - 16);
		return width >= needed && screen.height >= 200 ? width : 0;
	}

	/**
	 * The row Orbit lines up with: the Options button's on the title screen, the one under it (Save and Quit) on the
	 * pause menu.
	 */
	private static int row(Screen screen) {
		AbstractWidget options = OPTIONS.get(screen);
		if (options == null || !Widgets.visible(options)) {
			return screen.height / 2 + 66;
		}
		return options.getY() + (screen instanceof PauseScreen ? 24 : 0);
	}

	private static void addButtons(Screen screen, List<AbstractWidget> widgets) {
		List<FlatButton> buttons = new ArrayList<>();
		int width = stackWidth(screen);
		buttons.add(stackButton(width, HostScreen.invites() ? "person_add" : "host", HostScreen.invites() ? "orbit_cosmetic.menu.invite" : "orbit_cosmetic.menu.host",
			b -> HostScreen.open(screen)));
		buttons.add(stackButton(width, "social", "orbit_cosmetic.menu.social", b -> Compat.setScreen(new SocialScreen(screen))));
		buttons.add(stackButton(width, "image", "orbit_cosmetic.menu.screenshots", b -> Compat.setScreen(new ScreenshotsScreen(screen))));
		buttons.add(stackButton(width, "content", "orbit_cosmetic.menu.content", b -> ContentScreen.open(screen)));
		buttons.add(stackButton(width, "hud", "orbit_cosmetic.menu.hud", b -> dev.orbit.cosmetic.client.hud.HudEditorScreen.open(screen)));
		// A square button, beside Statistics.
		buttons.add(FlatButton.icon(0, 0, 20, "settings", Component.translatable("orbit_cosmetic.menu.settings"), FlatButton.Style.SECONDARY,
			b -> Compat.setScreen(new OrbitSettingsScreen(screen))));
		dev.orbit.cosmetic.client.Extras.Extra extra = dev.orbit.cosmetic.client.Extras.withButton();
		Component extraLabel = extra == null ? null : extra.button();
		if (extra != null && extraLabel != null) {
			// What only some builds have (a newer Orbit to install): an arrow beside Settings.
			FlatButton arrow = FlatButton.icon(0, 0, 20, "download", extraLabel, FlatButton.Style.PRIMARY, b -> extra.open(screen));
			widgets.add(arrow);
			EXTRA.put(screen, arrow);
		}
		buttons.add(stackButton(width, FlatButton.OWN_FACE, "orbit_cosmetic.menu.stats", b -> Compat.setScreen(new AccountScreen(screen))));
		List<FlatButton> under = new ArrayList<>();
		under.add(FlatButton.icon(0, 0, 20, "orbit", Component.translatable("orbit_cosmetic.menu.wardrobe"), FlatButton.Style.SECONDARY,
			b -> Compat.setScreen(new OrbitMenuScreen(screen))).iconColor(Theme.RED));
		if (screen instanceof TitleScreen && Lobby.available()) {
			under.add(FlatButton.icon(0, 0, 20, "window", Component.translatable("orbit_cosmetic.lobby.switch"), FlatButton.Style.SECONDARY, b -> Lobby.switchMenu()));
		}
		if (screen instanceof PauseScreen) {
			FlatButton players = FlatButton.icon(0, 0, 20, "player", Component.translatable("orbit_cosmetic.players.button"), FlatButton.Style.SECONDARY,
				b -> Compat.setScreen(new PlayersScreen(screen)));
			players.active = PlayersScreen.available();
			under.add(players);
		}
		widgets.addAll(under);
		widgets.add(new Announcement(screen));
		widgets.addAll(buttons);
		UNDER.put(screen, under);
		BUTTONS.put(screen, buttons);
		placeButtons(screen);
	}

	private static FlatButton stackButton(int width, String icon, String key, java.util.function.Consumer<FlatButton> onPress) {
		Component label = Component.translatable(key);
		if (width == 0) {
			return FlatButton.icon(0, 0, 20, icon, label, FlatButton.Style.SECONDARY, onPress);
		}
		FlatButton button = new FlatButton(0, 0, width, 20, label, icon, FlatButton.Style.SECONDARY, onPress).alignLeft();
		return button;
	}

	/**
	 * Puts Orbit's stack opposite the player, its bottom on the Options button's row (along the top on windows too
	 * small for it).
	 */
	private static void placeButtons(Screen screen) {
		List<FlatButton> under = UNDER.get(screen);
		if (under != null) {
			// Under the player, on the Options row (in the top left corner when there is no room for the player).
			int[] area = area(screen);
			int x = area != null ? area[0] - (under.size() * 24 - 4) / 2 : 4;
			int y = area != null ? area[3] : 4;
			for (FlatButton button : under) {
				button.setPosition(x, y);
				x += 24;
			}
		}
		List<FlatButton> buttons = BUTTONS.get(screen);
		if (buttons == null) {
			return;
		}
		int buttonWidth = Lists.first(buttons).getWidth();
		// Statistics and the square Settings share the last row (one under the other when the buttons are square).
		boolean shared = buttonWidth > 20;
		int stackHeight = (buttons.size() - (shared ? 1 : 0)) * 24 - 4;
		int bottom = row(screen) + 20;
		int space = screen.width / 2 - 110;
		if (bottom - stackHeight < 4 || !essentialBeside() && space < buttonWidth + 8) {
			int total = -4;
			for (FlatButton button : buttons) {
				total += button.getWidth() + 4;
			}
			int x = screen.width - 4 - total;
			for (FlatButton button : buttons) {
				button.setPosition(x, 4);
				x += button.getWidth() + 4;
			}
			placeExtraButton(screen, buttons);
			return;
		}
		int x = essentialBeside() ? screen.width - buttonWidth - 6 : screen.width - space / 2 - 4 - buttonWidth / 2;
		int y = bottom - stackHeight;
		for (int i = 0; i < buttons.size(); i++) {
			FlatButton button = buttons.get(i);
			if (shared && i == settingsIndex(buttons)) {
				continue;
			}
			if (shared && i == statsIndex(buttons)) {
				button.setWidth(buttonWidth - 24);
				button.setPosition(x, y);
				buttons.get(settingsIndex(buttons)).setPosition(x + buttonWidth - 20, y);
				y += 24;
				continue;
			}
			if (i != settingsIndex(buttons)) {
				button.setWidth(buttonWidth);
			}
			button.setPosition(x, y);
			y += 24;
		}
		placeExtraButton(screen, buttons);
	}

	/** The extra button (a newer Orbit), just left of the row of Statistics and Settings (or of the row along the top). */
	private static void placeExtraButton(Screen screen, List<FlatButton> buttons) {
		FlatButton arrow = EXTRA.get(screen);
		if (arrow == null || buttons.size() < 2) {
			return;
		}
		FlatButton stats = buttons.get(statsIndex(buttons));
		FlatButton settings = buttons.get(settingsIndex(buttons));
		int left = Math.min(stats.getX(), settings.getX());
		if (Lists.first(buttons).getY() == stats.getY()) {
			// Along the top: left of the whole row.
			left = Lists.first(buttons).getX();
		}
		arrow.setPosition(left - 24, stats.getY());
	}

	/** Unread messages and friend requests, on the Social button. */
	private static void badges(Screen screen, OrbitGraphics graphics) {
		List<FlatButton> buttons = BUTTONS.get(screen);
		if (buttons == null) {
			return;
		}
		Social social = OrbitClient.get().social();
		int count = social.unreadTotal() + social.incoming().size();
		if (count == 0) {
			return;
		}
		FlatButton button = buttons.get(1);
		String text = count > 99 ? "99+" : Integer.toString(count);
		var font = net.minecraft.client.Minecraft.getInstance().font;
		int w = Math.max(9, font.width(text) + 4);
		int x = button.getX() + button.getWidth() - w + 3;
		int y = button.getY() - 3;
		graphics.fill(x, y, x + w, y + 9, Theme.RED);
		graphics.text(font, text, x + (w - font.width(text) + 1) / 2, y + 1, Theme.TEXT, false);
	}

	private static void draw(Screen screen, OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		badges(screen, graphics);
		OrbitClient orbit = OrbitClient.get();
		if (!orbit.config().menuPlayer) {
			return;
		}
		int[] area = area(screen);
		if (area == null) {
			return;
		}
		int size = area[2];
		// A box over the buttons, wide enough for wings and the like; the player is sized to fit it.
		int x0 = Math.max(0, area[0] - size * 3 / 2);
		int y0 = Math.max(0, area[1] - size * 2 - size * 2 / 5);
		int x1 = area[0] + (area[0] - x0);
		int y1 = area[1] + 4;
		MODEL.setWorn(orbit.equipped());
		randomEmote(orbit);
		// Turn a little towards the mouse, like the inventory player.
		float yaw = (float) Math.atan((area[0] - mouseX) / 60.0) * 25.0F;
		float pitch = (float) Math.atan((area[1] - size * 1.6 - mouseY) / 60.0) * -15.0F;
		// Steady: the player keeps its size when an emote starts.
		PreviewBatch.panel(graphics, x0, y0, x1, y1, List.of(MODEL.entryIn(0, 0, x1 - x0, y1 - y0, yaw, pitch, partialTick, true)));
	}

	/**
	 * The Orbit team's message ("Summer Cosmetics!"), a widget of the screen so tooltips (the Wardrobe button's) are
	 * drawn over it.
	 */
	private static final class Announcement extends net.minecraft.client.gui.components.AbstractWidget {
		private final Screen screen;

		Announcement(Screen screen) {
			super(0, 0, 0, 0, Component.empty());
			this.screen = screen;
			this.active = false;
		}

		@Override
		//? if >=26.4 {
		/*protected void extractWidgetRenderState(GuiGraphicsExtractor extractor) {
			int mouseX = extractor.mouseX();
			int mouseY = extractor.mouseY();
			float partialTick = extractor.partialTicks();
		*///?} else {
		protected void extractWidgetRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
		//?}
			if (EssentialMenu.showing()) {
				return;
			}
			OrbitGraphics graphics = OrbitGraphics.of(extractor);
			announcement(screen, graphics);
		}

		@Override
		protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
		}
	}

	/**
	 * The Orbit team's message ("Summer Cosmetics!") in a box under the Wardrobe button while there is one (in the top
	 * left corner on small windows).
	 */
	private static void announcement(Screen screen, OrbitGraphics graphics) {
		if (screen instanceof TitleScreen && Lobby.on()) {
			return; // the lobby shows it itself
		}
		String text = OrbitClient.get().backend().announcement();
		List<FlatButton> under = UNDER.get(screen);
		if (text == null || under == null || under.isEmpty()) {
			return;
		}
		var font = net.minecraft.client.Minecraft.getInstance().font;
		FlatButton first = Lists.first(under);
		FlatButton last = Lists.last(under);
		int center = (first.getX() + last.getX() + last.getWidth()) / 2;
		int maxWidth = Clamp.clamp((essentialBeside() ? 120 : screen.width / 2 - 110) - 8, 80, 170);
		List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(text), maxWidth - 14);
		lines = lines.subList(0, Math.min(3, lines.size()));
		int width = 14;
		for (var line : lines) {
			width = Math.max(width, font.width(line) + 14);
		}
		int height = lines.size() * 10 + 8;
		int x = Clamp.clamp(center - width / 2, 4, Math.max(4, screen.width - width - 4));
		int y = first.getY() + first.getHeight() + 4;
		if (y + height > screen.height - 12) {
			// No room above Minecraft's version line: in the top left corner instead.
			x = 4;
			y = 4;
		}
		int[] at = AnnouncementGlide.at(x, y);
		x = at[0];
		y = at[1];
		Theme.panel(graphics, x, y, width, height);
		graphics.fill(x, y, x + 2, y + height, Theme.RED);
		int lineY = y + 5;
		for (var line : lines) {
			graphics.centeredText(font, line, x + 1 + width / 2, lineY, Theme.TEXT);
			lineY += 10;
		}
	}

	/** A click on the player of the main menu opens their menu (where nothing else is). */
	private static boolean clickPlayer(Screen screen, List<AbstractWidget> widgets, double mouseX, double mouseY) {
		if (PlayerMenu.click(screen, mouseX, mouseY)) {
			return true;
		}
		int[] area = screen instanceof TitleScreen && OrbitClient.get().config().menuPlayer ? area(screen) : null;
		if (area == null || !Theme.inside(mouseX, mouseY, area[0] - area[2] / 2, area[1] - area[2] * 2, area[2], area[2] * 2)
			|| widgets.stream().anyMatch(widget -> Widgets.visible(widget) && widget.isMouseOver(mouseX, mouseY))) {
			return false;
		}
		PlayerMenu.openOwn(screen, (int) mouseX, (int) mouseY);
		return true;
	}

	/** Whether a key mapping's key is held, in menus too (where key mappings hear nothing): a key or a mouse button. */
	public static boolean held(net.minecraft.client.KeyMapping mapping) {
		var key = ((dev.orbit.cosmetic.client.mixin.KeyMappingAccessor) mapping).orbit$key();
		if (key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE) {
			return dev.orbit.cosmetic.client.hud.HudInput.mouseDown(key.getValue());
		}
		//? if >=26.3 {
		boolean keyboard = key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD;
		//?} else
		/*boolean keyboard = key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM;*/
		return keyboard && key.getValue() > 0 && Compat.keyDown(key.getValue());
	}

	private static boolean wheelHeld;

	/** The emote wheel's key on the main menu (menus do not hear key mappings). Called every tick. */
	public static void tick() {
		var minecraft = net.minecraft.client.Minecraft.getInstance();
		boolean typing = Compat.screen() != null && Compat.screen().getFocused() instanceof net.minecraft.client.gui.components.EditBox;
		boolean held = Compat.screen() instanceof TitleScreen && minecraft.level == null && !typing && held(OrbitClient.get().emoteWheelKey());
		if (held && !wheelHeld) {
			Compat.setScreen(new EmoteWheelScreen(Compat.screen()));
		}
		wheelHeld = held;
	}

	/** Plays one of the player's emotes in the menu (and for the party in the lobby). */
	static void playEmote(EmoteLibrary.LocalEmote emote) {
		if (emote.asset() == null) {
			return;
		}
		OrbitClient.get().registry().prepare(emote.asset(), emote.file().model());
		nextEmote = OrbitClient.get().menuTime() + 500;
		MODEL.playEmote(emote.asset(), emote.file().particles());
		Lobby.play(emote);
		OrbitClient.get().emoteController().playInMenu(emote);
	}

	/** The emote played in the menu came to its end (one that loops: after a while). */
	public static boolean emoteEnded() {
		var emote = Lobby.on() ? Lobby.ownEmote() : MODEL.emote();
		return emote == null || emote.hasShown(OrbitClient.get().menuTime(), 20);
	}

	public static void stopEmote() {
		MODEL.stopEmote();
		Lobby.stopEmote();
	}

	/** Every 12 to 25 seconds, one of the player's emotes (from the wheels first). */
	private static void randomEmote(OrbitClient orbit) {
		double now = orbit.menuTime();
		if (MODEL.emote() != null || now < nextEmote) {
			return;
		}
		nextEmote = now + 240 + RANDOM.nextInt(260);
		List<EmoteLibrary.LocalEmote> choices = new ArrayList<>();
		EmoteLibrary emotes = orbit.emotes();
		for (int wheel = 0; wheel < emotes.wheels().size(); wheel++) {
			for (int slot = 0; slot < OrbitState.WHEEL_SLOTS; slot++) {
				EmoteLibrary.LocalEmote emote = emotes.slot(wheel, slot);
				if (emote != null) {
					choices.add(emote);
				}
			}
		}
		if (choices.isEmpty()) {
			choices.addAll(emotes.emotes());
		}
		if (!choices.isEmpty()) {
			EmoteLibrary.LocalEmote emote = choices.get(RANDOM.nextInt(choices.size()));
			if (emote.asset() != null) {
				MODEL.playEmote(emote.asset(), emote.file().particles());
			}
		}
	}
}
