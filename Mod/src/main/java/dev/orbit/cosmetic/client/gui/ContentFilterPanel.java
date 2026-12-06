package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.content.ContentManager;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.common.content.ContentCategory;
import dev.orbit.cosmetic.common.content.ContentFilter;
import dev.orbit.cosmetic.common.content.ContentKind;
import dev.orbit.cosmetic.common.content.ContentQuery;
import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The Browse tab's filters, as Galaxy Launcher has them: the order, the Minecraft version and loader (this game's by
 * default; another one finds content that will not load here), the sides a mod runs on, release types, installed
 * projects hidden, open source only, the source's categories and, on Modrinth, disclosures to leave out. Drawn beside
 * the results; every change searches again.
 */
final class ContentFilterPanel {
	private static final int LINE = 13;
	private static final List<String> MOD_LOADERS = List.of("fabric", "forge", "neoforge", "quilt");
	private static final List<String> SHADER_LOADERS = List.of("iris", "optifine", "canvas", "vanilla");

	private final Font font;
	private final Runnable changed;
	private final List<Hit> hits = new ArrayList<>();
	private double scroll;
	/** The filters glide as they scroll. */
	private final dev.orbit.cosmetic.client.gui.ui.SmoothScroll smooth = new dev.orbit.cosmetic.client.gui.ui.SmoothScroll(() -> scroll, v -> scroll = v, null);
	private int contentHeight;
	private int height;
	private List<ContentCategory> categories = List.of();
	private @Nullable String categoriesOf;
	private List<String> versions = List.of();
	private @Nullable Boolean versionsOf;
	private static boolean snapshots;

