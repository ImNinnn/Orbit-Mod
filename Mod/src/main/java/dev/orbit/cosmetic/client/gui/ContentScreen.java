package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.content.ContentIcons;
import dev.orbit.cosmetic.client.content.ContentManager;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.input.OrbitClick;
import dev.orbit.cosmetic.client.relaunch.Relaunch;
import dev.orbit.cosmetic.common.content.ContentFilter;
import dev.orbit.cosmetic.common.content.ContentKind;
import dev.orbit.cosmetic.common.content.ContentQuery;
import dev.orbit.cosmetic.common.content.ContentProject;
import dev.orbit.cosmetic.common.content.ContentSource;
import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Content menu: mods, resource packs, shaders and datapacks. "Installed" lists what the game has (each turned on
 * or off as launchers do, updated, removed, and mods hidden from the lists others see); "Browse" searches Modrinth,
 * CurseForge and Gravity Studios and installs for this Minecraft version and loader, with what a mod needs. Mods load
 * when Minecraft starts: after a change the menu offers to restart it.
 */
public final class ContentScreen extends OrbitScreen {
	private static final int HEADER = 24;
	private static final int PAD = 8;
	private static final int SIDEBAR = 120;
	private static final int ROW = 34;
	private static final int PAGE = 20;
	private static final List<String> SOURCES = List.of("modrinth", "curseforge", "gravity");

	/** Kept while the game runs: the tab, the kind, the source and the search. */
	private static boolean browsing;
	private static ContentKind kind = ContentKind.MOD;
	private static String sourceId = "modrinth";
	private static String query = "";
	/** The Installed tab's search and filters (kept while the game runs). */
	private static String installedQuery = "";
	private static boolean onlyUpdates;
	private static boolean onlyDisabled;
	private static @Nullable String installedCategory;
	/** Each kind's filters (this game's version and loader at first), and whether the filter panel shows. */
	private static final Map<ContentKind, ContentFilter> FILTERS = new java.util.EnumMap<>(ContentKind.class);
	private static boolean filtersOpen;
	private static final int FILTERS_WIDTH = 150;

	private final ContentManager content = ContentManager.get();
	private List<ContentManager.Installed> installedList = List.of();
	private final List<ContentProject> results = new ArrayList<>();
	private int total;
	private boolean loading;
	private @Nullable String status;
	private boolean statusFailed;
	private @Nullable ContentFilterPanel filterPanel;
	/** Projects being installed, and installed during this visit, by source/ID. */
	private final Set<String> installing = new HashSet<>();
	private Set<String> installedProjects = Set.of();
	/** The row whose remove button was pressed once (pressed again: removed). */
	private @Nullable String armedRemove;
	private @Nullable EditBox searchBox;
	private double scroll;
	/** The rows fade in one after another, as the screen opens and each time another list shows. */
	private final dev.orbit.cosmetic.client.gui.ui.Reveal reveal = new dev.orbit.cosmetic.client.gui.ui.Reveal();

	/** The list glides as it scrolls. */
	private final dev.orbit.cosmetic.client.gui.ui.SmoothScroll smooth = smoothScroll(() -> scroll, v -> scroll = v);
	private int contentHeight;
	private int searchGeneration;
	private final List<Hit> hits = new ArrayList<>();
	private final Map<String, Long> lastRefresh = new HashMap<>();

	/** A clickable area drawn this frame. */
	private record Hit(int x, int y, int w, int h, Runnable action, @Nullable Component tooltip) {
		boolean contains(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	public ContentScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.content.title"), parent);
	}

	public static void open(@Nullable Screen parent) {
		Compat.setScreen(new ContentScreen(parent));
	}

	private int px() {
		return panel()[0];
	}

	private int py() {
		return panel()[1];
	}

	private int pw() {
		return panel()[2];
	}

	private int ph() {
		return panel()[3];
	}

	private int listX() {
		return px() + SIDEBAR + PAD;
	}

	private int listTop() {
		return py() + HEADER + 46;
	}

	private int listBottom() {
		return py() + ph() - PAD - (status != null ? 18 : 0);
	}

	/** The right edge of the list (the filter panel, when open, is right of it). */
	private int listRight() {
		return px() + pw() - PAD - (browsing && filtersOpen && !filtersOverList() ? FILTERS_WIDTH + 6 : 0);
	}

