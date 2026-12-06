package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.content.ContentManager;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.input.OrbitClick;
import dev.orbit.cosmetic.common.content.ContentFilter;
import dev.orbit.cosmetic.common.content.ContentKind;
import dev.orbit.cosmetic.common.content.ContentQuery;
import dev.orbit.cosmetic.common.content.ContentSource;
import dev.orbit.cosmetic.common.content.ContentVersion;
import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Every version of a project, to install an older one (or one for another game): only this game's by default, with
 * the release types to show. From an installed item, the chosen version replaces its file.
 */
public final class ContentVersionsScreen extends OrbitScreen {
	private static final int HEADER = 24;
	private static final int PAD = 8;
	private static final int ROW = 26;
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT).withZone(ZoneId.systemDefault());

	private static boolean thisGameOnly = true;
	private static final Set<String> TYPES = new LinkedHashSet<>(List.of(ContentFilter.RELEASE, ContentFilter.BETA, ContentFilter.ALPHA));

	private final ContentManager content = ContentManager.get();
	private final ContentSource source;
	private final String projectId;
	private final String name;
	private final ContentKind kind;
	private final ContentManager.@Nullable Installed replacing;
	private List<ContentVersion> versions = List.of();
	private boolean loading = true;
	private @Nullable String status;
	private boolean failed;
	private final Set<String> installed = new HashSet<>();
	private final List<Hit> hits = new ArrayList<>();
	private double scroll;

	/** The list glides as it scrolls. */
	private final dev.orbit.cosmetic.client.gui.ui.SmoothScroll smooth = smoothScroll(() -> scroll, v -> scroll = v);
	private int contentHeight;

	private record Hit(int x, int y, int w, int h, Runnable action) {
		boolean contains(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	public ContentVersionsScreen(@Nullable Screen parent, ContentSource source, String projectId, String name, ContentKind kind,
		ContentManager.@Nullable Installed replacing) {
		super(Component.translatable("orbit_cosmetic.content.versions.title", name), parent);
		this.source = source;
		this.projectId = projectId;
		this.name = name;
		this.kind = kind;
		this.replacing = replacing;
		if (replacing != null && replacing.entry().versionId != null) {
			installed.add(replacing.entry().versionId);
		}
		content.allVersions(source, projectId, kind).whenComplete((found, error) -> Minecraft.getInstance().execute(() -> {
			loading = false;
			if (error != null) {
				status = ContentManager.message(error);
				failed = true;
			} else {
				versions = found;
			}
		}));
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

	private int listTop() {
		return py() + HEADER + 28;
	}

	private int listBottom() {
		return py() + ph() - PAD - (status != null ? 18 : 0);
	}

	@Override
	protected void init() {
		backButton(px() - 22, py());
		int x = px() + PAD;
		int y = py() + HEADER + 5;
		ContentQuery game = ContentManager.game();
		Component label = Component.translatable("orbit_cosmetic.content.versions.this_game", dev.orbit.cosmetic.client.platform.OrbitPlatform.gameName());
		int width = font.width(label) + 14;
		addRenderableWidget(new FlatButton(x, y, width, 18, label, null, FlatButton.Style.GHOST, b -> {
			thisGameOnly = !thisGameOnly;
			scroll = 0;
			rebuildWidgets();
		})).setSelected(thisGameOnly);
		x += width + 8;
		for (String type : List.of(ContentFilter.RELEASE, ContentFilter.BETA, ContentFilter.ALPHA)) {
			Component typeLabel = Component.translatable("orbit_cosmetic.content.release." + type);
			int typeWidth = font.width(typeLabel) + 14;
			addRenderableWidget(new FlatButton(x, y, typeWidth, 18, typeLabel, null, FlatButton.Style.GHOST, b -> {
				if (!TYPES.remove(type)) {
					TYPES.add(type);
				}
				scroll = 0;
				rebuildWidgets();
			})).setSelected(TYPES.contains(type));
			x += typeWidth + 4;
		}
	}

	/** The versions shown: this game's only (when chosen), of the release types chosen. */
	private List<ContentVersion> shown() {
		List<ContentVersion> out = new ArrayList<>();
		for (ContentVersion version : versions) {
			if (TYPES.contains(version.type()) && (!thisGameOnly || forThisGame(version))) {
				out.add(version);
			}
		}
		return out;
	}

	private boolean forThisGame(ContentVersion version) {
		ContentQuery game = ContentManager.game();
		if (!version.gameVersions().contains(game.minecraft())) {
			return false;
		}
		String loader = game.loaderFor(kind);
		return loader == null || version.loaders().isEmpty() || version.loaders().contains(loader);
	}

	private void install(ContentVersion version) {
		content.installVersion(source, version, kind, replacing).whenComplete((names, error) -> Minecraft.getInstance().execute(() -> {
			if (error != null) {
				failed = true;
				status = Component.translatable("orbit_cosmetic.content.install_failed", name, ContentManager.message(error)).getString();
			} else {
				failed = false;
				if (replacing != null) {
					installed.clear();
				}
				installed.add(version.id());
				status = Component.translatable("orbit_cosmetic.content.versions.installed", name, version.versionNumber()).getString();
			}
		}));
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int px = px();
		int py = py();
		int pw = pw();
		int ph = ph();
		Theme.panel(graphics, px, py, pw, ph);
		graphics.fill(px + 1, py + 1, px + pw - 1, py + HEADER, Theme.PANEL_2);
		Theme.icon(graphics, "content", px + PAD, py + 8, Theme.RED);
		graphics.text(font, Component.literal(font.plainSubstrByWidth(title.getString(), pw - 40)), px + PAD + 13, py + 8, Theme.TEXT, false);
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		hits.clear();
		int top = listTop();
		int bottom = listBottom();
		int x = px + PAD;
		int width = pw - PAD * 2;
		List<ContentVersion> shown = shown();
		graphics.enableScissor(x, top, x + width, bottom);
		int y = top - (int) scroll;
		Component tooltip = null;
		boolean inList = mouseY >= top && mouseY < bottom;
		float progress = content.progress(source.id() + "/" + projectId);
		for (ContentVersion version : shown) {
			if (y + ROW >= top && y <= bottom) {
				Component hovered = row(graphics, version, x, y, width, mouseX, mouseY, inList, progress);
				tooltip = hovered != null ? hovered : tooltip;
			}
			y += ROW;
		}
		contentHeight = y + (int) scroll - top;
		graphics.disableScissor();
		if (shown.isEmpty()) {
			Component message = Component.translatable(loading ? "orbit_cosmetic.content.loading" : "orbit_cosmetic.content.versions.none");
			graphics.centeredText(font, message.copy().withStyle(ChatFormatting.GRAY), x + width / 2, top + 24, Theme.TEXT);
		}
		if (status != null) {
			ContentScreen.statusBar(graphics, font, status, failed, x, bottom + 3, width);
		}
		if (tooltip != null) {
			graphics.tooltip(font, tooltip, mouseX, mouseY);
		}
	}

	private @Nullable Component row(OrbitGraphics graphics, ContentVersion version, int x, int y, int width, int mouseX, int mouseY, boolean inList, float progress) {
		boolean hot = inList && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + ROW - 2;
		if (hot) {
			graphics.fill(x, y, x + width, y + ROW - 2, Theme.PANEL_HOVER);
		}
		// The release type, as a coloured badge.
		int color = version.type().equals(ContentFilter.ALPHA) ? Theme.RED : version.type().equals(ContentFilter.BETA) ? Theme.YELLOW : Theme.GREEN;
		Component type = Component.translatable("orbit_cosmetic.content.release." + version.type() + ".short");
		graphics.fill(x + 4, y + 6, x + 16, y + 18, color & 0x40FFFFFF);
		graphics.centeredText(font, type, x + 10, y + 8, color);
		int textWidth = width - 140;
		graphics.text(font, Component.literal(font.plainSubstrByWidth(version.name().isEmpty() ? version.versionNumber() : version.name(), textWidth)), x + 22, y + 3,
			Theme.TEXT, false);
		boolean here = forThisGame(version);
		String games = String.join(", ", version.gameVersions().subList(0, Math.min(4, version.gameVersions().size())))
			+ (version.gameVersions().size() > 4 ? ", ..." : "");
		String loaders = String.join(", ", version.loaders());
		String detail = DATE.format(Instant.ofEpochMilli(version.published())) + " · " + games + (loaders.isEmpty() ? "" : " · " + loaders);
		graphics.text(font, Component.literal(font.plainSubstrByWidth(detail, textWidth)), x + 22, y + 13, here ? Theme.FAINT : Theme.YELLOW, false);
		int bx = x + width - 84;
		int by = y + 4;
		Component tooltip = hot && !here ? Component.translatable("orbit_cosmetic.content.other_game.tooltip") : null;
		if (installed.contains(version.id())) {
			Theme.icon(graphics, "check", bx + 4, by + 4, Theme.GREEN);
			graphics.text(font, Component.translatable("orbit_cosmetic.content.versions.current"), bx + 16, by + 5, Theme.GREEN, false);
		} else if (progress >= 0) {
			Theme.progressBar(graphics, bx, by + 4, 80, 8, progress);
		} else {
			boolean buttonHot = inList && mouseX >= bx && mouseX < bx + 80 && mouseY >= by && mouseY < by + 16;
			Theme.panel(graphics, bx, by, 80, 16, buttonHot ? Theme.RED : here ? Theme.RED_DARK : Theme.PANEL_HOVER);
			Component label = Component.translatable(replacing != null ? "orbit_cosmetic.content.versions.switch" : "orbit_cosmetic.content.install");
			graphics.centeredText(font, label, bx + 40, by + 4, Theme.TEXT);
			hits.add(new Hit(bx, by, 80, 16, () -> install(version)));
		}
		return tooltip;
	}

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
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		smooth.by(-scrollY * 30, contentHeight - (listBottom() - listTop()));
		return true;
	}

	@Override
	public void onClose() {
		Compat.setScreen(parent);
	}
}
