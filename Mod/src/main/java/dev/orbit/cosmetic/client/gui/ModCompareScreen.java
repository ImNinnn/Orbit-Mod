package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.content.ContentIcons;
import dev.orbit.cosmetic.client.content.ContentManager;
import dev.orbit.cosmetic.client.content.ModLists;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.settings.ui.Theme;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.cosmetic.client.relaunch.Relaunch;
import dev.orbit.cosmetic.client.social.Social;
import dev.orbit.cosmetic.client.social.SocialPopups;
import dev.orbit.cosmetic.common.content.ContentKind;
import dev.orbit.cosmetic.common.content.ContentProject;
import dev.orbit.cosmetic.common.content.ContentSource;
import dev.orbit.cosmetic.common.content.DownloadHosts;
import dev.orbit.cosmetic.common.content.ModComparison;
import dev.orbit.cosmetic.common.content.ModList;
import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Mod lists compared: the player's own and their party's, or the host's of a world being joined. Two views: side by
 * side (a column per player, a row per mod) or one list with the heads and names of who has each mod. Filters show
 * what the player lacks, what only they have, or what differs; a mod others have can be downloaded for this game.
 * Opened before joining a hosted world whose mods differ, it lets the player join anyway.
 */
public final class ModCompareScreen extends OrbitScreen {
	private static final int HEADER = 24;
	private static final int PAD = 8;
	private static final int ROW = 24;
	private static final int CARD = 30;

	/** The view and filter, kept while the game runs. */
	private static ModComparison.Filter filter = ModComparison.Filter.ALL;

	private record Person(UUID uuid, String name) {
	}

	private final List<Person> people = new ArrayList<>();
	private final List<ModList> lists = new ArrayList<>();
	/** Players whose list could not be had (not shared, or an error). */
	private final List<String> unavailable = new ArrayList<>();
	private int waiting;
	private @Nullable ModComparison comparison;
	/** Before joining a world: joins it ("Join anyway"), and its address; null otherwise. */
	private final @Nullable Runnable join;
	private @Nullable String address;
	/** The projects of the mods in the mods folder (some only there since the game started), as source/ID. */
	private Set<String> inFolder = Set.of();
	private final Set<String> installing = new HashSet<>();
	private final Set<String> installed = new HashSet<>();
	/** Projects the player was told the real name of. */
	private final Set<String> seen = new HashSet<>();
	/** What they were told last: it stays while others finish downloading, until they press again. */
	private @Nullable String notice;
	private @Nullable String status;
	private boolean failed;
	private final List<Hit> hits = new ArrayList<>();
	private double scroll;

	/** The list glides as it scrolls. */
	private final dev.orbit.settings.ui.SmoothScroll smooth = smoothScroll(() -> scroll, v -> scroll = v);
	private int contentHeight;