	/** On narrow windows the filter panel covers the right of the list instead of narrowing it. */
	private boolean filtersOverList() {
		return px() + pw() - PAD - listX() - FILTERS_WIDTH - 6 < 300;
	}

	private int filtersX() {
		return px() + pw() - PAD - FILTERS_WIDTH;
	}

	private static ContentFilter filter() {
		return FILTERS.computeIfAbsent(kind, each -> {
			ContentQuery game = ContentManager.game();
			return new ContentFilter(game.minecraft(), game.loaderFor(each));
		});
	}

	/** What happened last, in a bar under the list (white on dark, red when it failed). */
	static void statusBar(OrbitGraphics graphics, net.minecraft.client.gui.Font font, String text, boolean failed, int x, int y, int width) {
		Theme.panel(graphics, x, y, width, 15, Theme.PANEL_2);
		Theme.icon(graphics, failed ? "close" : "check", x + 4, y + 3, failed ? Theme.RED : Theme.GREEN);
		graphics.text(font, Component.literal(font.plainSubstrByWidth(text, width - 20)), x + 16, y + 4, failed ? 0xFFFF8A8A : Theme.TEXT, false);
	}

	private void status(String text, boolean failed) {
		status = text;
		statusFailed = failed;
	}

	@Override
	protected void init() {
		backButton(px() - 22, py());
		int right = px() + pw() - PAD;
		addRenderableWidget(FlatButton.icon(right - 18, py() + 3, 18, "folder", Component.translatable("orbit_cosmetic.content.open_folder"), FlatButton.Style.SECONDARY,
			b -> {
				try {
					java.nio.file.Files.createDirectories(content.installed().folder(kind));
				} catch (java.io.IOException ignored) {
					// opened anyway
				}
				Compat.openPath(content.installed().folder(kind));
			}));
		if (content.restartNeeded()) {
			Component label = Component.translatable(Relaunch.available() ? "orbit_cosmetic.content.restart" : "orbit_cosmetic.content.quit");
			int width = font.width(label) + 28;
			addRenderableWidget(new FlatButton(right - 24 - width, py() + 3, width, 18, label, "update", FlatButton.Style.PRIMARY, b -> {
				if (!Relaunch.restart()) {
					Minecraft.getInstance().stop();
				}
			}));
			// With Hotwire, the mods changed can go into the running game instead.
			if (dev.orbit.cosmetic.client.content.HotwireBridge.ready() && !content.liveChanges().isEmpty()) {
				Component apply = Component.translatable("orbit_cosmetic.content.apply_now");
				int applyWidth = font.width(apply) + 28;
				addRenderableWidget(new FlatButton(right - 28 - width - applyWidth, py() + 3, applyWidth, 18, apply, "check", FlatButton.Style.SECONDARY,
					b -> Compat.setScreen(new HotwireScreen(this)))).setTooltip(net.minecraft.client.gui.components.Tooltip.create(
						Component.translatable("orbit_cosmetic.content.apply_now.tooltip")));
			}
		}
		// The kinds, down the side.
		int y = py() + HEADER + 6;
		for (ContentKind each : ContentKind.values()) {
			FlatButton button = addRenderableWidget(new FlatButton(px() + PAD, y, SIDEBAR - PAD * 2, 18, Component.translatable("orbit_cosmetic.content.kind." + each.id()), null,
				FlatButton.Style.GHOST, b -> {
					kind = each;
					reset();
				}).alignLeft());
			button.setSelected(each == kind);
			y += 20;
		}
		// Installed / Browse.
		int tabY = py() + HEADER + 4;
		FlatButton installedTab = addRenderableWidget(new FlatButton(listX(), tabY, 70, 16, Component.translatable("orbit_cosmetic.content.installed"), null,
			FlatButton.Style.GHOST, b -> {
				browsing = false;
				reset();
			}));
		installedTab.setSelected(!browsing);
		FlatButton browseTab = addRenderableWidget(new FlatButton(listX() + 74, tabY, 70, 16, Component.translatable("orbit_cosmetic.content.browse"), null,
			FlatButton.Style.GHOST, b -> {
				browsing = true;
				reset();
			}));
		browseTab.setSelected(browsing);
		if (browsing) {
			int sx = listX();
			for (String source : SOURCES) {
				Component label = Component.translatable("orbit_cosmetic.content.source." + source);
				int width = font.width(label) + 12;
				FlatButton button = addRenderableWidget(new FlatButton(sx, tabY + 22, width, 16, label, null, FlatButton.Style.GHOST, b -> {
					if (!sourceId.equals(source)) {
						// Categories are each source's own.
						FILTERS.values().forEach(filter -> filter.categories.clear());
					}
					sourceId = source;
					reset();
				}));
				button.setSelected(source.equals(sourceId));
				sx += width + 4;
			}
			// The search box takes what the sources leave (beside the filter button).
			int searchX = Math.max(sx + 22 + 14, right - 140);
			searchBox = new EditBox(font, searchX, tabY + 26, Math.max(40, right - searchX - 14), 10, Component.translatable("orbit_cosmetic.menu.search"));
			searchBox.setBordered(false);
			searchBox.setHint(Component.translatable("orbit_cosmetic.menu.search").withStyle(ChatFormatting.DARK_GRAY));
			searchBox.setTextColor(Theme.TEXT);
			searchBox.setValue(query);
			searchBox.setResponder(text -> {
				if (!text.strip().equals(query)) {
					query = text.strip();
					search(true);
				}
			});
			addRenderableWidget(searchBox);
			FlatButton filters = addRenderableWidget(FlatButton.icon(searchBox.getX() - 12 - 22, tabY + 22, 18, "filter", Component.translatable("orbit_cosmetic.content.filters"),
				filtersOpen ? FlatButton.Style.PRIMARY : FlatButton.Style.SECONDARY, b -> {
					filtersOpen = !filtersOpen;
					rebuildWidgets();
				}));
			filters.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("orbit_cosmetic.content.filters")));
			if (filterPanel == null) {
				filterPanel = new ContentFilterPanel(font, () -> search(true));
			}
		} else {
			initInstalledFilters(right, tabY);
		}
		if (browsing && results.isEmpty() && !loading) {
			search(true);
		}
		if (!browsing) {
			// Config files appear once a mod has run: looked for again.
			dev.orbit.cosmetic.client.content.ModSettings.forgetFiles();
			installedList = content.list(kind);
			// What each file is, and updates: asked of the sources at most once a minute per kind.
			long now = System.currentTimeMillis();
			if (now - lastRefresh.getOrDefault(kind.id(), 0L) > 60_000) {
				lastRefresh.put(kind.id(), now);
				loading = true;
				content.refresh(kind, () -> {
					loading = false;
					installedList = content.list(kind);
				});
			}
		}
		installedProjects = content.installedProjects(kind);
	}

	/** The Installed tab's second row: updates, turned off, a category, and a search. */
	private void initInstalledFilters(int right, int tabY) {
		List<ContentManager.Installed> all = content.list(kind);
		int x = listX();
		long updates = all.stream().filter(item -> item.update() != null).count();
		long off = all.stream().filter(item -> !item.item().enabled()).count();
		for (int i = 0; i < 2; i++) {
			boolean updatesChip = i == 0;
			Component label = Component.translatable(updatesChip ? "orbit_cosmetic.content.filter.updates" : "orbit_cosmetic.content.filter.disabled", updatesChip ? updates : off);
			int width = font.width(label) + 12;
			addRenderableWidget(new FlatButton(x, tabY + 22, width, 16, label, null, FlatButton.Style.GHOST, b -> {
				if (updatesChip) {
					onlyUpdates = !onlyUpdates;
				} else {
					onlyDisabled = !onlyDisabled;
				}
				scroll = 0;
				reveal.restart();
				rebuildWidgets();
			})).setSelected(updatesChip ? onlyUpdates : onlyDisabled);
			x += width + 4;
		}
		// The categories the installed content has: one at a time, in turn.
		List<String> categories = installedCategories(all);
		if (installedCategory != null && !categories.contains(installedCategory)) {
			installedCategory = null;
		}
		if (!categories.isEmpty()) {
			Component label = Component.translatable("orbit_cosmetic.content.filter.category",
				installedCategory == null ? Component.translatable("orbit_cosmetic.content.filter.any").getString() : categoryName(installedCategory));
			int width = Math.min(font.width(label) + 22, 150);
			FlatButton category = addRenderableWidget(new FlatButton(x, tabY + 22, width, 16, label, null, FlatButton.Style.GHOST, b -> {
				int index = installedCategory == null ? -1 : categories.indexOf(installedCategory);
				installedCategory = index + 1 >= categories.size() ? null : categories.get(index + 1);
				scroll = 0;
				reveal.restart();
				rebuildWidgets();
			}));
			category.setSelected(installedCategory != null);
			category.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("orbit_cosmetic.content.filter.category.tooltip")));
			x += width + 4;
		}
		int searchX = Math.max(x + 14, right - 140);
		searchBox = new EditBox(font, searchX, tabY + 26, Math.max(40, right - searchX - 14), 10, Component.translatable("orbit_cosmetic.menu.search"));
		searchBox.setBordered(false);
		searchBox.setHint(Component.translatable("orbit_cosmetic.menu.search").withStyle(ChatFormatting.DARK_GRAY));
		searchBox.setTextColor(Theme.TEXT);
		searchBox.setValue(installedQuery);
		searchBox.setResponder(text -> {
			installedQuery = text.strip();
			scroll = 0;
			reveal.restart();
		});
		addRenderableWidget(searchBox);
	}

	private static List<String> installedCategories(List<ContentManager.Installed> all) {
		java.util.TreeSet<String> found = new java.util.TreeSet<>();
		for (ContentManager.Installed item : all) {
			if (item.entry().categories != null) {
				found.addAll(item.entry().categories);
			}
		}
		return new ArrayList<>(found);
	}

	/** "game-mechanics" as "Game mechanics" (CurseForge's names are shown as they are). */
	private static String categoryName(String category) {
		String spaced = category.replace('-', ' ').replace('_', ' ');
		return spaced.isEmpty() ? spaced : Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
	}

	/** The installed content the search and filters let through. */
	private List<ContentManager.Installed> shownInstalled() {
		String needle = installedQuery.toLowerCase(Locale.ROOT);
		List<ContentManager.Installed> out = new ArrayList<>();
		for (ContentManager.Installed item : installedList) {
			if (onlyUpdates && item.update() == null || onlyDisabled && item.item().enabled()) {
				continue;
			}
			if (installedCategory != null && (item.entry().categories == null || !item.entry().categories.contains(installedCategory))) {
				continue;
			}
			if (!needle.isEmpty() && !item.title().toLowerCase(Locale.ROOT).contains(needle) && !item.item().name().toLowerCase(Locale.ROOT).contains(needle)
				&& (item.entry().categories == null || item.entry().categories.stream().noneMatch(category -> category.toLowerCase(Locale.ROOT).contains(needle)))) {
				continue;
			}
			out.add(item);
		}
		return out;
	}

	/** Back to the top of a new list (another kind, tab or source). */
	private void reset() {
		results.clear();
		total = 0;
		scroll = 0;
		reveal.restart();
		status = null;
		armedRemove = null;
		rebuildWidgets();
	}

	private @Nullable ContentSource source() {
		return content.source(sourceId);
	}

	/** Why the chosen source has nothing: it is reached through Orbit Cloud, which is off or not accepted yet. */
	private Component needsCloud() {
		boolean off = !dev.orbit.cosmetic.client.OrbitClient.get().config().useBackend;
		return Component.translatable(sourceId.equals("curseforge") ? "orbit_cosmetic.content.needs_cloud.curseforge" : "orbit_cosmetic.content.needs_cloud",
			Component.translatable(off ? "orbit_cosmetic.social.cloud_off" : "orbit_cosmetic.terms.needed"));
	}

	private void search(boolean fresh) {
		ContentSource source = source();
		if (source == null) {
			// Gravity, and CurseForge without a key of one's own, are reached through Orbit Cloud. An answer still on
			// its way is for another source.
			searchGeneration++;
			loading = false;
			results.clear();
			total = 0;
			status = null;
			return;
		}
		if (fresh) {
			results.clear();
			total = 0;
			scroll = 0;
			reveal.restart();
		}
		int generation = ++searchGeneration;
		loading = true;
		status = null;
		ContentKind searchedKind = kind;
		content.search(source, query, searchedKind, filter(), results.size(), PAGE).whenComplete((page, error) -> Minecraft.getInstance().execute(() -> {
			if (generation != searchGeneration) {
				return;
			}
			loading = false;
			if (error != null) {
				status(Component.translatable(sourceId.equals("curseforge") ? "orbit_cosmetic.content.curseforge_unavailable" : "orbit_cosmetic.content.unreachable",
					ContentManager.message(error)).getString(), true);
				return;
			}
			results.addAll(page.hits());
			total = page.total();
		}));
	}

	private void install(ContentProject project) {
		ContentSource source = source();
		if (source == null) {
			return;
		}
		String key = project.source() + "/" + project.id();
		installing.add(key);
		content.install(source, project, filter()).whenComplete((names, error) -> Minecraft.getInstance().execute(() -> {
			installing.remove(key);
			if (error != null) {
				status(Component.translatable("orbit_cosmetic.content.install_failed", project.title(), ContentManager.message(error)).getString(), true);
			} else {
				installedProjects = new HashSet<>(installedProjects);
				installedProjects.add(key);
				status(Component.translatable(names.size() > 1 ? "orbit_cosmetic.content.installed_with" : "orbit_cosmetic.content.installed_one", project.title(),
					names.size() - 1).getString(), false);
				lastRefresh.remove(kind.id());
			}
			if (Compat.screen() == this) {
				rebuildWidgets();
			}
		}));
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int px = px();
		int py = py();
		int pw = pw();
		int ph = ph();
		Theme.panel(graphics, px, py, pw, ph);
		graphics.fill(px + 1, py + 1, px + pw - 1, py + HEADER, Theme.PANEL_2);
		Theme.icon(graphics, "content", px + PAD, py + 8, Theme.RED);
		graphics.text(font, title, px + PAD + 13, py + 8, Theme.TEXT, false);
		graphics.fill(px + SIDEBAR, py + HEADER, px + SIDEBAR + 1, py + ph - 1, Theme.BORDER);
		// Within the sidebar.
		graphics.text(font, Component.literal(font.plainSubstrByWidth(gameLabel(), SIDEBAR - PAD * 2)), px + PAD, py + ph - 14, Theme.FAINT, false);
		if (searchBox != null) {
			int boxX = searchBox.getX() - 12;
			Theme.panel(graphics, boxX, searchBox.getY() - 4, searchBox.getWidth() + 14, 16, Theme.BACKGROUND);
			Theme.icon(graphics, "search", boxX + 3, searchBox.getY(), Theme.FAINT);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);

		hits.clear();
		int top = listTop();
		int bottom = listBottom();
		int x = listX();
		int width = listRight() - x;
		graphics.enableScissor(x, top, x + width, bottom);
		int y = top - (int) scroll;
		Component tooltip = null;
		reveal.begin();
		if (browsing) {
			boolean hideInstalled = filter().hideInstalled;
			for (ContentProject project : results) {
				if (hideInstalled && installedProjects.contains(project.source() + "/" + project.id())) {
					continue;
				}
				if (y + ROW >= top && y <= bottom) {
					float was = reveal.item();
					try {
						Component hovered = browseRow(graphics, project, x, y, width, mouseX, mouseY, top, bottom);
						tooltip = hovered != null ? hovered : tooltip;
					} finally {
						reveal.done(was);
					}
				}
				y += ROW;
			}
			// More as the list is scrolled to its end.
			if (!loading && results.size() < total && y < bottom + ROW * 3 && !results.isEmpty()) {
				search(false);
			}
		} else {
			for (ContentManager.Installed item : shownInstalled()) {
				if (y + ROW >= top && y <= bottom) {
					float was = reveal.item();
					try {
						Component hovered = installedRow(graphics, item, x, y, width, mouseX, mouseY, top, bottom);
						tooltip = hovered != null ? hovered : tooltip;
					} finally {
						reveal.done(was);
					}
				}
				y += ROW;
			}
		}
		contentHeight = y + (int) scroll - top;
		graphics.disableScissor();

		Component empty = null;
		if (loading && (browsing ? results.isEmpty() : installedList.isEmpty())) {
			empty = Component.translatable("orbit_cosmetic.content.loading");
		} else if (!browsing && !installedList.isEmpty() && shownInstalled().isEmpty()) {
			empty = Component.translatable("orbit_cosmetic.content.none_match");
		} else if (!browsing && installedList.isEmpty()) {
			empty = Component.translatable("orbit_cosmetic.content.none_installed");
		} else if (browsing && results.isEmpty() && !loading) {
			empty = source() == null ? needsCloud() : Component.translatable("orbit_cosmetic.content.no_results");
		}
		if (empty != null) {
			int ly = top + 30;
			for (var line : font.split(empty.copy().withStyle(ChatFormatting.GRAY), width - 16)) {
				graphics.centeredText(font, line, x + width / 2, ly, Theme.TEXT);
				ly += 11;
			}
		}
		if (status != null) {
			statusBar(graphics, font, status, statusFailed, x, bottom + 3, px + pw - PAD - x);
		}
		if (browsing && filterPanel != null && filtersOpen) {
			filterPanel.draw(graphics, filter(), kind, sourceId, ContentManager.game(), filtersX(), top, FILTERS_WIDTH, bottom - top, mouseX, mouseY);
		}
		if (browsing && filter().otherGame(ContentManager.game(), kind)) {
			// Content for another game: found, installable, but it will not load in this one.
			ContentFilter filter = filter();
			String game = (filter.loader != null && kind.usesLoader() ? Component.translatable("orbit_cosmetic.content.loader." + filter.loader).getString() + " " : "")
				+ filter.minecraft;
			graphics.text(font, Component.literal(font.plainSubstrByWidth(Component.translatable("orbit_cosmetic.content.other_game", game).getString(),
				px + pw - PAD - listX() - 152)), listX() + 152, py + HEADER + 8, Theme.YELLOW, false);
		}
		if (content.restartNeeded() && !browsing) {
			// Beside the tabs.
			graphics.text(font, Component.translatable("orbit_cosmetic.content.restart_hint"), listX() + 152, py + HEADER + 8, Theme.YELLOW, false);
		}
		if (tooltip != null) {
			graphics.tooltip(font, tooltip, mouseX, mouseY);
		}
	}

	/** The game installs are for, as players know it: "Fabric 26.3", "NeoForge 1.21.1". */
	private String gameLabel() {
		return dev.orbit.cosmetic.client.platform.OrbitPlatform.gameName();
	}


	private void iconOf(OrbitGraphics graphics, @Nullable String url, int x, int y) {
		graphics.fill(x, y, x + 24, y + 24, Theme.PANEL_2);
		Identifier icon = ContentIcons.get(url);
		if (icon != null) {
			graphics.image(icon, x, y, x + 24, y + 24, 0, 1, 0, 1);
		} else {
			Theme.icon(graphics, "block", x + 7, y + 7, Theme.FAINT);
		}
	}

	private @Nullable Component browseRow(OrbitGraphics graphics, ContentProject project, int x, int y, int width, int mouseX, int mouseY, int top, int bottom) {
		boolean inList = mouseY >= top && mouseY < bottom;
		if (inList && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + ROW - 2) {
			graphics.fill(x, y, x + width, y + ROW - 2, Theme.PANEL_HOVER);
		}
		iconOf(graphics, project.iconUrl(), x + 4, y + 4);
		String key = project.source() + "/" + project.id();
		int buttonWidth = 56;
		// Room for the button and the web page link left of it.
		int textWidth = width - 36 - buttonWidth - 40;
		graphics.text(font, Component.literal(font.plainSubstrByWidth(project.title(), textWidth)), x + 34, y + 5, Theme.TEXT, false);
		String by = project.author().isEmpty() ? "" : project.author() + " · ";
		graphics.text(font, Component.literal(font.plainSubstrByWidth(by + downloads(project.downloads()) + " · " + project.summary(), textWidth)), x + 34, y + 17, Theme.FAINT, false);
		int bx = x + width - buttonWidth - 4;
		int by2 = y + 8;
		if (installing.contains(key)) {
			Theme.progressBar(graphics, bx, by2 + 4, buttonWidth, 8, content.progress(key));
		} else if (installedProjects.contains(key)) {
			Theme.icon(graphics, "check", bx + buttonWidth / 2 - 4, by2 + 4, Theme.GREEN);
		} else {
			boolean hot = inList && mouseX >= bx && mouseX < bx + buttonWidth && mouseY >= by2 && mouseY < by2 + 16;
			Theme.panel(graphics, bx, by2, buttonWidth, 16, hot ? Theme.RED : Theme.RED_DARK);
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.content.install"), bx + buttonWidth / 2, by2 + 4, Theme.TEXT);
			hits.add(new Hit(bx, by2, buttonWidth, 16, () -> install(project), null));
		}
		// Every version (an older one, another game's).
		int vx = bx - 16 - (project.pageUrl() != null ? 16 : 0);
		boolean versionsHot = inList && mouseX >= vx && mouseX < vx + 12 && mouseY >= by2 + 2 && mouseY < by2 + 14;
		Theme.icon(graphics, "clock", vx + 1, by2 + 4, versionsHot ? Theme.TEXT : Theme.FAINT);
		ContentSource source = content.source(project.source());
		if (source != null) {
			hits.add(new Hit(vx, by2 + 2, 12, 12, () -> Compat.setScreen(new ContentVersionsScreen(this, source, project.id(), project.title(), kind, null)),
				Component.translatable("orbit_cosmetic.content.versions")));
		}
		if (versionsHot) {
			return Component.translatable("orbit_cosmetic.content.versions");
		}
		if (project.pageUrl() != null) {
			int wx = bx - 16;
			boolean hot = inList && mouseX >= wx && mouseX < wx + 12 && mouseY >= by2 + 2 && mouseY < by2 + 14;
			Theme.icon(graphics, "web", wx + 1, by2 + 4, hot ? Theme.TEXT : Theme.FAINT);
			hits.add(new Hit(wx, by2 + 2, 12, 12, () -> Compat.openUri(dev.orbit.cosmetic.common.content.ContentHttp.uri(project.pageUrl())), Component.translatable("orbit_cosmetic.content.page")));
			if (hot) {
				return Component.translatable("orbit_cosmetic.content.page");
			}
		}
		return null;
	}

	private @Nullable Component installedRow(OrbitGraphics graphics, ContentManager.Installed item, int x, int y, int width, int mouseX, int mouseY, int top, int bottom) {
		boolean inList = mouseY >= top && mouseY < bottom;
		boolean enabled = item.item().enabled();
		if (inList && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + ROW - 2) {
			graphics.fill(x, y, x + width, y + ROW - 2, Theme.PANEL_HOVER);
		}
		iconOf(graphics, item.entry().iconUrl, x + 4, y + 4);
		// Room for the buttons on the right (and an update's progress bar).
		int textWidth = width - 36 - (content.progress(ContentManager.updateKey(item)) >= 0 ? 186 : 120);
		graphics.text(font, Component.literal(font.plainSubstrByWidth(item.title(), textWidth)), x + 34, y + 5, enabled ? Theme.TEXT : Theme.FAINT, false);
		String detail = item.entry().version != null ? item.entry().version + " · " + item.item().name() : item.item().name();
		graphics.text(font, Component.literal(font.plainSubstrByWidth(detail, textWidth)), x + 34, y + 17, Theme.FAINT, false);
		Component tooltip = null;
		int bx = x + width - 4;
		String key = item.item().kind().id() + "/" + item.item().name();
		// Remove (pressed twice).
		bx -= 14;
		boolean armed = key.equals(armedRemove);
		tooltip = action(graphics, "trash", bx, y + 11, armed ? Theme.RED : Theme.FAINT, mouseX, mouseY, inList,
			Component.translatable(armed ? "orbit_cosmetic.content.remove_confirm" : "orbit_cosmetic.content.remove"), () -> {
				if (key.equals(armedRemove)) {
					armedRemove = null;
					content.delete(item, this::rebuildAfterChange);
				} else {
					armedRemove = key;
				}
			}, tooltip);
		// On / off.
		bx -= 26;
		Theme.toggleSwitch(graphics, bx, y + 11, enabled);
		hits.add(new Hit(bx, y + 11, 20, 10, () -> content.setEnabled(item, !enabled, this::rebuildAfterChange),
			Component.translatable(enabled ? "orbit_cosmetic.content.turn_off" : "orbit_cosmetic.content.turn_on")));
		if (inList && mouseX >= bx && mouseX < bx + 20 && mouseY >= y + 11 && mouseY < y + 21) {
			tooltip = Component.translatable(enabled ? "orbit_cosmetic.content.turn_off" : "orbit_cosmetic.content.turn_on");
		}
		// Hidden from the lists others see (mods only).
		if (item.item().kind() == ContentKind.MOD) {
			bx -= 16;
			boolean hidden = item.entry().hidden;
			tooltip = action(graphics, "eye", bx, y + 11, hidden ? Theme.FAINT : Theme.MUTED, mouseX, mouseY, inList,
				Component.translatable(hidden ? "orbit_cosmetic.content.hidden" : "orbit_cosmetic.content.shown"), () -> {
					content.setHidden(item, !hidden);
				}, tooltip);
			if (hidden) {
				graphics.fill(bx - 1, y + 15, bx + 10, y + 16, Theme.RED);
			}
		}
		// The mod's settings: its own screen, or its config files.
		if (item.item().kind() == ContentKind.MOD && dev.orbit.cosmetic.client.content.ModSettings.available(item)) {
			bx -= 16;
			tooltip = action(graphics, "settings", bx, y + 11, Theme.MUTED, mouseX, mouseY, inList, Component.translatable("orbit_cosmetic.content.settings"), () -> {
				if (!dev.orbit.cosmetic.client.content.ModSettings.open(this, item)) {
					status(Component.translatable("orbit_cosmetic.content.no_settings", item.title()).getString(), true);
				}
			}, tooltip);
		}
		// Another version (an older one).
		ContentSource itemSource = item.entry().known() ? content.source(item.entry().source) : null;
		if (itemSource != null) {
			bx -= 16;
			tooltip = action(graphics, "clock", bx, y + 11, Theme.FAINT, mouseX, mouseY, inList, Component.translatable("orbit_cosmetic.content.versions"),
				() -> Compat.setScreen(new ContentVersionsScreen(this, itemSource, item.entry().projectId, item.title(), kind, item)), tooltip);
		}
		// An update: its download, or the button.
		float updating = content.progress(ContentManager.updateKey(item));
		if (updating >= 0) {
			bx -= 64;
			Theme.progressBar(graphics, bx, y + 12, 60, 8, updating);
		} else if (item.update() != null) {
			bx -= 16;
			tooltip = action(graphics, "update", bx, y + 11, Theme.GREEN, mouseX, mouseY, inList,
				Component.translatable("orbit_cosmetic.content.update", item.update().versionNumber()), () -> content.update(item)
					.whenComplete((names, error) -> Minecraft.getInstance().execute(() -> {
						status(error != null ? Component.translatable("orbit_cosmetic.content.install_failed", item.title(), ContentManager.message(error)).getString()
							: Component.translatable("orbit_cosmetic.content.updated", item.title()).getString(), error != null);
						rebuildAfterChange();
					})), tooltip);
		}
		return tooltip;
	}

	/** A 9x9 icon button; the tooltip when the mouse is on it. */
	private @Nullable Component action(OrbitGraphics graphics, String icon, int x, int y, int color, int mouseX, int mouseY, boolean inList, Component label,
		Runnable onPress, @Nullable Component current) {
		boolean hot = inList && mouseX >= x - 2 && mouseX < x + 11 && mouseY >= y - 2 && mouseY < y + 11;
		if (hot) {
			graphics.fill(x - 2, y - 2, x + 11, y + 11, Theme.PANEL_2);
		}
		Theme.icon(graphics, icon, x, y, hot ? Theme.TEXT : color);
		hits.add(new Hit(x - 2, y - 2, 13, 13, onPress, label));
		return hot ? label : current;
	}

	private void rebuildAfterChange() {
		lastRefresh.remove(kind.id());
		if (Compat.screen() == this) {
			rebuildWidgets();
		}
	}

	private static String downloads(long count) {
		if (count >= 1_000_000) {
			return String.format(Locale.ROOT, "%.1fM", count / 1_000_000.0);
		}
		if (count >= 1_000) {
			return String.format(Locale.ROOT, "%.1fk", count / 1_000.0);
		}
		return Long.toString(count);
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (browsing && filtersOpen && filterPanel != null && event.x() >= filtersX() && event.y() >= listTop() && event.y() < listBottom()) {
			return filterPanel.click(event.x(), event.y());
		}
		if (event.y() >= listTop() && event.y() < listBottom()) {
			for (Hit hit : List.copyOf(hits)) {
				if (hit.contains(event.x(), event.y())) {
					hit.action().run();
					return true;
				}
			}
		}
		armedRemove = null;
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (browsing && filtersOpen && filterPanel != null && mouseX >= filtersX()) {
			filterPanel.scroll(scrollY);
			return true;
		}
		int height = listBottom() - listTop();
		smooth.by(-scrollY * 30, contentHeight - height);
		return true;
	}
}
