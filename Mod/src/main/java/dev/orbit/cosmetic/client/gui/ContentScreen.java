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
import dev.orbit.cosmetic.common.content.ContentKind;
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

	private final ContentManager content = ContentManager.get();
	private List<ContentManager.Installed> installedList = List.of();
	private final List<ContentProject> results = new ArrayList<>();
	private int total;
	private boolean loading;
	private @Nullable String status;
	/** Projects being installed, and installed during this visit, by source/ID. */
	private final Set<String> installing = new HashSet<>();
	private Set<String> installedProjects = Set.of();
	/** The row whose remove button was pressed once (pressed again: removed). */
	private @Nullable String armedRemove;
	private @Nullable EditBox searchBox;
	private double scroll;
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
		return py() + HEADER + (browsing ? 46 : 24);
	}

	private int listBottom() {
		return py() + ph() - PAD;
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
					sourceId = source;
					reset();
				}));
				button.setSelected(source.equals(sourceId));
				sx += width + 4;
			}
			searchBox = new EditBox(font, right - 140, tabY + 26, 126, 10, Component.translatable("orbit_cosmetic.menu.search"));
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
		} else {
			searchBox = null;
		}
		if (browsing && results.isEmpty() && !loading) {
			search(true);
		}
		if (!browsing) {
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

	/** Back to the top of a new list (another kind, tab or source). */
	private void reset() {
		results.clear();
		total = 0;
		scroll = 0;
		status = null;
		armedRemove = null;
		rebuildWidgets();
	}

	private @Nullable ContentSource source() {
		return content.source(sourceId);
	}

	private void search(boolean fresh) {
		ContentSource source = source();
		if (source == null) {
			return;
		}
		if (fresh) {
			results.clear();
			total = 0;
			scroll = 0;
		}
		int generation = ++searchGeneration;
		loading = true;
		status = null;
		ContentKind searchedKind = kind;
		content.search(source, query, searchedKind, results.size(), PAGE).whenComplete((page, error) -> Minecraft.getInstance().execute(() -> {
			if (generation != searchGeneration) {
				return;
			}
			loading = false;
			if (error != null) {
				status = Component.translatable(sourceId.equals("curseforge") ? "orbit_cosmetic.content.curseforge_unavailable" : "orbit_cosmetic.content.unreachable",
					ContentManager.message(error)).getString();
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
		content.install(source, project).whenComplete((names, error) -> Minecraft.getInstance().execute(() -> {
			installing.remove(key);
			if (error != null) {
				status = Component.translatable("orbit_cosmetic.content.install_failed", project.title(), ContentManager.message(error)).getString();
			} else {
				installedProjects = new HashSet<>(installedProjects);
				installedProjects.add(key);
				status = Component.translatable(names.size() > 1 ? "orbit_cosmetic.content.installed_with" : "orbit_cosmetic.content.installed_one", project.title(),
					names.size() - 1).getString();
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
		Theme.icon(graphics, "block", px + PAD, py + 8, Theme.RED);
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
		int width = px + pw - PAD - x;
		graphics.enableScissor(x, top, x + width, bottom);
		int y = top - (int) scroll;
		Component tooltip = null;
		if (browsing) {
			for (ContentProject project : results) {
				if (y + ROW >= top && y <= bottom) {
					Component hovered = browseRow(graphics, project, x, y, width, mouseX, mouseY, top, bottom);
					tooltip = hovered != null ? hovered : tooltip;
				}
				y += ROW;
			}
			// More as the list is scrolled to its end.
			if (!loading && results.size() < total && y < bottom + ROW * 3 && !results.isEmpty()) {
				search(false);
			}
		} else {
			for (ContentManager.Installed item : installedList) {
				if (y + ROW >= top && y <= bottom) {
					Component hovered = installedRow(graphics, item, x, y, width, mouseX, mouseY, top, bottom);
					tooltip = hovered != null ? hovered : tooltip;
				}
				y += ROW;
			}
		}
		contentHeight = y + (int) scroll - top;
		graphics.disableScissor();

		Component empty = null;
		if (loading && (browsing ? results.isEmpty() : installedList.isEmpty())) {
			empty = Component.translatable("orbit_cosmetic.content.loading");
		} else if (status != null) {
			graphics.text(font, Component.literal(status).withStyle(ChatFormatting.GRAY), x, bottom + 1 - 9 - 2, Theme.MUTED, false);
		} else if (!browsing && installedList.isEmpty()) {
			empty = Component.translatable("orbit_cosmetic.content.none_installed");
		} else if (browsing && results.isEmpty() && !loading) {
			empty = Component.translatable("orbit_cosmetic.content.no_results");
		}
		if (empty != null) {
			graphics.centeredText(font, empty.copy().withStyle(ChatFormatting.GRAY), x + width / 2, top + 30, Theme.TEXT);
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
		int textWidth = width - 36 - buttonWidth - 24;
		graphics.text(font, Component.literal(font.plainSubstrByWidth(project.title(), textWidth)), x + 34, y + 5, Theme.TEXT, false);
		String by = project.author().isEmpty() ? "" : project.author() + " · ";
		graphics.text(font, Component.literal(font.plainSubstrByWidth(by + downloads(project.downloads()) + " · " + project.summary(), textWidth)), x + 34, y + 17, Theme.FAINT, false);
		int bx = x + width - buttonWidth - 4;
		int by2 = y + 8;
		if (installing.contains(key)) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.content.installing"), bx + buttonWidth / 2, by2 + 4, Theme.MUTED);
		} else if (installedProjects.contains(key)) {
			Theme.icon(graphics, "check", bx + buttonWidth / 2 - 4, by2 + 4, Theme.GREEN);
		} else {
			boolean hot = inList && mouseX >= bx && mouseX < bx + buttonWidth && mouseY >= by2 && mouseY < by2 + 16;
			Theme.panel(graphics, bx, by2, buttonWidth, 16, hot ? Theme.RED : Theme.RED_DARK);
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.content.install"), bx + buttonWidth / 2, by2 + 4, Theme.TEXT);
			hits.add(new Hit(bx, by2, buttonWidth, 16, () -> install(project), null));
		}
		if (project.pageUrl() != null) {
			int wx = bx - 16;
			boolean hot = inList && mouseX >= wx && mouseX < wx + 12 && mouseY >= by2 + 2 && mouseY < by2 + 14;
			Theme.icon(graphics, "web", wx + 1, by2 + 4, hot ? Theme.TEXT : Theme.FAINT);
			hits.add(new Hit(wx, by2 + 2, 12, 12, () -> Compat.openUri(java.net.URI.create(project.pageUrl())), Component.translatable("orbit_cosmetic.content.page")));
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
		int textWidth = width - 36 - 110;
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
		// An update.
		if (item.update() != null) {
			bx -= 16;
			tooltip = action(graphics, "update", bx, y + 11, Theme.GREEN, mouseX, mouseY, inList,
				Component.translatable("orbit_cosmetic.content.update", item.update().versionNumber()), () -> content.update(item)
					.whenComplete((names, error) -> Minecraft.getInstance().execute(() -> {
						status = error != null ? Component.translatable("orbit_cosmetic.content.install_failed", item.title(), ContentManager.message(error)).getString()
							: Component.translatable("orbit_cosmetic.content.updated", item.title()).getString();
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
		int height = listBottom() - listTop();
		scroll = Clamp.clamp(scroll - scrollY * 30, 0, Math.max(0, contentHeight - height));
		return true;
	}
}
