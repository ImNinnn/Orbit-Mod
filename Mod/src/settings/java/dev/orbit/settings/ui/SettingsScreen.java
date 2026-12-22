package dev.orbit.settings.ui;

import dev.orbit.settings.api.ModSettings;
import dev.orbit.settings.api.OrbitSettings;
import dev.orbit.settings.api.Page;
import dev.orbit.settings.api.Style;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.impl.MediaPlayer;
import dev.orbit.settings.impl.UiCompat;
import dev.orbit.settings.impl.UiPreferences;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * A mod's settings (see {@link OrbitSettings}), in its style: its categories in the sidebar, the rows of the one shown
 * on the right. The header names the mod; when other mods have settings here too, it opens a list of them to switch
 * to, the window growing or shrinking into theirs. A sub-page ({@link Page#page}) is a screen of its own, without the
 * sidebar; a section ({@link Page#section}) unfolds its rows between the others.
 */
public class SettingsScreen extends OrbitPanelScreen {
	private static final int HEADER = 22;
	private static final int ROW_GAP = 4;
	private static final int MOD_ROW = 16;
	/** How far a section's rows stand in from it. */
	private static final int INDENT = 10;
	/** How deep a search looks into sections and sub-pages (one could lead back to itself). */
	private static final int SEARCH_DEPTH = 4;
	/** How long the mouse rests on a setting before what shows it comes up. */
	private static final long SHOWCASE_NANOS = 250_000_000L;

	/** A row where it is drawn now, and what part of the page it may be seen in ({@code top} to {@code bottom}). */
	private record Placed(SettingRow row, int x, int y, int width, int height, int top, int bottom) {
		boolean seen() {
			return Math.min(bottom, y + height) > Math.max(top, y);
		}
	}

	private final ModSettings mod;
	/** A sub-page's own rows (null for the mod's categories). */
	private final @Nullable Consumer<Page> subPage;
	private final List<SettingRow> rows = new ArrayList<>();
	private double scroll;
	private final SmoothScroll smooth = smoothScroll(() -> scroll, v -> scroll = v);
	/** The rows fade in one after another, as the screen opens and each time another category shows. */
	private final Reveal reveal = new Reveal();
	private int contentHeight;
	private @Nullable SettingRow dragging;
	private @Nullable SettingRow listening;
	/** The row being typed into, its field, what hears each letter, and what gets the text in the end. */
	private @Nullable SettingRow editing;
	private @Nullable EditBox editor;
	private boolean editingLive;
	private @Nullable Consumer<String> editingDone;
	/** What part of the page the row being drawn may be seen in. */
	private int seenTop;
	private int seenBottom;
	private boolean modsOpen;
	/** Which sections are unfolded, and which were met before (those open at first then stay as the player left them). */
	private final Set<String> unfolded = new HashSet<>();
	private final Set<String> met = new HashSet<>();
	private final Map<String, ListRows.Memory> memories = new HashMap<>();
	private final Map<ModSettings.Category, FlatButton> categoryButtons = new HashMap<>();
	private @Nullable EditBox searchBox;
	private String query = "";
	/** The row under the mouse with something to show, and since when. */
	private @Nullable SettingRow shown;
	private long shownSince;

	/** The window (x, y, width, height) the next screen's grows out of, and when it was handed over. */
	private static int @Nullable [] handedWindow;
	private static long handedWindowAt;
	private int @Nullable [] windowFrom;
	private long windowFromAt;
	/** Puts the widgets where the window is now, while it moves. */
	private final List<Runnable> placing = new ArrayList<>();

	private int panelX;
	private int panelY;
	private int panelW;
	private int panelH;
	private int sideW;
	private int contentX;
	private int contentY;
	private int contentW;
	private int contentH;

	public SettingsScreen(ModSettings mod, @Nullable Screen parent) {
		this(mod, mod.name(), parent, null);
	}

	private SettingsScreen(ModSettings mod, Component title, @Nullable Screen parent, @Nullable Consumer<Page> subPage) {
		super(title, parent);
		this.mod = mod;
		this.subPage = subPage;
	}

	public ModSettings mod() {
		return mod;
	}

	public Font font() {
		return font;
	}

	@Override
	protected Style style() {
		return mod.style();
	}

	/** The sliders' colour: Orbit's are blue, other mods' in their accent. */
	int sliderColor() {
		return mod.style() == Style.ORBIT ? Theme.BLUE : Theme.accent();
	}

	/** The room the rows have, from top to bottom. */
	int pageHeight() {
		return contentH;
	}

	// ---------------------------------------------------------------- the window

	/** The next screen's window grows (or shrinks) out of this one's, in place. */
	private void handOverWindow() {
		fadeBackgroundIntoNext();
		nextInPlace();
		handedWindow = UiPreferences.get().menuAnimations() ? new int[] {panelX, panelY, panelW, panelH} : null;
		handedWindowAt = System.nanoTime();
	}

	@Override
	public void added() {
		super.added();
		long now = System.nanoTime();
		windowFrom = now - handedWindowAt < 250_000_000L ? handedWindow : null;
		windowFromAt = now;
		handedWindow = null;
	}

	/** Works out where the window and its parts are now: in its place, or on the way there from another's. */
	private void layOut() {
		int w = Math.min(width - 40, mod.windowWidth());
		int h = Math.min(height - 16, mod.windowHeight());
		int x = Math.max(30, (width - w) / 2);
		w = Math.min(w, width - x - 8);
		int y = (height - h) / 2;
		int[] from = windowFrom;
		if (from != null) {
			float t = Motion.at((System.nanoTime() - windowFromAt) / 1e9f);
			if (t >= 1) {
				windowFrom = null;
			} else {
				// (Its edges move, each to its place: the size then never trembles by a pixel against the position.)
				int right = Math.round(from[0] + from[2] + (x + w - from[0] - from[2]) * t);
				int bottom = Math.round(from[1] + from[3] + (y + h - from[1] - from[3]) * t);
				x = Math.round(from[0] + (x - from[0]) * t);
				y = Math.round(from[1] + (y - from[1]) * t);
				w = right - x;
				h = bottom - y;
			}
		}
		panelX = x;
		panelY = y;
		panelW = w;
		panelH = h;
		sideW = subPage != null ? 0 : Math.max(96, Math.min(130, panelW / 4));
		contentX = panelX + sideW + 8;
		contentY = panelY + HEADER + 6;
		contentW = panelW - sideW - 20;
		contentH = panelH - HEADER - 12;
	}

	@Override
	protected int contentTop() {
		return panelY;
	}

	@Override
	protected int[] contentSpan() {
		return new int[] {panelX, panelW};
	}

	/** Adds a widget that keeps its place in the window as it moves. */
	private <W extends AbstractWidget> W placed(W widget, Consumer<W> place) {
		place.accept(widget);
		placing.add(() -> place.accept(widget));
		return addRenderableWidget(widget);
	}

	@Override
	protected void init() {
		stopEditing(true);
		listening = null;
		placing.clear();
		layOut();
		FlatButton back = backButton(0, 0);
		Runnable placeBack = () -> back.setPosition(panelX - 22, panelY);
		placeBack.run();
		placing.add(placeBack);
		List<ModSettings.Link> links = mod.links();
		for (int i = 0; i < links.size(); i++) {
			ModSettings.Link link = links.get(i);
			int fromRight = 22 + i * 20;
			placed(FlatButton.icon(0, 0, 16, "web", link.label(), FlatButton.Style.GHOST,
				//? if >=1.20.2 {
				b -> net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(this, java.net.URI.create(link.url()), true)).picture(link.icon()),
				//?} else {
				/*b -> net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(link.url(), this, true)).picture(link.icon()),
				*///?}
				button -> button.setPosition(panelX + panelW - fromRight, panelY + 3));
		}
		searchBox = null;
		categoryButtons.clear();
		if (subPage == null) {
			ModSettings.Category shown = mod.shownCategory();
			int down = HEADER + 4;
			for (ModSettings.Category entry : mod.categories()) {
				int at = down;
				FlatButton button = placed(new FlatButton(0, 0, sideW - 8, 16, entry.label(), null, FlatButton.Style.GHOST, b -> {
					if (mod.shownCategory() != entry || !query.isBlank()) {
						reveal.restart();
					}
					query = "";
					mod.show(entry);
					scroll = 0;
					rebuildWidgets();
				}).alignLeft(), placedButton -> {
					placedButton.setPosition(panelX + 4, panelY + at);
					placedButton.setWidth(sideW - 8);
				});
				button.setSelected(entry == shown && query.isBlank());
				categoryButtons.put(entry, button);
				down += 17;
			}
			if (mod.isSearchable()) {
				EditBox box = new EditBox(font, 0, 0, 60, 10, Component.translatable("orbit_settings_api.search"));
				box.setBordered(false);
				box.setMaxLength(64);
				box.setTextColor(Theme.TEXT);
				box.setValue(query);
				box.setResponder(this::search);
				searchBox = placed(box, field -> {
					int[] place = searchPlace();
					field.setX(place[0] + 16);
					field.setY(place[1] + 4);
					field.setWidth(place[2] - 20);
				});
			}
		}
		buildRows();
	}

	/** The search field in the header, left of the links: x, y, width (16 high). */
	private int[] searchPlace() {
		int right = panelX + panelW - 6 - mod.links().size() * 20;
		int w = Math.max(60, Math.min(120, right - contentX - 70));
		return new int[] {right - w, panelY + 3, w};
	}

	private void search(String typed) {
		if (!typed.equals(query)) {
			boolean was = query.isBlank();
			query = typed;
			// Results come from every category: none is the open one then.
			categoryButtons.forEach((category, button) -> button.setSelected(category == mod.shownCategory() && typed.isBlank()));
			if (!typed.isBlank() || !was) {
				stopEditing(true);
				listening = null;
				scroll = 0;
				buildRows();
			}
		}
	}

	private void buildRows() {
		rows.clear();
		if (subPage != null) {
			Page page = new Page(mod, this, title.getString());
			subPage.accept(page);
			rows.addAll(page.rows());
		} else if (!query.isBlank()) {
			for (ModSettings.Category category : mod.categories()) {
				Page page = new Page(mod, this, category.id());
				category.build().accept(page);
				find(page.rows(), category.label().getString(), 0);
			}
		} else {
			ModSettings.Category shown = mod.shownCategory();
			if (shown != null) {
				Page page = new Page(mod, this, shown.id());
				shown.build().accept(page);
				rows.addAll(page.rows());
			}
		}
		place();
	}

	/**
	 * Adds what the search finds among these rows, under a heading that says where it is; then what it finds in their
	 * sections and sub-pages. One found by its own name is shown itself, to open.
	 */
	private void find(List<SettingRow> among, String where, int depth) {
		List<SettingRow> found = new ArrayList<>();
		List<Runnable> deeper = new ArrayList<>();
		for (SettingRow row : among) {
			if (row instanceof SettingRow.Heading || row instanceof MediaRow) {
				continue;
			}
			if (ListRows.matches(row.searchText(), query)) {
				found.add(row);
			} else if (depth < SEARCH_DEPTH && row instanceof SettingRow.Section section) {
				deeper.add(() -> find(section.rows(), where + " / " + section.title.getString(), depth + 1));
			} else if (depth < SEARCH_DEPTH && row instanceof SettingRow.SubPage sub) {
				deeper.add(() -> {
					Page page = new Page(mod, this, sub.title.getString());
					sub.build().accept(page);
					find(page.rows(), where + " / " + sub.title.getString(), depth + 1);
				});
			}
		}
		if (!found.isEmpty()) {
			rows.add(new SettingRow.Heading(Component.literal(where)));
			rows.addAll(found);
		}
		deeper.forEach(Runnable::run);
	}

	/** Where every row is now, in order, and how high they are together. */
	private List<Placed> place() {
		List<Placed> placed = new ArrayList<>();
		int from = contentY - (int) scroll;
		contentHeight = place(rows, contentX, from, contentW, contentY, contentY + contentH, placed) - from;
		return placed;
	}

	private int place(List<SettingRow> among, int x, int y, int width, int top, int bottom, List<Placed> placed) {
		for (SettingRow row : among) {
			int height = row.height(this, width);
			placed.add(new Placed(row, x, y, width, height, top, bottom));
			y += height + ROW_GAP;
			if (row instanceof SettingRow.Section section) {
				if (section.openAtFirst && met.add(section.key)) {
					unfolded.add(section.key);
				}
				if (section.isOpen() != unfolded.contains(section.key)) {
					section.open(!section.isOpen());
				}
				double shown = section.unfolded();
				if (shown > 0) {
					List<Placed> inside = new ArrayList<>();
					int whole = place(section.rows(), x + INDENT, y, width - INDENT, Math.max(top, y), bottom, inside) - y;
					// As it unfolds, only so much of it shows.
					int end = y + (int) Math.round(whole * shown);
					for (Placed each : inside) {
						placed.add(shown >= 1 ? each : new Placed(each.row, each.x, each.y, each.width, each.height, each.top, Math.min(each.bottom, end)));
					}
					y = end;
				}
			}
		}
		return y;
	}

	/** The row at a point, where it can be seen. */
	private @Nullable Placed rowAt(double mouseX, double mouseY) {
		if (Theme.inside(mouseX, mouseY, contentX, contentY, contentW, contentH)) {
			for (Placed each : place()) {
				if (Theme.inside(mouseX, mouseY, each.x, each.y, each.width, each.height) && mouseY >= each.top && mouseY < each.bottom) {
					return each;
				}
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- what rows ask of the screen

	/** A setting changed: the mod saves. */
	public void changed() {
		mod.save();
	}

	/** Listens for a key for this row (null: stops). */
	public void listen(@Nullable SettingRow row) {
		stopEditing(true);
		listening = row;
	}

	public boolean listening(SettingRow row) {
		return listening == row;
	}

	/** Folds a section open or shut. */
	void unfold(SettingRow.Section section, boolean open) {
		stopEditing(true);
		listening = null;
		met.add(section.key);
		if (open) {
			unfolded.add(section.key);
		} else {
			unfolded.remove(section.key);
		}
	}

	/** What a list remembers while this screen is open. */
	ListRows.Memory memory(String key) {
		return memories.computeIfAbsent(key, k -> new ListRows.Memory());
	}

	/**
	 * Starts typing into a field of a row's.
	 *
	 * @param live told of every change (a search), or null
	 * @param done given the text once typing ends, unless it was cancelled, or null
	 */
	void edit(SettingRow row, Component name, String text, @Nullable Consumer<String> live, @Nullable Consumer<String> done) {
		stopEditing(true);
		listening = null;
		editing = row;
		editingLive = live != null;
		editingDone = done;
		editor = new EditBox(font, 0, 0, 114, 10, name);
		editor.setBordered(false);
		editor.setMaxLength(256);
		editor.setTextColor(Theme.TEXT);
		editor.setValue(text);
		if (live != null) {
			editor.setResponder(live);
		}
		addRenderableWidget(editor);
		setFocused(editor);
		// Its place comes from the row as it draws (before the widgets), but it takes keys at once.
		Widgets.setVisible(editor, true);
	}

	boolean editing(SettingRow row) {
		return editing == row;
	}

	/** Where the field goes this frame (the row draws before the widgets, so the field shows over it). */
	void placeEditor(int x, int y, int width) {
		if (editor != null) {
			editor.setX(x);
			editor.setY(y);
			editor.setWidth(width);
			Widgets.setVisible(editor, y >= seenTop && y + 10 <= seenBottom);
		}
	}

	/** Ends typing, keeping what was typed or not. */
	private void stopEditing(boolean keep) {
		EditBox field = editor;
		Consumer<String> done = editingDone;
		editing = null;
		editor = null;
		editingDone = null;
		if (field != null) {
			removeWidget(field);
			if (keep && done != null) {
				done.accept(field.getValue());
			}
		}
	}

	/** Opens the colour picker for a colour setting, in this screen's style. */
	void pickColor(Component title, int color, IntConsumer picked) {
		stopEditing(true);
		UiCompat.setScreen(new ColorPickScreen(title, mod.style(), color, picked, this));
	}

	/** Opens a sub-page's settings. */
	void openSubPage(Component title, Consumer<Page> build) {
		stopEditing(true);
		UiCompat.setScreen(new SettingsScreen(mod, title, this, build));
	}

	// ---------------------------------------------------------------- input

	@Override
	public void onClose() {
		stopEditing(true);
		changed();
		super.onClose();
	}

	@Override
	public boolean keyPressed(OrbitKey key) {
		if (listening != null) {
			return listening.keyPressed(this, key);
		}
		int code = key.key();
		if (searchBox != null && key.isLetter('f') && key.hasControlDownWithQuirk()) {
			stopEditing(true);
			setFocused(searchBox);
			return true;
		}
		if (code == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE && editing == null && !modsOpen && searchBox != null && !query.isEmpty()) {
			// First the search ends, then the screen.
			searchBox.setValue("");
			return true;
		}
		if (editing != null && (code == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || code == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER || code == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE)) {
			boolean cancelled = code == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE;
			if (cancelled && editingLive && editor != null) {
				// A list's search: it shows everything again.
				editor.setValue("");
			}
			stopEditing(!cancelled);
			return true;
		}
		if (modsOpen && code == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
			modsOpen = false;
			return true;
		}
		return super.keyPressed(key);
	}

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (modsOpen) {
			// The list of mods takes the click (outside it, the click only closes it).
			List<ModSettings> mods = OrbitSettings.mods();
			int[] list = modList(mods.size());
			modsOpen = false;
			if (Theme.inside(mx, my, list[0], list[1], list[2], list[3])) {
				ModSettings picked = mods.get(Math.min(mods.size() - 1, (int) (my - list[1] - 2) / MOD_ROW));
				if (picked != mod) {
					// Its background (another colour, a grid or Minecraft's own) fades in over this one's, and the
					// window goes to its size.
					handOverWindow();
					UiCompat.setScreen(picked.screen(parent));
				}
			}
			return true;
		}
		if (subPage == null && OrbitSettings.mods().size() > 1 && Theme.inside(mx, my, panelX + 1, panelY + 1, sideW - 2, HEADER - 1)) {
			stopEditing(true);
			listening = null;
			modsOpen = true;
			return true;
		}
		if (editor != null && !Theme.inside(mx, my, editor.getX() - 5, editor.getY() - 4, editor.getWidth() + 8, 16)) {
			stopEditing(true);
		}
		if (listening != null) {
			// A click anywhere else stops listening.
			listening = null;
		}
		if (searchBox != null) {
			int[] place = searchPlace();
			if (Theme.inside(mx, my, place[0], place[1], place[2], 16)) {
				if (!searchBox.isMouseOver(mx, my)) {
					// Beside the text, on its icon or edge.
					setFocused(searchBox);
					return true;
				}
			} else if (getFocused() == searchBox) {
				setFocused(null);
			}
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		Placed at = rowAt(mx, my);
		if (at == null) {
			return false;
		}
		if (at.row.clickReset(mx, my, at.x, at.y, at.width, at.height)) {
			// Its reset button: the default is back.
			dragging = null;
			changed();
			return true;
		}
		at.row.click(this, mx, my, at.x, at.y, at.width, at.height);
		dragging = at.row.draggable() ? at.row : null;
		return true;
	}

	@Override
	public boolean mouseDragged(OrbitClick event, double dx, double dy) {
		if (dragging != null) {
			for (Placed each : place()) {
				if (each.row == dragging) {
					dragging.drag(this, event.x(), event.y(), each.x, each.y, each.width, each.height);
					break;
				}
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(OrbitClick event) {
		if (dragging != null) {
			dragging.released();
			dragging = null;
		}
		return super.mouseReleased(event);
	}

	/** The wheel over a row's slider moves it a step; over a list, it scrolls it. */
	@Override
	protected boolean adjustByWheel(double mouseX, double mouseY, double amount) {
		Placed at = modsOpen ? null : rowAt(mouseX, mouseY);
		return at == null ? super.adjustByWheel(mouseX, mouseY, amount) : at.row.wheel(this, mouseX, mouseY, at.x, at.y, at.width, at.height, amount);
	}

	@Override
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (!modsOpen) {
			smooth.by(-scrollY * 24, contentHeight - contentH);
		}
		return true;
	}

	// ---------------------------------------------------------------- drawing

	/** The list of mods under the header: x, y, width, height. */
	private int[] modList(int count) {
		int w = Math.max(sideW, 140);
		return new int[] {panelX, panelY + HEADER, w, count * MOD_ROW + 4};
	}

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		if (windowFrom != null) {
			layOut();
			placing.forEach(Runnable::run);
		}
		super.drawBackground(graphics, mouseX, mouseY, partialTick);
		if (sideW > 0) {
			Theme.panel(graphics, panelX, panelY, sideW, panelH, Theme.PANEL);
		}
		Theme.panel(graphics, panelX + Math.max(0, sideW - 1), panelY, panelW - Math.max(0, sideW - 1), panelH, Theme.BACKGROUND);
		graphics.fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + HEADER, Theme.PANEL_2);
		graphics.fill(panelX + 1, panelY + HEADER, panelX + panelW - 1, panelY + HEADER + 1, Theme.BORDER);
		if (subPage != null) {
			graphics.text(font, Theme.clip(font, title, panelW - 16), panelX + 8, panelY + 7, Theme.TEXT, false);
			return;
		}
		// The mod's name; with other mods here too, it opens the list of them.
		boolean several = OrbitSettings.mods().size() > 1;
		boolean hot = several && (modsOpen || Theme.inside(mouseX, mouseY, panelX + 1, panelY + 1, sideW - 2, HEADER - 1));
		if (hot) {
			graphics.fill(panelX + 1, panelY + 1, panelX + sideW - 1, panelY + HEADER, Theme.PANEL_HOVER);
		}
		graphics.text(font, Theme.clip(font, mod.name(), sideW - (several ? 26 : 14)), panelX + 8, panelY + 7, Theme.TEXT, false);
		if (several) {
			Theme.icon(graphics, modsOpen ? "chevron_up" : "chevron_down", panelX + sideW - 15, panelY + 7, hot ? Theme.TEXT : Theme.MUTED);
		}
		int right = panelX + panelW - 6 - mod.links().size() * 20;
		if (searchBox != null) {
			int[] place = searchPlace();
			boolean typing = searchBox.isFocused();
			graphics.fill(place[0], place[1], place[0] + place[2], place[1] + 16, Theme.BACKGROUND);
			graphics.outline(place[0], place[1], place[2], 16, typing ? Theme.accent() : Theme.inside(mouseX, mouseY, place[0], place[1], place[2], 16) ? Theme.BORDER_LIGHT : Theme.BORDER);
			Theme.icon(graphics, "search", place[0] + 4, place[1] + 3, typing ? Theme.TEXT : Theme.MUTED);
			if (query.isEmpty() && !typing) {
				graphics.text(font, Theme.clip(font, searchBox.getMessage(), place[2] - 20), place[0] + 16, place[1] + 4, Theme.FAINT, false);
			}
			right = place[0];
		}
		ModSettings.Category shown = mod.shownCategory();
		if (shown != null) {
			Component heading = query.isBlank() ? shown.label() : Component.translatable("orbit_settings_api.search.results");
			graphics.text(font, Theme.clip(font, heading, right - contentX - 6), contentX, panelY + 7, Theme.MUTED, false);
		}
		Component footer = mod.footer();
		if (footer != null) {
			graphics.text(font, Theme.clip(font, footer, sideW - 12), panelX + 8, panelY + panelH - 12, Theme.FAINT, false);
		}
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		if (editor != null) {
			Widgets.setVisible(editor, false);
		}
		// The rows first: a text setting's field is a widget, drawn over its row.
		int seenX = modsOpen ? -1 : mouseX;
		int seenY = modsOpen || !Theme.inside(mouseX, mouseY, contentX, contentY, contentW, contentH) ? -1 : mouseY;
		List<Placed> placed = place();
		double most = Math.max(0, contentHeight - contentH);
		if (scroll > most) {
			// There is less to see than there was (a section folded shut, a search).
			scroll = most;
			placed = place();
		}
		SettingRow pointed = null;
		graphics.enableScissor(contentX, contentY, contentX + contentW, contentY + contentH);
		reveal.begin();
		for (Placed each : placed) {
			if (!each.seen()) {
				continue;
			}
			seenTop = each.top;
			seenBottom = each.bottom;
			boolean cut = each.y < each.top || each.y + each.height > each.bottom;
			boolean under = seenY >= each.top && seenY < each.bottom;
			if (cut) {
				graphics.enableScissor(each.x, each.top, each.x + each.width, each.bottom);
			}
			float was = reveal.item();
			try {
				each.row.draw(this, graphics, each.x, each.y, each.width, each.height, under ? seenX : -1, under ? seenY : -1);
			} finally {
				reveal.done(was);
				if (cut) {
					graphics.disableScissor();
				}
			}
			if (under && dragging == null && each.row.showcase() != null && each.row.overTexts(seenX, seenY, each.x, each.y, each.width, each.height)) {
				pointed = each.row;
			}
		}
		graphics.disableScissor();
		if (rows.isEmpty() && !query.isBlank()) {
			graphics.centeredText(font, Component.translatable("orbit_settings_api.search.none"), contentX + contentW / 2, contentY + Math.min(40, contentH / 2), Theme.FAINT);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		if (modsOpen) {
			drawMods(graphics, mouseX, mouseY);
		}
		drawShowcase(graphics, pointed, mouseX, mouseY);
		MediaPlayer.sweep();
	}

	/** What the setting under the mouse does, by the mouse, once it rests there. */
	private void drawShowcase(OrbitGraphics graphics, @Nullable SettingRow pointed, int mouseX, int mouseY) {
		if (pointed != shown) {
			shown = pointed;
			shownSince = System.nanoTime();
		}
		if (pointed == null || pointed.showcase() == null) {
			return;
		}
		if (System.nanoTime() - shownSince < SHOWCASE_NANOS) {
			MediaRow.prepare(pointed.showcase());
		} else {
			MediaRow.card(graphics, font, pointed.showcase(), mouseX, mouseY, width, height);
		}
	}

	@Override
	public void removed() {
		super.removed();
		MediaPlayer.closeAll();
	}

	/** The list of mods with settings here, each with a dot in its accent colour. */
	private void drawMods(OrbitGraphics graphics, int mouseX, int mouseY) {
		List<ModSettings> mods = OrbitSettings.mods();
		int[] list = modList(mods.size());
		graphics.layer();
		Theme.panel(graphics, list[0], list[1], list[2], list[3], Theme.PANEL_2);
		for (int i = 0; i < mods.size(); i++) {
			ModSettings each = mods.get(i);
			int ry = list[1] + 2 + i * MOD_ROW;
			boolean hot = Theme.inside(mouseX, mouseY, list[0] + 2, ry, list[2] - 4, MOD_ROW);
			if (hot || each == mod) {
				graphics.fill(list[0] + 2, ry, list[0] + list[2] - 2, ry + MOD_ROW, hot ? Theme.PANEL_HOVER : Theme.PANEL);
			}
			graphics.fill(list[0] + 7, ry + 5, list[0] + 13, ry + 11, each.style().accent());
			graphics.text(font, Theme.clip(font, each.name(), list[2] - 26), list[0] + 18, ry + 4, each == mod ? Theme.TEXT : Theme.MUTED, false);
		}
	}
}