	private record Hit(int x, int y, int w, int h, Runnable action) {
		boolean contains(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	private ModCompareScreen(@Nullable Screen parent, Component title, @Nullable Runnable join) {
		super(title, parent);
		this.join = join;
		Minecraft minecraft = Minecraft.getInstance();
		UUID me = OrbitClient.get().social().me();
		people.add(new Person(me != null ? me : minecraft.getUser().getProfileId(), minecraft.getUser().getName()));
		lists.add(ModLists.ownForComparing());
	}

	/** The player's party: every member's list. */
	public static void openParty(@Nullable Screen parent) {
		Social social = OrbitClient.get().social();
		Social.Party party = social.party();
		ModCompareScreen screen = new ModCompareScreen(parent, Component.translatable("orbit_cosmetic.mods.title.party"), null);
		if (party != null) {
			for (Social.Person member : party.members()) {
				if (!member.uuid().equals(screen.people.get(0).uuid())) {
					screen.fetch(member.uuid(), member.name());
				}
			}
		}
		screen.update();
		Compat.setScreen(screen);
	}

	/** A friend's list beside the player's. */
	public static void openPlayer(@Nullable Screen parent, UUID player, String name) {
		ModCompareScreen screen = new ModCompareScreen(parent, Component.translatable("orbit_cosmetic.mods.title.player", name), null);
		screen.fetch(player, name);
		Compat.setScreen(screen);
	}

	/**
	 * Before joining a world hosted by an Orbit player: when the host's mods differ, they are shown with "Join anyway";
	 * otherwise (or with no list to compare) {@code join} runs at once.
	 */
	public static void beforeJoining(@Nullable Screen parent, String address, Runnable join) {
		ModCompareScreen screen = new ModCompareScreen(parent, Component.translatable("orbit_cosmetic.mods.title.joining", address), join);
		screen.address = address;
		screen.waiting = 1;
		filter = ModComparison.Filter.DIFFERENT;
		Compat.setScreen(screen);
		ModLists.hosted(address, host -> {
			screen.waiting = 0;
			if (host == null) {
				join.run();
				return;
			}
			screen.people.add(new Person(host.uuid(), host.name()));
			screen.lists.add(host.list());
			screen.update();
			if (screen.comparison != null && !screen.comparison.differs()) {
				join.run();
			} else if (Compat.screen() == screen) {
				screen.rebuildWidgets();
			}
		}, error -> join.run());
	}

	private void fetch(UUID player, String name) {
		waiting++;
		ModLists.of(player, found -> {
			waiting--;
			if (found == null) {
				unavailable.add(name);
			} else {
				people.add(new Person(found.uuid(), found.name()));
				lists.add(found.list());
			}
			update();
		}, error -> {
			waiting--;
			unavailable.add(name);
			update();
		});
	}

	private void update() {
		comparison = lists.size() > 1 ? new ModComparison(lists) : null;
		if (Compat.screen() == this) {
			rebuildWidgets();
		}
	}

	private static boolean combined() {
		return OrbitClient.get().config().modCompareCombined;
	}

	// ---------------------------------------------------------------- layout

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

	private int cardsY() {
		return py() + HEADER + 6;
	}

	private int filtersY() {
		return cardsY() + CARD + 6;
	}

	private int listTop() {
		return filtersY() + 24;
	}

	private int listBottom() {
		return py() + ph() - PAD - 18;
	}

	/** Each player's column (and card): x and width. */
	private int columnX(int player) {
		return px() + PAD + player * columnWidth();
	}

	private int columnWidth() {
		return (pw() - PAD * 2) / Math.max(1, people.size());
	}

	@Override
	protected void init() {
		inFolder = ContentManager.get().installedProjects(ContentKind.MOD);
		backButton(px() - 22, py());
		int right = px() + pw() - PAD;
		// The views.
		FlatButton combinedView = addRenderableWidget(FlatButton.icon(right - 18, py() + 3, 18, "player", Component.translatable("orbit_cosmetic.mods.view.combined"),
			combined() ? FlatButton.Style.PRIMARY : FlatButton.Style.SECONDARY, b -> setView(true)));
		combinedView.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.mods.view.combined")));
		FlatButton sideView = addRenderableWidget(FlatButton.icon(right - 40, py() + 3, 18, "grid", Component.translatable("orbit_cosmetic.mods.view.side"),
			combined() ? FlatButton.Style.SECONDARY : FlatButton.Style.PRIMARY, b -> setView(false)));
		sideView.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.mods.view.side")));
		int next = right - 44;
		if (ContentManager.get().restartNeeded()) {
			Component label = Component.translatable(Relaunch.available() ? "orbit_cosmetic.content.restart" : "orbit_cosmetic.content.quit");
			int width = font.width(label) + 28;
			next -= width;
			addRenderableWidget(new FlatButton(next, py() + 3, width, 18, label, "update", FlatButton.Style.PRIMARY, b -> {
				// Before joining a world: the new game joins it.
				if (!(address != null ? Relaunch.restartInto(address) : Relaunch.restart())) {
					Minecraft.getInstance().stop();
				}
			}));
			next -= 4;
		}
		if (join != null && waiting == 0) {
			Component label = Component.translatable("orbit_cosmetic.mods.join_anyway");
			int width = font.width(label) + 28;
			next -= width;
			addRenderableWidget(new FlatButton(next, py() + 3, width, 18, label, "play", ContentManager.get().restartNeeded() ? FlatButton.Style.SECONDARY
				: FlatButton.Style.PRIMARY, b -> join.run()));
		}
		if (comparison == null) {
			return;
		}
		// The filters, with how many mods each shows.
		int x = px() + PAD;
		for (ModComparison.Filter each : ModComparison.Filter.values()) {
			Component label = Component.translatable("orbit_cosmetic.mods.filter." + each.name().toLowerCase(java.util.Locale.ROOT), comparison.count(each));
			int width = font.width(label) + 14;
			addRenderableWidget(new FlatButton(x, filtersY(), width, 18, label, null, FlatButton.Style.GHOST, b -> {
				filter = each;
				scroll = 0;
				rebuildWidgets();
			})).setSelected(filter == each);
			x += width + 4;
		}
		List<ModComparison.Row> missing = downloadableMissing();
		if (!missing.isEmpty()) {
			Component label = Component.translatable("orbit_cosmetic.mods.download_missing", missing.size());
			int width = font.width(label) + 28;
			Component tooltip = label;
			if (right - width < x + 4) {
				// Narrow windows: the count only (the filters keep their room).
				label = Component.literal(String.valueOf(missing.size()));
				width = font.width(label) + 28;
			}
			FlatButton all = addRenderableWidget(new FlatButton(right - width, filtersY(), width, 18, label, "download", FlatButton.Style.SECONDARY, b -> {
				for (ModComparison.Row row : missing) {
					download(row);
				}
			}));
			all.setTooltip(Tooltip.create(tooltip));
		}
	}

	private void setView(boolean combined) {
		OrbitClient.get().config().modCompareCombined = combined;
		OrbitClient.get().config().save();
		rebuildWidgets();
	}

	/** The mods the player lacks that can be downloaded and are not being (or already) downloaded. */
	private List<ModComparison.Row> downloadableMissing() {
		List<ModComparison.Row> out = new ArrayList<>();
		if (comparison != null) {
			for (ModComparison.Row row : comparison.rows(ModComparison.Filter.MISSING)) {
				ModList.Mod mod = row.downloadable();
				if (mod != null && !installing.contains(key(mod)) && !isInstalled(mod)) {
					out.add(row);
				}
			}
		}
		return out;
	}

	/** Downloaded here, or in the mods folder already (waiting for a restart). */
	private boolean isInstalled(ModList.Mod mod) {
		return installed.contains(key(mod)) || inFolder.contains(key(mod));
	}

	private static String key(ModList.Mod mod) {
		return mod.source() + "/" + mod.project();
	}

	/**
	 * Downloads a mod someone has, in its version for this game, with what it needs. The name comes from their list, so
	 * the project is looked up first: when it is called something else, the player is told and presses again.
	 */
	private void download(ModComparison.Row row) {
		ModList.Mod mod = row.downloadable();
		ContentManager content = ContentManager.get();
		ContentSource source = mod == null ? null : content.source(mod.source());
		if (mod == null || source == null || installing.contains(key(mod))) {
			return;
		}
		String key = key(mod);
		installing.add(key);
		if (seen.contains(key)) {
			notice = null;
		}
		content.project(source, mod.project(), ContentKind.MOD).whenComplete((project, error) -> Minecraft.getInstance().execute(() -> {
			if (project != null && (seen.contains(key) || DownloadHosts.sameName(row.name(), project.title(), project.slug()))) {
				install(content, source, project, row, key);
				return;
			}
			installing.remove(key);
			failed = true;
			if (project == null) {
				status = Component.translatable("orbit_cosmetic.content.install_failed", row.name(), ContentManager.message(error)).getString();
			} else {
				seen.add(key);
				status = (project.author().isBlank() ? Component.translatable("orbit_cosmetic.mods.other_name", row.name(), project.title())
					: Component.translatable("orbit_cosmetic.mods.other_name_by", row.name(), project.title(), project.author())).getString();
				notice = status;
			}
			if (Compat.screen() == this) {
				rebuildWidgets();
			}
		}));
		rebuildWidgets();
	}

	private void install(ContentManager content, ContentSource source, ContentProject project, ModComparison.Row row, String key) {
		content.install(source, project).whenComplete((names, error) -> Minecraft.getInstance().execute(() -> {
			installing.remove(key);
			failed = error != null;
			if (error != null) {
				status = Component.translatable("orbit_cosmetic.content.install_failed", row.name(), ContentManager.message(error)).getString();
			} else {
				installed.add(key);
				status = Component.translatable(names.size() > 1 ? "orbit_cosmetic.content.installed_with" : "orbit_cosmetic.content.installed_one", row.name(),
					names.size() - 1).getString();
			}
			if (error == null && notice != null) {
				status = notice;
				failed = true;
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
		graphics.text(font, Component.literal(font.plainSubstrByWidth(title.getString(), pw / 2)), px + PAD + 13, py + 8, Theme.TEXT, false);
		hits.clear();
		Component tooltip = null;
		for (int i = 0; i < people.size(); i++) {
			tooltip = orElse(card(graphics, i, mouseX, mouseY), tooltip);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);

		int top = listTop();
		int bottom = listBottom();
		int x = px + PAD;
		int width = pw - PAD * 2;
		if (comparison == null) {
			Component message = waiting > 0 ? Component.translatable("orbit_cosmetic.mods.loading")
				: Component.translatable(join == null && people.size() == 1 && unavailable.isEmpty() ? "orbit_cosmetic.mods.nobody" : "orbit_cosmetic.mods.none_shared");
			graphics.centeredText(font, message.copy().withStyle(ChatFormatting.GRAY), x + width / 2, top + 20, Theme.TEXT);
		} else {
			List<ModComparison.Row> rows = comparison.rows(filter);
			graphics.enableScissor(x, top, x + width, bottom);
			int y = top - (int) scroll;
			for (ModComparison.Row row : rows) {
				if (y + ROW >= top && y <= bottom) {
					boolean inList = mouseY >= top && mouseY < bottom;
					tooltip = orElse(combined() ? combinedRow(graphics, row, x, y, width, mouseX, mouseY, inList) : sideRow(graphics, row, y, mouseX, mouseY, inList), tooltip);
				}
				y += ROW;
			}
			contentHeight = y + (int) scroll - top;
			graphics.disableScissor();
			if (rows.isEmpty()) {
				graphics.centeredText(font, Component.translatable("orbit_cosmetic.mods.empty").withStyle(ChatFormatting.GRAY), x + width / 2, top + 20, Theme.TEXT);
			}
		}
		// The line under the list: what happened last, or whose list is missing.
		String line = status;
		if (line == null && !unavailable.isEmpty()) {
			line = Component.translatable("orbit_cosmetic.mods.unavailable", String.join(", ", unavailable)).getString();
		}
		if (line != null) {
			ContentScreen.statusBar(graphics, font, line, status != null && failed, x, bottom + 2, width);
		}
		if (tooltip != null) {
			graphics.tooltip(font, tooltip, mouseX, mouseY);
		}
	}

	private static @Nullable Component orElse(@Nullable Component first, @Nullable Component second) {
		return first != null ? first : second;
	}

	/** A player's card: head, name, game and mod count (the game in red when it is not the player's own). */
	private @Nullable Component card(OrbitGraphics graphics, int player, int mouseX, int mouseY) {
		int x = columnX(player);
		int w = columnWidth() - 4;
		int y = cardsY();
		Person person = people.get(player);
		Theme.panel(graphics, x, y, w, CARD, Theme.PANEL_2);
		SocialPopups.face(graphics, person.uuid(), person.name(), x + 6, y + 7, 16);
		String name = player == 0 ? Component.translatable("orbit_cosmetic.mods.you", person.name()).getString() : person.name();
		graphics.text(font, Component.literal(font.plainSubstrByWidth(name, w - 32)), x + 28, y + 6, Theme.TEXT, false);
		if (player < lists.size()) {
			ModList list = lists.get(player);
			boolean same = list.sameGame(lists.get(0));
			String game = Component.translatable("orbit_cosmetic.mods.game", list.game(), list.mods().size()).getString();
			graphics.text(font, Component.literal(font.plainSubstrByWidth(game, w - 32)), x + 28, y + 17, same ? Theme.FAINT : Theme.RED, false);
			if (!same && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + CARD) {
				return Component.translatable("orbit_cosmetic.mods.other_game", person.name(), list.game());
			}
		}
		return null;
	}

	private void icon(OrbitGraphics graphics, @Nullable String url, int x, int y) {
		Identifier icon = ContentIcons.get(url);
		if (icon != null) {
			graphics.image(icon, x, y, x + 16, y + 16, 0, 1, 0, 1);
		} else {
			graphics.fill(x, y, x + 16, y + 16, Theme.PANEL_2);
			Theme.icon(graphics, "block", x + 3, y + 3, Theme.FAINT);
		}
	}

	/** Side by side: each player's copy in their column, an empty cell where they lack it. */
	private @Nullable Component sideRow(OrbitGraphics graphics, ModComparison.Row row, int y, int mouseX, int mouseY, boolean inList) {
		Component tooltip = null;
		ModList.Mod mine = row.mods()[0];
		for (int i = 0; i < people.size(); i++) {
			int x = columnX(i);
			int w = columnWidth() - 4;
			ModList.Mod mod = row.mods()[i];
			boolean hot = inList && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ROW - 2;
			if (mod == null) {
				graphics.fill(x, y, x + w, y + ROW - 2, 0x30FF2626);
				if (i == 0) {
					tooltip = orElse(downloadButton(graphics, row, x + 4, y + 3, w - 8, mouseX, mouseY, inList), tooltip);
					// Which mod, beside the button.
					graphics.text(font, Component.literal(font.plainSubstrByWidth(row.name(), w - 100)), x + 94, y + 7, Theme.MUTED, false);
				} else {
					graphics.text(font, Component.translatable("orbit_cosmetic.mods.missing"), x + 6, y + 7, Theme.FAINT, false);
				}
				continue;
			}
			if (hot) {
				graphics.fill(x, y, x + w, y + ROW - 2, Theme.PANEL_HOVER);
			}
			icon(graphics, mod.icon() != null ? mod.icon() : row.icon(), x + 3, y + 3);
			graphics.text(font, Component.literal(font.plainSubstrByWidth(mod.name(), w - 26)), x + 23, y + 2, Theme.TEXT, false);
			boolean sameVersion = mine == null || mine.version().equals(mod.version());
			graphics.text(font, Component.literal(font.plainSubstrByWidth(mod.version(), w - 26)), x + 23, y + 12, sameVersion ? Theme.FAINT : Theme.YELLOW, false);
			if (hot && !sameVersion) {
				tooltip = Component.translatable("orbit_cosmetic.mods.other_version", mine.version(), mod.version());
			}
		}
		return tooltip;
	}

	/** One list: the mod, then the head and name of each player who has it. */
	private @Nullable Component combinedRow(OrbitGraphics graphics, ModComparison.Row row, int x, int y, int width, int mouseX, int mouseY, boolean inList) {
		boolean hot = inList && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + ROW - 2;
		if (hot) {
			graphics.fill(x, y, x + width, y + ROW - 2, Theme.PANEL_HOVER);
		}
		ModList.Mod shown = row.mods()[0];
		if (shown == null) {
			for (ModList.Mod mod : row.mods()) {
				shown = shown == null ? mod : shown;
			}
		}
		icon(graphics, row.icon(), x + 3, y + 3);
		int nameWidth = Math.min(200, width / 3);
		graphics.text(font, Component.literal(font.plainSubstrByWidth(row.name(), nameWidth)), x + 23, y + 2, row.has(0) ? Theme.TEXT : Theme.MUTED, false);
		graphics.text(font, Component.literal(font.plainSubstrByWidth(shown == null ? "" : shown.version(), nameWidth)), x + 23, y + 12,
			row.sameVersions() ? Theme.FAINT : Theme.YELLOW, false);
		// Who has it: heads, with names while they fit.
		int hx = x + 30 + nameWidth;
		int right = x + width - 96;
		boolean names = people.size() <= 4;
		MutableComponent who = Component.empty();
		for (int i = 0; i < people.size(); i++) {
			ModList.Mod mod = row.mods()[i];
			Person person = people.get(i);
			who.append((i == 0 ? "" : "\n")).append(Component.literal(person.name()).withStyle(mod != null ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY))
				.append(Component.literal("  " + (mod != null ? mod.version() : Component.translatable("orbit_cosmetic.mods.missing").getString())).withStyle(ChatFormatting.GRAY));
			if (mod == null || hx + 12 > right) {
				continue;
			}
			SocialPopups.face(graphics, person.uuid(), person.name(), hx, y + 5, 12);
			hx += 15;
			if (names) {
				String name = font.plainSubstrByWidth(person.name(), 70);
				graphics.text(font, Component.literal(name), hx, y + 7, Theme.MUTED, false);
				hx += font.width(name) + 8;
			}
		}
		Component tooltip = hot && mouseX < x + width - 96 ? who : null;
		if (!row.has(0)) {
			tooltip = orElse(downloadButton(graphics, row, x + width - 92, y + 3, 88, mouseX, mouseY, inList), tooltip);
		}
		return tooltip;
	}

	/** Download (for a mod the player lacks), or what stops it. */
	private @Nullable Component downloadButton(OrbitGraphics graphics, ModComparison.Row row, int x, int y, int w, int mouseX, int mouseY, boolean inList) {
		ModList.Mod mod = row.downloadable();
		if (mod == null) {
			graphics.text(font, Component.translatable("orbit_cosmetic.mods.not_found"), x + 2, y + 5, Theme.FAINT, false);
			boolean hot = inList && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 16;
			return hot ? Component.translatable("orbit_cosmetic.mods.not_found.tooltip") : null;
		}
		String key = key(mod);
		if (installing.contains(key)) {
			Theme.progressBar(graphics, x, y + 4, Math.min(w, 84), 8, ContentManager.get().progress(key));
			return null;
		}
		if (isInstalled(mod)) {
			Theme.icon(graphics, "check", x + 2, y + 4, Theme.GREEN);
			graphics.text(font, Component.translatable("orbit_cosmetic.mods.downloaded"), x + 14, y + 5, Theme.GREEN, false);
			return null;
		}
		int bw = Math.min(w, 84);
		boolean hot = inList && mouseX >= x && mouseX < x + bw && mouseY >= y && mouseY < y + 16;
		Theme.panel(graphics, x, y, bw, 16, hot ? Theme.RED : Theme.RED_DARK);
		Theme.icon(graphics, "download", x + 4, y + 4, Theme.TEXT);
		graphics.text(font, Component.translatable("orbit_cosmetic.mods.download"), x + 16, y + 4, Theme.TEXT, false);
		hits.add(new Hit(x, y, bw, 16, () -> download(row)));
		return hot ? Component.translatable("orbit_cosmetic.mods.download.tooltip", mod.source()) : null;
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
		return false;
	}

	@Override
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int height = listBottom() - listTop();
		smooth.by(-scrollY * 30, contentHeight - height);
		return true;
	}
}
