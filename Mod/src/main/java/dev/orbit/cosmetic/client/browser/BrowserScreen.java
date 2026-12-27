package dev.orbit.cosmetic.client.browser;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.OrbitKeys;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.common.browser.Bookmark;
import dev.orbit.cosmetic.common.browser.WebAddress;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitChar;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.Hotspot;
import dev.orbit.settings.ui.OrbitWidget;
import dev.orbit.settings.ui.SmoothScroll;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * The in-game browser: tabs, the address bar and its buttons, and the page (or the start page: the bookmarks). The
 * page takes the keyboard while it is clicked on, except the browser's own shortcuts and Escape.
 */
public final class BrowserScreen extends OrbitScreen {
	private static final String RELOAD = "@reload";
	private static final int TILE_H = 28;
	/** What the browser's buttons take above the page. */
	private static final int TOP = 42;

	static {
		// A round arrow (no picture of the settings library looks like it).
		String[] rows = {"..###..#.", ".#...#.#.", "#.....##.", "#....###.", "#........", "#.......#", ".#.....#.", "..#####..", "........."};
		FlatButton.drawnIcon(RELOAD, (graphics, x, y, color) -> {
			for (int row = 0; row < rows.length; row++) {
				for (int column = 0; column < 9; column++) {
					if (rows[row].charAt(column) == '#') {
						graphics.fill(x + column, y + row, x + column + 1, y + row + 1, color);
					}
				}
			}
		});
	}

	private EditBox address;
	private @Nullable PageView view;
	private final List<Hotspot> tabSpots = new ArrayList<>();
	private final List<Hotspot> closeSpots = new ArrayList<>();
	private final List<Hotspot> tiles = new ArrayList<>();
	private FlatButton back;
	private FlatButton forward;
	/** What the widgets were made for: made again when a tab, a bookmark or the page's state changes. */
	private String shown = "";
	private double scroll;
	private final SmoothScroll smooth = smoothScroll(() -> scroll, v -> scroll = v);
	/** The browser's key went down here and nothing else since: letting it go closes the browser (it may be AltGr, for typing). */
	private boolean keyAlone;

	BrowserScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.browser.title"), parent);
	}

	/** Pages may show messages and accounts. */
	@Override
	public boolean isPrivate() {
		return true;
	}

	@Override
	protected int[] panel() {
		int margin = width < 480 ? 3 : 8;
		return new int[] {margin, margin, width - margin * 2, height - margin * 2};
	}

	/** Where the page is: x, y, width, height. */
	private int[] area() {
		int[] p = panel();
		return new int[] {p[0] + 1, p[1] + TOP, p[2] - 2, p[3] - TOP - 1};
	}

	private double pixels() {
		return minecraft.getWindow().getGuiScale();
	}

	private String state() {
		Browser.Tab tab = Browser.tab();
		return Browser.tabs().size() + "/" + Browser.selected() + "/" + System.identityHashCode(tab) + "/" + (tab.page != null) + "/" + (tab.waiting != null) + "/"
			+ Browser.bookmarks().size() + "/" + Browser.isBookmarked(tab.address()) + "/" + BrowserWindow.isOnHud() + "/" + (tab.page != null && tab.page.isLoading()) + "/" + (tab.page != null && tab.page.error() != null);
	}

	private boolean startPage() {
		Browser.Tab tab = Browser.tab();
		return tab.page == null && tab.waiting == null;
	}

	@Override
	protected void init() {
		boolean typing = address != null && address.isFocused();
		String typed = typing ? address.getValue() : null;
		boolean first = address == null;
		shown = state();
		int[] p = panel();
		int[] area = area();
		Browser.Tab tab = Browser.tab();
		// The page's size in the window's pixels.
		Browser.size((int) Math.round(area[2] * pixels()), (int) Math.round(area[3] * pixels()));

		tabSpots.clear();
		closeSpots.clear();
		List<Browser.Tab> tabs = Browser.tabs();
		int tabWidth = tabWidth();
		for (int i = 0; i < tabs.size(); i++) {
			int index = i;
			int x = p[0] + 4 + i * (tabWidth + 2);
			Hotspot spot = addRenderableWidget(new Hotspot(tabName(tabs.get(i)), s -> select(index)).onSecondary(s -> close(index)));
			tabSpots.add(spot.place(x, p[1] + 4, tabWidth - (tabWidth >= 40 ? 13 : 0), 15));
			if (tabWidth >= 40) {
				closeSpots.add(addRenderableWidget(new Hotspot(Component.translatable("orbit_cosmetic.browser.close_tab"), s -> close(index))
					.place(x + tabWidth - 13, p[1] + 4, 13, 15)));
			}
		}
		if (tabs.size() < Browser.MAX_TABS) {
			addRenderableWidget(FlatButton.icon(p[0] + 4 + tabs.size() * (tabWidth + 2), p[1] + 3, 16, "plus", Component.translatable("orbit_cosmetic.browser.new_tab"),
				FlatButton.Style.SECONDARY, b -> newTab()));
		}
		addRenderableWidget(FlatButton.icon(p[0] + p[2] - 20, p[1] + 3, 16, "close", Component.translatable("orbit_cosmetic.browser.close"), FlatButton.Style.SECONDARY,
			b -> onClose()));
		boolean onHud = BrowserWindow.isOnHud();
		FlatButton hud = addRenderableWidget(FlatButton.icon(p[0] + p[2] - 38, p[1] + 3, 16, "hud",
			Component.translatable(onHud ? "orbit_cosmetic.browser.hud.hide" : "orbit_cosmetic.browser.hud.show"), FlatButton.Style.SECONDARY, b -> BrowserWindow.toggle()));
		if (onHud) {
			hud.iconColor(Theme.RED);
		}

		int y = p[1] + 22;
		int x = p[0] + 4;
		WebPage page = tab.page;
		back = addRenderableWidget(FlatButton.icon(x, y, 16, "back", Component.translatable("orbit_cosmetic.browser.back"), FlatButton.Style.SECONDARY, b -> {
			if (Browser.tab().page != null) {
				Browser.tab().page.back();
			}
		}));
		forward = addRenderableWidget(FlatButton.icon(x + 18, y, 16, "forward", Component.translatable("orbit_cosmetic.browser.forward"), FlatButton.Style.SECONDARY, b -> {
			if (Browser.tab().page != null) {
				Browser.tab().page.forward();
			}
		}));
		boolean loading = page != null && page.isLoading();
		addRenderableWidget(FlatButton.icon(x + 36, y, 16, loading ? "close" : RELOAD, Component.translatable(loading ? "orbit_cosmetic.browser.stop" : "orbit_cosmetic.browser.reload"),
			FlatButton.Style.SECONDARY, b -> {
				if (page != null && loading) {
					page.stop();
				} else if (page != null) {
					page.reload();
				}
			})).active = page != null;
		int right = p[0] + p[2] - 20;
		FlatButton outside = addRenderableWidget(FlatButton.icon(right, y, 16, "popout", Component.translatable("orbit_cosmetic.browser.outside"), FlatButton.Style.SECONDARY, b -> {
			try {
				Links.openOutside(URI.create(Browser.tab().address()));
			} catch (IllegalArgumentException e) {
				// An address Java cannot read: nothing to open.
			}
		}));
		boolean marked = Browser.isBookmarked(tab.address());
		FlatButton heart = addRenderableWidget(FlatButton.icon(right - 18, y, 16, marked ? "heart" : "heart_empty",
			Component.translatable(marked ? "orbit_cosmetic.browser.unbookmark" : "orbit_cosmetic.browser.bookmark"), FlatButton.Style.SECONDARY,
			b -> Browser.toggleBookmark(Browser.tab().title(), Browser.tab().address())));
		outside.active = heart.active = WebAddress.isWeb(tab.address());
		if (marked) {
			heart.iconColor(Theme.RED);
		}

		address = new EditBox(font, x + 72, y + 4, right - 18 - (x + 72) - 8, 10, Component.translatable("orbit_cosmetic.browser.address"));
		address.setBordered(false);
		address.setMaxLength(2048);
		address.setTextColor(Theme.TEXT);
		address.setHint(Component.translatable("orbit_cosmetic.browser.address").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
		address.setValue(typed != null ? typed : tab.address());
		if (typed == null) {
			address.setCursorPosition(0);
			address.setHighlightPos(0);
		}
		addRenderableWidget(address);

		tiles.clear();
		view = null;
		if (page != null && page.error() == null) {
			view = addRenderableWidget(new PageView(page, area[0], area[1], area[2], area[3]));
		} else if (startPage()) {
			for (Bookmark bookmark : Browser.bookmarks()) {
				Hotspot tile = addRenderableWidget(new Hotspot(Component.literal(bookmark.title), s -> go(bookmark.url))
					.onSecondary(s -> Browser.toggleBookmark(bookmark.title, bookmark.url)));
				tile.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.browser.bookmark.tooltip", bookmark.url)));
				tiles.add(tile);
			}
			placeTiles();
		}
		if (typing || startPage() && (first || getFocused() == null)) {
			setFocused(address);
		} else if (view != null) {
			setFocused(view);
		}
	}

	private int tabWidth() {
		int room = panel()[2] - 4 - 18 - 42;
		int count = Browser.tabs().size();
		return Math.max(12, Math.min(130, room / count - 2));
	}

	private static Component tabName(Browser.Tab tab) {
		String title = tab.title();
		return title.isBlank() ? Component.translatable("orbit_cosmetic.browser.new_tab") : Component.literal(title);
	}

	private void select(int index) {
		Browser.select(index);
		setFocused(null);
		address = null;
		rebuildWidgets();
	}

	private void close(int index) {
		Browser.closeTab(index);
		select(Browser.selected());
	}

	private void newTab() {
		Browser.newTab();
		select(Browser.selected());
	}

	private void go(String to) {
		setFocused(null);
		Browser.go(to);
		rebuildWidgets();
	}

	private void typeAddress() {
		setFocused(address);
		address.setCursorPosition(address.getValue().length());
		address.setHighlightPos(0);
	}

	@Override
	public void tick() {
		if (!shown.equals(state())) {
			rebuildWidgets();
		}
		Browser.Tab tab = Browser.tab();
		if (!address.isFocused() && !address.getValue().equals(tab.address())) {
			address.setValue(tab.address());
			address.setCursorPosition(0);
			address.setHighlightPos(0);
		}
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] p = panel();
		int[] area = area();
		Browser.Tab tab = Browser.tab();
		WebPage page = tab.page;
		Theme.panel(graphics, p[0], p[1], p[2], p[3]);
		graphics.fill(p[0] + 1, p[1] + 19, p[0] + p[2] - 1, p[1] + TOP, Theme.PANEL_2);
		graphics.fill(p[0] + 1, p[1] + TOP - 1, p[0] + p[2] - 1, p[1] + TOP, Theme.BORDER);
		drawTabs(graphics, mouseX, mouseY);

		int boxX = address.getX() - 16;
		int boxRight = address.getX() + address.getWidth() + 4;
		graphics.fill(boxX, p[1] + 22, boxRight, p[1] + 38, Theme.PANEL);
		graphics.outline(boxX, p[1] + 22, boxRight - boxX, 16, address.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
		// An open lock where others on the network can read along.
		boolean open = page != null && tab.address().startsWith("http://");
		Theme.icon(graphics, startPage() ? "search" : open ? "lock_open" : "web", boxX + 4, p[1] + 25, open ? Theme.YELLOW : Theme.FAINT);

		back.active = page != null && page.canGoBack();
		forward.active = page != null && page.canGoForward();
		if (page != null && page.error() != null) {
			message(graphics, area, Component.translatable("orbit_cosmetic.browser.page_failed", WebAddress.site(tab.address()), page.error()), Theme.YELLOW);
		} else if (tab.waiting != null) {
			boolean failed = Chromium.hasFailed();
			float downloading = Chromium.downloading();
			int y = message(graphics, area, Component.translatable(failed ? "orbit_cosmetic.browser.failed" : downloading >= 0 ? "orbit_cosmetic.browser.downloading"
				: "orbit_cosmetic.browser.starting"), failed ? Theme.YELLOW : Theme.MUTED);
			if (!failed) {
				int w = Math.min(200, area[2] - 20);
				Theme.progressBar(graphics, area[0] + (area[2] - w) / 2, y + 4, w, 8, downloading);
			}
		} else if (startPage()) {
			drawStartPage(graphics, area, mouseX, mouseY);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		if (page != null && page.isLoading()) {
			// A line running under the address bar.
			int stripe = area[2] / 4;
			int at = (int) (System.currentTimeMillis() / 4 % (area[2] + stripe)) - stripe;
			graphics.fill(area[0] + Math.max(0, at), area[1] - 1, area[0] + Math.min(area[2], at + stripe), area[1], Theme.RED);
		}
	}

	private int message(OrbitGraphics graphics, int[] area, Component text, int color) {
		int y = area[1] + area[3] / 2 - 14;
		for (var line : font.split(text, Math.min(300, area[2] - 16))) {
			graphics.centeredText(font, line, area[0] + area[2] / 2, y, color);
			y += 10;
		}
		return y;
	}

	private void drawTabs(OrbitGraphics graphics, int mouseX, int mouseY) {
		int[] p = panel();
		int tabWidth = tabWidth();
		List<Browser.Tab> tabs = Browser.tabs();
		for (int i = 0; i < Math.min(tabs.size(), tabSpots.size()); i++) {
			int x = p[0] + 4 + i * (tabWidth + 2);
			int y = p[1] + 4;
			boolean selected = i == Browser.selected();
			boolean hot = Theme.inside(mouseX, mouseY, x, y, tabWidth, 15);
			graphics.fill(x, y, x + tabWidth, y + 15, selected ? Theme.PANEL_2 : hot ? Theme.PANEL_HOVER : Theme.PANEL);
			if (selected) {
				graphics.fill(x, y, x + 2, y + 15, Theme.RED);
			}
			boolean closes = tabWidth >= 40;
			graphics.text(font, Theme.clip(font, tabName(tabs.get(i)), tabWidth - (closes ? 21 : 6)), x + 6, y + 4, selected ? Theme.TEXT : Theme.MUTED, false);
			if (closes) {
				Theme.icon(graphics, "close", x + tabWidth - 11, y + 3, Theme.inside(mouseX, mouseY, x + tabWidth - 13, y, 13, 15) ? Theme.TEXT : Theme.FAINT);
			}
			tabSpots.get(i).drawFocus(graphics);
			if (i < closeSpots.size()) {
				closeSpots.get(i).drawFocus(graphics);
			}
		}
	}

	private int columns() {
		return Math.max(1, Math.min(4, (Math.min(area()[2], 620) - 16) / 130));
	}

	private void placeTiles() {
		int[] area = area();
		int columns = columns();
		int grid = Math.min(area[2], 620) - 16;
		int w = (grid - (columns - 1) * 4) / columns;
		int rows = (tiles.size() + columns - 1) / columns;
		scroll = Math.max(0, Math.min(scroll, rows * (TILE_H + 4) + 12 - area[3]));
		int left = area[0] + (area[2] - grid) / 2;
		for (int i = 0; i < tiles.size(); i++) {
			tiles.get(i).place(left + i % columns * (w + 4), area[1] + 8 + i / columns * (TILE_H + 4) - (int) Math.round(scroll), w, TILE_H, area[1], area[1] + area[3]);
		}
	}

	private void drawStartPage(OrbitGraphics graphics, int[] area, int mouseX, int mouseY) {
		List<Bookmark> bookmarks = Browser.bookmarks();
		if (bookmarks.isEmpty()) {
			message(graphics, area, Component.translatable("orbit_cosmetic.browser.no_bookmarks"), Theme.MUTED);
			return;
		}
		placeTiles();
		graphics.enableScissor(area[0], area[1], area[0] + area[2], area[1] + area[3]);
		for (int i = 0; i < Math.min(bookmarks.size(), tiles.size()); i++) {
			Hotspot tile = tiles.get(i);
			Bookmark bookmark = bookmarks.get(i);
			int x = tile.getX();
			int y = tile.getY();
			boolean hot = tile.isMouseOver(mouseX, mouseY);
			Theme.panel(graphics, x, y, tile.getWidth(), TILE_H, hot ? Theme.PANEL_HOVER : Theme.PANEL_2);
			Theme.icon(graphics, "web", x + 8, y + 10, hot ? Theme.TEXT : Theme.MUTED);
			graphics.text(font, Theme.clip(font, Component.literal(bookmark.title), tile.getWidth() - 30), x + 24, y + 5, Theme.TEXT, false);
			graphics.text(font, Theme.clip(font, Component.literal(WebAddress.site(bookmark.url)), tile.getWidth() - 30), x + 24, y + 16, Theme.FAINT, false);
			tile.drawFocus(graphics);
		}
		graphics.disableScissor();
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean keyPressed(OrbitKey event) {
		var browserKey = OrbitKeys.browserKey();
		keyAlone = browserKey != null && event.matches(browserKey);
		boolean toPage = view != null && getFocused() == view;
		if (event.key() == InputConstants.KEY_ESCAPE && view != null && view.page.isFullscreen()) {
			// Leaves the video's full size first, as in any browser.
			view.page.keyPressed(event);
			return true;
		}
		if (address.isFocused() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) && !address.getValue().isBlank()) {
			go(WebAddress.of(address.getValue(), orbit().config().searchEngine));
			return true;
		}
		// (With Alt as well it is AltGr, which types characters.)
		if (event.hasControlDownWithQuirk() && !event.hasAltDown()) {
			if (event.isLetter('t')) {
				newTab();
				return true;
			} else if (event.isLetter('w')) {
				close(Browser.selected());
				return true;
			} else if (event.isLetter('l')) {
				typeAddress();
				return true;
			} else if (event.key() == InputConstants.KEY_TAB) {
				select(Browser.selected() + (event.hasShiftDown() ? -1 : 1));
				return true;
			} else if (Browser.tab().page != null) {
				WebPage page = Browser.tab().page;
				if (event.isLetter('r')) {
					page.reload();
					return true;
				} else if (event.key() == InputConstants.KEY_EQUALS || event.key() == InputConstants.KEY_ADD) {
					page.zoom(1);
					return true;
				} else if (event.key() == InputConstants.KEY_MINUS) {
					page.zoom(-1);
					return true;
				} else if (event.key() == InputConstants.KEY_0) {
					page.zoom(0);
					return true;
				}
			}
		}
		if (event.key() == InputConstants.KEY_F5 && Browser.tab().page != null) {
			Browser.tab().page.reload();
			return true;
		}
		if (event.hasAltDown() && !event.hasControlDown() && Browser.tab().page != null && (event.key() == InputConstants.KEY_LEFT || event.key() == InputConstants.KEY_RIGHT)) {
			if (event.key() == InputConstants.KEY_LEFT) {
				Browser.tab().page.back();
			} else {
				Browser.tab().page.forward();
			}
			return true;
		}
		if (toPage && event.key() != InputConstants.KEY_ESCAPE) {
			view.page.keyPressed(event);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(OrbitKey event) {
		if (keyAlone && OrbitKeys.browserKey() != null && event.matches(OrbitKeys.browserKey())) {
			onClose();
			return true;
		}
		if (view != null && getFocused() == view) {
			view.page.keyReleased(event);
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean charTyped(OrbitChar character) {
		keyAlone = false;
		if (view != null && getFocused() == view) {
			view.page.typed(character);
			return true;
		}
		return super.charTyped(character);
	}

	@Override
	public boolean mouseClicked(OrbitClick click, boolean doubleClick) {
		boolean wasTyping = address.isFocused();
		boolean used = super.mouseClicked(click, doubleClick);
		if (!wasTyping && address.isFocused() && !startPage()) {
			// The first click selects the whole address, to type another.
			typeAddress();
		}
		return used;
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		if (view != null) {
			view.page.mouseMoved(view.pageX(mouseX), view.pageY(mouseY));
		}
	}

	@Override
	public boolean mouseReleased(OrbitClick click) {
		if (view != null && view.pressed) {
			view.pressed = false;
			view.page.mouseReleased(click, view.pageX(click.x()), view.pageY(click.y()));
		}
		return super.mouseReleased(click);
	}

	@Override
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (view != null && view.isMouseOver(mouseX, mouseY)) {
			view.page.scrolled(view.pageX(mouseX), view.pageY(mouseY), scrollY);
			return true;
		}
		if (startPage()) {
			// (Kept in range as the tiles are placed.)
			smooth.by(-scrollY * (TILE_H + 4), Double.MAX_VALUE);
			return true;
		}
		return super.wheelScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void removed() {
		if (view != null) {
			view.setFocused(false);
		}
		super.removed();
	}

	/** The page on the screen: draws it, and takes the keyboard while it has the focus. */
	private static final class PageView extends OrbitWidget {
		private final WebPage page;
		private boolean pressed;

		PageView(WebPage page, int x, int y, int width, int height) {
			super(x, y, width, height, Component.translatable("orbit_cosmetic.browser.page"));
			this.page = page;
		}

		private double pixels() {
			return net.minecraft.client.Minecraft.getInstance().getWindow().getGuiScale();
		}

		int pageX(double x) {
			return (int) Math.floor((x - getX()) * pixels());
		}

		int pageY(double y) {
			return (int) Math.floor((y - getY()) * pixels());
		}

		@Override
		protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
			page.resize((int) Math.round(getWidth() * pixels()), (int) Math.round(getHeight() * pixels()));
			page.draw(graphics, getX(), getY(), getWidth(), getHeight(), 0, 1, 0, 1);
			if (isHovered()) {
				page.requestCursor(graphics);
			}
		}

		@Override
		public void setFocused(boolean focused) {
			if (focused != isFocused()) {
				page.setFocused(focused);
				//? if >=26.1 {
				// Since 26.1 Minecraft only hears typed characters while something on the screen asks for them.
				net.minecraft.client.Minecraft.getInstance().onTextInputFocusChange(this, focused);
				//?}
			}
			super.setFocused(focused);
		}

		@Override
		protected boolean acceptsButton(int button) {
			return true;
		}

		@Override
		public void onClick(OrbitClick click, boolean doubleClick) {
			pressed = true;
			page.mousePressed(click, pageX(click.x()), pageY(click.y()), doubleClick);
		}

		@Override
		public void playDownSound(SoundManager sounds) {
			// Pages are not buttons.
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}
}