	private record Hit(int x, int y, int w, int h, Runnable action) {
		boolean contains(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	ContentFilterPanel(Font font, Runnable changed) {
		this.font = font;
		this.changed = changed;
	}

	/** Asks for what the panel lists (categories of the source and kind, Minecraft versions) when not known yet. */
	private void load(ContentManager content, String sourceId, ContentKind kind) {
		String key = sourceId + "/" + kind.id();
		var source = content.source(sourceId);
		if (!key.equals(categoriesOf) && source != null) {
			categoriesOf = key;
			categories = List.of();
			content.categories(source, kind).whenComplete((found, error) -> Minecraft.getInstance().execute(() -> {
				if (error == null && key.equals(categoriesOf)) {
					categories = found;
				}
			}));
		}
		if (versionsOf == null || versionsOf != snapshots) {
			boolean wanted = snapshots;
			versionsOf = wanted;
			content.gameVersions(wanted).whenComplete((found, error) -> Minecraft.getInstance().execute(() -> {
				if (error == null && versionsOf != null && versionsOf == wanted) {
					versions = found;
				}
			}));
		}
	}

	void draw(OrbitGraphics graphics, ContentFilter filter, ContentKind kind, String sourceId, ContentQuery game, int x, int y, int w, int h, int mouseX,
		int mouseY) {
		load(ContentManager.get(), sourceId, kind);
		smooth.step();
		height = h;
		hits.clear();
		Theme.panel(graphics, x, y, w, h, Theme.PANEL_2);
		graphics.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
		int left = x + 6;
		int ly = y + 5 - (int) scroll;
		int inner = w - 12;

		ly = heading(graphics, "sort", left, ly);
		for (ContentFilter.Sort sort : ContentFilter.Sort.values()) {
			ly = option(graphics, Component.translatable("orbit_cosmetic.content.filter.sort." + sort.name().toLowerCase(Locale.ROOT)), filter.sort == sort, true, left, ly,
				inner, mouseX, mouseY, () -> filter.sort = sort);
		}

		// The Minecraft version: this game's, or another (arrows step through the list).
		ly = heading(graphics, "minecraft", left, ly);
		boolean otherVersion = !filter.minecraft.equals(game.minecraft());
		graphics.centeredText(font, Component.literal(filter.minecraft), left + inner / 2, ly + 2, otherVersion ? Theme.YELLOW : Theme.TEXT);
		ly = arrows(graphics, left, ly, inner, mouseX, mouseY, step -> {
			int index = versions.indexOf(filter.minecraft);
			if (!versions.isEmpty()) {
				// Newest first: "previous" is older.
				int next = index < 0 ? 0 : Clamp.clamp(index + step, 0, versions.size() - 1);
				filter.minecraft = versions.get(next);
			}
		});
		ly = option(graphics, Component.translatable("orbit_cosmetic.content.filter.snapshots"), snapshots, false, left, ly, inner, mouseX, mouseY,
			() -> snapshots = !snapshots);
		if (otherVersion) {
			ly = link(graphics, Component.translatable("orbit_cosmetic.content.filter.this_game", game.minecraft()), left, ly, mouseX, mouseY,
				() -> filter.minecraft = game.minecraft());
		}

		// The loader: mods' mod loader, shaders' shader loader.
		List<String> loaders = kind == ContentKind.MOD ? MOD_LOADERS : kind == ContentKind.SHADER ? SHADER_LOADERS : List.of();
		if (!loaders.isEmpty()) {
			ly = heading(graphics, kind == ContentKind.MOD ? "loader" : "shader_loader", left, ly);
			ly = option(graphics, Component.translatable("orbit_cosmetic.content.filter.any"), filter.loader == null, true, left, ly, inner, mouseX, mouseY,
				() -> filter.loader = null);
			for (String loader : loaders) {
				boolean other = kind == ContentKind.MOD && !loader.equals(game.loader());
				Component name = Component.translatable("orbit_cosmetic.content.loader." + loader);
				ly = option(graphics, other ? name.copy().withStyle(net.minecraft.ChatFormatting.GRAY) : name, loader.equals(filter.loader), true, left, ly, inner,
					mouseX, mouseY, () -> filter.loader = loader);
			}
		}

		if (kind == ContentKind.MOD) {
			ly = heading(graphics, "environment", left, ly);
			ly = option(graphics, Component.translatable("orbit_cosmetic.content.filter.client"), filter.client, false, left, ly, inner, mouseX, mouseY,
				() -> filter.client = !filter.client);
			ly = option(graphics, Component.translatable("orbit_cosmetic.content.filter.server"), filter.server, false, left, ly, inner, mouseX, mouseY,
				() -> filter.server = !filter.server);
		}

		ly = heading(graphics, "release", left, ly);
		for (String type : List.of(ContentFilter.RELEASE, ContentFilter.BETA, ContentFilter.ALPHA)) {
			ly = option(graphics, Component.translatable("orbit_cosmetic.content.release." + type), filter.releaseTypes.contains(type), false, left, ly, inner, mouseX,
				mouseY, () -> {
					if (!filter.releaseTypes.remove(type)) {
						filter.releaseTypes.add(type);
					}
				});
		}

		ly = heading(graphics, "other", left, ly);
		ly = option(graphics, Component.translatable("orbit_cosmetic.content.filter.hide_installed"), filter.hideInstalled, false, left, ly, inner, mouseX, mouseY,
			() -> filter.hideInstalled = !filter.hideInstalled);
		if (sourceId.equals("modrinth")) {
			ly = option(graphics, Component.translatable("orbit_cosmetic.content.filter.open_source"), filter.openSource, false, left, ly, inner, mouseX, mouseY,
				() -> filter.openSource = !filter.openSource);
		}

		if (!categories.isEmpty()) {
			ly = heading(graphics, "categories", left, ly);
			for (ContentCategory category : categories) {
				ly = option(graphics, Component.literal(category.name()), filter.categories.contains(category.id()), false, left, ly, inner, mouseX, mouseY, () -> {
					if (!filter.categories.remove(category.id())) {
						filter.categories.add(category.id());
					}
				});
			}
		}

		if (sourceId.equals("modrinth")) {
			ly = heading(graphics, "exclude", left, ly);
			for (String disclosure : ContentFilter.DISCLOSURES) {
				ly = option(graphics, Component.translatable("orbit_cosmetic.content.disclosure." + disclosure), filter.exclusions.contains(disclosure), false, left, ly,
					inner, mouseX, mouseY, () -> {
						if (!filter.exclusions.remove(disclosure)) {
							filter.exclusions.add(disclosure);
						}
					});
			}
		}

		ly = link(graphics, Component.translatable("orbit_cosmetic.content.filter.reset"), left, ly + 4, mouseX, mouseY, () -> {
			filter.minecraft = game.minecraft();
			filter.loader = game.loaderFor(kind);
			filter.sort = ContentFilter.Sort.RELEVANCE;
			filter.categories.clear();
			filter.client = false;
			filter.server = false;
			filter.openSource = false;
			filter.hideInstalled = false;
			filter.releaseTypes.clear();
			filter.exclusions.clear();
		});
		contentHeight = ly + (int) scroll - y + 4;
		graphics.disableScissor();
	}

	private int heading(OrbitGraphics graphics, String key, int x, int y) {
		graphics.text(font, Component.translatable("orbit_cosmetic.content.filter." + key), x, y + 5, Theme.MUTED, false);
		return y + 17;
	}

	/** A choice: a radio button (one of several) or a checkbox. */
	private int option(OrbitGraphics graphics, Component label, boolean on, boolean radio, int x, int y, int w, int mouseX, int mouseY, Runnable toggle) {
		boolean hot = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + LINE - 1;
		if (radio) {
			graphics.fill(x + 1, y + 1, x + 9, y + 9, hot ? Theme.TEXT : Theme.BORDER_LIGHT);
			graphics.fill(x + 2, y + 2, x + 8, y + 8, Theme.PANEL_2);
			if (on) {
				graphics.fill(x + 3, y + 3, x + 7, y + 7, Theme.RED);
			}
		} else {
			Theme.checkbox(graphics, x, y, on, hot);
		}
		graphics.text(font, Component.literal(font.plainSubstrByWidth(label.getString(), w - 14)).withStyle(label.getStyle()), x + 14, y + 1, on ? Theme.TEXT : Theme.MUTED,
			false);
		hits.add(new Hit(x, y, w, LINE - 1, toggle));
		return y + LINE;
	}

	/** Arrows either side of a value: {@code step} gets -1 (left, newer) or +1 (right, older). */
	private int arrows(OrbitGraphics graphics, int x, int y, int w, int mouseX, int mouseY, Consumer<Integer> step) {
		boolean leftHot = mouseX >= x && mouseX < x + 12 && mouseY >= y && mouseY < y + 12;
		boolean rightHot = mouseX >= x + w - 12 && mouseX < x + w && mouseY >= y && mouseY < y + 12;
		Theme.icon(graphics, "chevron_left", x + 1, y + 1, leftHot ? Theme.TEXT : Theme.FAINT);
		Theme.icon(graphics, "chevron_right", x + w - 10, y + 1, rightHot ? Theme.TEXT : Theme.FAINT);
		hits.add(new Hit(x, y, 12, 12, () -> step.accept(-1)));
		hits.add(new Hit(x + w - 12, y, 12, 12, () -> step.accept(1)));
		return y + 15;
	}

	private int link(OrbitGraphics graphics, Component label, int x, int y, int mouseX, int mouseY, Runnable action) {
		int width = font.width(label);
		boolean hot = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + 10;
		graphics.text(font, label, x, y + 1, hot ? Theme.TEXT : Theme.RED, false);
		if (hot) {
			graphics.fill(x, y + 10, x + width, y + 11, Theme.TEXT);
		}
		hits.add(new Hit(x, y, width, 11, action));
		return y + LINE;
	}

	/** A click in the panel: true when it changed something (searched again). */
	boolean click(double mouseX, double mouseY) {
		for (Hit hit : List.copyOf(hits)) {
			if (hit.contains(mouseX, mouseY)) {
				hit.action().run();
				changed.run();
				return true;
			}
		}
		return false;
	}

	void scroll(double amount) {
		smooth.by(-amount * 30, contentHeight - height);
	}
}
