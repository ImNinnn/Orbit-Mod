package dev.orbit.settings.ui;

import dev.orbit.settings.api.ListEntry;
import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The rows that hold a list: things to tick, and the two lists of a pack screen. Each scrolls inside its own box, and
 * has a search field once it is long.
 */
public final class ListRows {
	private ListRows() {
	}

	/** What a list remembers while its screen is open, when the page is made again: what is searched, where it is scrolled. */
	static final class Memory {
		String query = "";
		final double[] scroll = new double[2];
	}

	/** Whether everything typed is somewhere in the text (any case, in any order). */
	static boolean matches(String text, String query) {
		String in = text.toLowerCase(Locale.ROOT);
		for (String word : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
			if (!in.contains(word)) {
				return false;
			}
		}
		return true;
	}

	/** What both share: the text above, the search field, and boxes of entries that scroll. */
	private abstract static class ListRow extends SettingRow {
		static final int SEARCH = 16;
		private final String key;
		protected final List<ListEntry> entries;
		private final Map<String, String> texts = new HashMap<>();
		private final Pane[] panes;

		ListRow(Component title, @Nullable Component description, String key, List<ListEntry> entries, int panes) {
			super(title, description);
			this.key = key;
			this.entries = List.copyOf(entries);
			for (ListEntry entry : this.entries) {
				texts.put(entry.id(), entry.name().getString() + " " + (entry.description() == null ? "" : entry.description().getString()) + " " + entry.id());
			}
			this.panes = new Pane[panes];
		}

		protected final Memory memory(SettingsScreen screen) {
			return screen.memory(key);
		}

		/** One of its boxes. */
		protected final Pane pane(SettingsScreen screen, int index) {
			if (panes[index] == null) {
				panes[index] = new Pane(memory(screen).scroll, index);
			}
			return panes[index];
		}

		/** Its entries' names too. */
		@Override
		public String searchText() {
			return super.searchText() + " " + String.join(" ", texts.values());
		}

		protected final boolean found(SettingsScreen screen, ListEntry entry) {
			String query = memory(screen).query;
			return query.isBlank() || matches(texts.get(entry.id()), query);
		}

		/** Entries with a picture or a second line are taller. */
		protected final boolean tall() {
			for (ListEntry entry : entries) {
				if (entry.icon() != null || entry.description() != null) {
					return true;
				}
			}
			return false;
		}

		protected abstract int entryHeight();

		/** How many entries its boxes show at once. */
		protected abstract int shown();

		protected final boolean searches() {
			return entries.size() > shown();
		}

		/** What is between the search field and the boxes (their names). */
		protected int gap() {
			return 0;
		}

		@Override
		public int height(SettingsScreen screen, int width) {
			return super.height(screen, width) + (searches() ? SEARCH + 4 : 0) + gap() + shown() * entryHeight() + 2 + 8;
		}

		/** Where the boxes begin, from the row's top. */
		protected final int boxesTop(SettingsScreen screen, int width) {
			return super.height(screen, width) + (searches() ? SEARCH + 4 : 0) + gap();
		}

		protected final int boxesHeight() {
			return shown() * entryHeight() + 2;
		}

		/** The reset button is up by the title: the row's middle is the list. */
		@Override
		protected int[] resetSpot(int x, int y, int width, int height) {
			return new int[] {x + width - controlWidth() - 14, y + 6};
		}

		/** The search field over the boxes, with {@code note} at its right end. */
		protected final void drawSearch(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, Component note, int mouseX, int mouseY) {
			if (!searches()) {
				return;
			}
			Font font = screen.font();
			int sy = y + super.height(screen, width);
			int sx = x + 8;
			int sw = width - 16;
			boolean editing = screen.editing(this);
			graphics.fill(sx, sy, sx + sw, sy + SEARCH, Theme.BACKGROUND);
			graphics.outline(sx, sy, sw, SEARCH, editing ? Theme.accent() : Theme.inside(mouseX, mouseY, sx, sy, sw, SEARCH) ? Theme.BORDER_LIGHT : Theme.BORDER);
			Theme.icon(graphics, "search", sx + 4, sy + 3, editing ? Theme.TEXT : Theme.MUTED);
			int noted = font.width(note) + 12;
			String query = memory(screen).query;
			if (editing) {
				screen.placeEditor(sx + 17, sy + 4, sw - 17 - noted);
			}
			if (query.isEmpty()) {
				if (!editing) {
					graphics.text(font, Component.translatable("orbit_settings_api.search"), sx + 17, sy + 4, Theme.FAINT, false);
				}
			} else if (!editing) {
				graphics.text(font, Theme.clip(font, Component.literal(query), sw - 17 - noted), sx + 17, sy + 4, Theme.TEXT, false);
			}
			graphics.text(font, note, sx + sw - noted + 6, sy + 4, Theme.FAINT, false);
		}

		/** A click on the search field: typing narrows the lists at once. */
		protected final boolean clickSearch(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width) {
			if (!searches() || !Theme.inside(mouseX, mouseY, x + 8, y + super.height(screen, width), width - 16, SEARCH)) {
				return false;
			}
			Memory memory = memory(screen);
			screen.edit(this, Component.translatable("orbit_settings_api.search"), memory.query, typed -> {
				memory.query = typed;
				memory.scroll[0] = memory.scroll[1] = 0;
			}, null);
			return true;
		}

		/** An entry's picture and texts; {@code dim} for one that is not ticked. */
		protected final void drawEntry(OrbitGraphics graphics, Font font, ListEntry entry, int x, int y, int width, boolean picture, boolean dim) {
			int h = entryHeight();
			if (entry.icon() != null && picture) {
				int size = h >= 20 ? 16 : 9;
				entry.icon().draw(graphics, x, y + (h - size) / 2, size, dim ? Theme.MUTED : Theme.TEXT);
			}
			if (entry.icon() != null) {
				int taken = (h >= 20 ? 16 : 9) + 5;
				x += taken;
				width -= taken;
			}
			if (entry.isLocked()) {
				width -= 12;
				Theme.icon(graphics, "lock", x + width + 2, y + (h - 9) / 2, Theme.FAINT);
			}
			boolean two = entry.description() != null && h >= 20;
			graphics.text(font, Theme.clip(font, entry.name(), width), x, y + (two ? h / 2 - 9 : (h - 8) / 2), dim ? Theme.MUTED : Theme.TEXT, false);
			if (two) {
				graphics.text(font, Theme.clip(font, entry.description(), width), x, y + h / 2 + 1, Theme.FAINT, false);
			}
		}

		@Override
		public boolean draggable() {
			for (Pane pane : panes) {
				if (pane != null && pane.bar.dragging()) {
					return true;
				}
			}
			return false;
		}

		@Override
		public void drag(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			for (Pane pane : panes) {
				if (pane != null && pane.bar.dragging()) {
					pane.set(pane.bar.drag(mouseY));
				}
			}
		}

		@Override
		public void released() {
			for (Pane pane : panes) {
				if (pane != null) {
					pane.bar.release();
				}
			}
		}

		/** The wheel over a box scrolls it; at its end, the page goes on. */
		@Override
		public boolean wheel(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height, double amount) {
			for (Pane pane : panes) {
				if (pane != null && Theme.inside(mouseX, mouseY, pane.x, pane.y, pane.width, pane.height)) {
					return pane.wheel(amount);
				}
			}
			return false;
		}
	}

	/** A box of entries that scrolls. */
	private static final class Pane {
		private final double[] scroll;
		private final int index;
		private final SmoothScroll smooth;
		final ScrollBar bar = new ScrollBar();
		int x;
		int y;
		int width;
		int height;
		private int most;
		private int entryHeight = 1;

		Pane(double[] scroll, int index) {
			this.scroll = scroll;
			this.index = index;
			this.smooth = new SmoothScroll(() -> scroll[index], v -> scroll[index] = v, null);
		}

		void set(double value) {
			scroll[index] = value;
		}

		boolean wheel(double amount) {
			double before = smooth.target();
			smooth.by(-amount * entryHeight * 2, most);
			return smooth.target() != before;
		}

		private interface Drawer {
			void draw(int index, int x, int y, int width, boolean hot);
		}

		void draw(OrbitGraphics graphics, int x, int y, int width, int height, int count, int entryHeight, int mouseX, int mouseY, Drawer entry) {
			this.x = x;
			this.y = y;
			this.width = width;
			this.height = height;
			this.entryHeight = entryHeight;
			most = Math.max(0, count * entryHeight - (height - 2));
			smooth.step();
			set(Math.max(0, Math.min(most, scroll[index])));
			graphics.fill(x, y, x + width, y + height, Theme.BACKGROUND);
			int over = bar.dragging() ? -1 : at(mouseX, mouseY, count);
			graphics.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
			int first = (int) (scroll[index] / entryHeight);
			int inner = width - 2 - (most > 0 ? 4 : 0);
			for (int i = first; i < count; i++) {
				int ey = y + 1 + i * entryHeight - (int) Math.round(scroll[index]);
				if (ey >= y + height - 1) {
					break;
				}
				if (i == over) {
					graphics.fill(x + 1, ey, x + 1 + inner, ey + entryHeight, Theme.PANEL_HOVER);
				}
				entry.draw(i, x + 1, ey, inner, i == over);
			}
			graphics.disableScissor();
			int track = height - 2;
			bar.draw(graphics, x + width - 4, y + 1, y + 1 + track, 3, Math.max(8, track * track / Math.max(1, count * entryHeight)), scroll[index], most, mouseX, mouseY);
			graphics.outline(x, y, width, height, Theme.BORDER);
		}

		/** The entry at a point, or -1. */
		int at(double mouseX, double mouseY, int count) {
			if (!Theme.inside(mouseX, mouseY, x + 1, y + 1, width - 2 - (most > 0 ? 5 : 0), height - 2)) {
				return -1;
			}
			int at = (int) ((mouseY - y - 1 + Math.round(scroll[index])) / entryHeight);
			return at < count ? at : -1;
		}

		/** A press on its scroll bar. */
		boolean press(double mouseX, double mouseY) {
			if (!bar.press(mouseX, mouseY)) {
				return false;
			}
			set(bar.drag(mouseY));
			return true;
		}
	}

	private static void centered(OrbitGraphics graphics, Font font, Component text, int x, int y, int width, int height) {
		graphics.text(font, Theme.clip(font, text, width - 8), x + Math.max(4, (width - font.width(text)) / 2), y + (height - 8) / 2, Theme.FAINT, false);
	}

	/** Things to tick, each on or off (see {@link dev.orbit.settings.api.Page#checklist}). */
	public static final class Checklist extends ListRow {
		private static final int BUTTON = 34;
		private final Predicate<String> checked;
		private final BiConsumer<String, Boolean> setter;

		public Checklist(Component title, @Nullable Component description, String key, List<ListEntry> entries, Predicate<String> checked, BiConsumer<String, Boolean> setter) {
			super(title, description, key, entries, 1);
			this.checked = checked;
			this.setter = setter;
		}

		@Override
		public void resetsTo(Object value) {
			if (!(value instanceof Collection<?> ids)) {
				throw new IllegalArgumentException("A checklist resets to the ids that are ticked, not " + value);
			}
			Set<Object> wanted = new HashSet<>(ids);
			resettable(() -> entries.stream().anyMatch(entry -> checked.test(entry.id()) != wanted.contains(entry.id())), () -> {
				for (ListEntry entry : entries) {
					set(entry, wanted.contains(entry.id()));
				}
			});
		}

		private void set(ListEntry entry, boolean on) {
			if (checked.test(entry.id()) != on) {
				setter.accept(entry.id(), on);
			}
		}

		@Override
		protected int entryHeight() {
			return tall() ? 22 : 14;
		}

		@Override
		protected int shown() {
			return Math.max(1, Math.min(entries.size(), tall() ? 6 : 8));
		}

		/** The All and None buttons. */
		@Override
		protected int controlWidth() {
			return 2 * BUTTON + 12;
		}

		private List<ListEntry> listed(SettingsScreen screen) {
			List<ListEntry> listed = new ArrayList<>();
			for (ListEntry entry : entries) {
				if (found(screen, entry)) {
					listed.add(entry);
				}
			}
			return listed;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			Font font = screen.font();
			for (int i = 0; i < 2; i++) {
				int bx = x + width - 8 - (2 - i) * BUTTON - (i == 0 ? 2 : 0);
				boolean hot = Theme.inside(mouseX, mouseY, bx, y + 4, BUTTON, 14);
				graphics.fill(bx, y + 4, bx + BUTTON, y + 18, hot ? Theme.PANEL_HOVER : Theme.PANEL_2);
				graphics.outline(bx, y + 4, BUTTON, 14, Theme.BORDER);
				Component label = Component.translatable(i == 0 ? "orbit_settings_api.list.all" : "orbit_settings_api.list.none");
				graphics.text(font, Theme.clip(font, label, BUTTON - 4), bx + (BUTTON - Math.min(BUTTON - 4, font.width(label))) / 2, y + 7, hot ? Theme.TEXT : Theme.MUTED, false);
			}
			int on = 0;
			for (ListEntry entry : entries) {
				on += checked.test(entry.id()) ? 1 : 0;
			}
			drawSearch(screen, graphics, x, y, width, Component.literal(on + "/" + entries.size()), mouseX, mouseY);
			List<ListEntry> listed = listed(screen);
			int top = y + boxesTop(screen, width);
			pane(screen, 0).draw(graphics, x + 8, top, width - 16, boxesHeight(), listed.size(), entryHeight(), mouseX, mouseY, (i, ex, ey, w, hot) -> {
				ListEntry entry = listed.get(i);
				boolean ticked = checked.test(entry.id());
				Theme.checkbox(graphics, ex + 4, ey + (entryHeight() - 10) / 2, ticked, hot && !entry.isLocked());
				drawEntry(graphics, font, entry, ex + 20, ey, w - 24, true, !ticked);
			});
			if (listed.isEmpty()) {
				centered(graphics, font, Component.translatable("orbit_settings_api.search.none"), x + 8, top, width - 16, boxesHeight());
			}
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			if (clickSearch(screen, mouseX, mouseY, x, y, width) || pane(screen, 0).press(mouseX, mouseY)) {
				return;
			}
			List<ListEntry> listed = listed(screen);
			for (int i = 0; i < 2; i++) {
				if (Theme.inside(mouseX, mouseY, x + width - 8 - (2 - i) * BUTTON - (i == 0 ? 2 : 0), y + 4, BUTTON, 14)) {
					// Everything the search found, or everything.
					for (ListEntry entry : listed) {
						if (!entry.isLocked()) {
							set(entry, i == 0);
						}
					}
					screen.changed();
					return;
				}
			}
			int at = pane(screen, 0).at(mouseX, mouseY, listed.size());
			if (at >= 0 && !listed.get(at).isLocked()) {
				String id = listed.get(at).id();
				setter.accept(id, !checked.test(id));
				screen.changed();
			}
		}
	}

	/** Two lists, available and selected in order (see {@link dev.orbit.settings.api.Page#packList}). */
	public static final class PackList extends ListRow {
		private static final int GAP = 6;
		private final Supplier<List<String>> selected;
		private final Consumer<List<String>> setter;

		public PackList(Component title, @Nullable Component description, String key, List<ListEntry> entries, Supplier<List<String>> selected, Consumer<List<String>> setter) {
			super(title, description, key, entries, 2);
			this.selected = selected;
			this.setter = setter;
		}

		@Override
		public void resetsTo(Object value) {
			if (!(value instanceof List<?> ids)) {
				throw new IllegalArgumentException("A pack list resets to the list of ids selected, not " + value);
			}
			List<String> wanted = ids.stream().map(String::valueOf).toList();
			resettable(() -> !wanted.equals(selected.get()), () -> setter.accept(new ArrayList<>(wanted)));
		}

		@Override
		protected int entryHeight() {
			return 24;
		}

		@Override
		protected int shown() {
			return Math.max(3, Math.min(entries.size(), 6));
		}

		@Override
		protected int gap() {
			return 12;
		}

		@Override
		protected int controlWidth() {
			return 8;
		}

		/** What one of the boxes lists: the available ones as the mod gave them (0), the selected in their order (1). */
		private List<ListEntry> listed(SettingsScreen screen, int side) {
			List<String> chosen = selected.get();
			List<ListEntry> listed = new ArrayList<>();
			if (side == 0) {
				for (ListEntry entry : entries) {
					if (!chosen.contains(entry.id()) && found(screen, entry)) {
						listed.add(entry);
					}
				}
				return listed;
			}
			Map<String, ListEntry> byId = new HashMap<>();
			entries.forEach(entry -> byId.put(entry.id(), entry));
			for (String id : chosen) {
				ListEntry entry = byId.get(id);
				if (entry != null && found(screen, entry)) {
					listed.add(entry);
				}
			}
			return listed;
		}

		/** The selected entry that {@code index} would change places with going up (-1) or down (1), or null when it cannot. */
		private static @Nullable ListEntry neighbour(List<ListEntry> chosen, int index, int way) {
			int other = index + way;
			if (other < 0 || other >= chosen.size() || chosen.get(index).isLocked() || chosen.get(other).isLocked()) {
				return null;
			}
			return chosen.get(other);
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			Font font = screen.font();
			drawSearch(screen, graphics, x, y, width, Component.empty(), mouseX, mouseY);
			int top = y + boxesTop(screen, width);
			int each = (width - 16 - GAP) / 2;
			for (int side = 0; side < 2; side++) {
				int bx = side == 0 ? x + 8 : x + width - 8 - each;
				boolean right = side == 1;
				graphics.text(font, Component.translatable(right ? "orbit_settings_api.list.selected" : "orbit_settings_api.list.available"), bx + 1, top - 10, Theme.MUTED, false);
				List<ListEntry> listed = listed(screen, side);
				pane(screen, side).draw(graphics, bx, top, each, boxesHeight(), listed.size(), entryHeight(), mouseX, mouseY, (i, ex, ey, w, hot) -> {
					ListEntry entry = listed.get(i);
					boolean moves = hot && !entry.isLocked();
					boolean up = right && moves && neighbour(listed, i, -1) != null;
					boolean down = right && moves && neighbour(listed, i, 1) != null;
					int arrows = up || down ? 14 : 0;
					int left = ex + 4;
					// The arrow that moves it across takes its picture's place, as in Minecraft's own list.
					boolean pictured = entry.icon() != null;
					if (moves) {
						boolean on = mouseX < ex + w - arrows;
						Theme.icon(graphics, right ? "chevron_left" : "chevron_right", left + (pictured ? 3 : 0), ey + (entryHeight() - 9) / 2, on ? Theme.accent() : Theme.MUTED);
					}
					int shift = moves && !pictured ? 12 : 0;
					drawEntry(graphics, font, entry, left + shift, ey, w - 8 - arrows - shift, !moves, false);
					if (arrows > 0) {
						int ax = ex + w - 13;
						boolean over = mouseX >= ex + w - arrows;
						boolean upper = mouseY < ey + entryHeight() / 2;
						if (up) {
							Theme.icon(graphics, "chevron_up", ax, ey + 2, over && upper ? Theme.accent() : Theme.MUTED);
						}
						if (down) {
							Theme.icon(graphics, "chevron_down", ax, ey + entryHeight() - 11, over && !upper ? Theme.accent() : Theme.MUTED);
						}
					}
				});
				if (listed.isEmpty()) {
					centered(graphics, font, Component.translatable(memory(screen).query.isBlank() ? "orbit_settings_api.list.empty" : "orbit_settings_api.search.none"), bx, top, each, boxesHeight());
				}
			}
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			if (clickSearch(screen, mouseX, mouseY, x, y, width)) {
				return;
			}
			for (int side = 0; side < 2; side++) {
				Pane pane = pane(screen, side);
				if (pane.press(mouseX, mouseY)) {
					return;
				}
				List<ListEntry> listed = listed(screen, side);
				int at = pane.at(mouseX, mouseY, listed.size());
				if (at < 0 || listed.get(at).isLocked()) {
					continue;
				}
				String id = listed.get(at).id();
				List<String> now = new ArrayList<>(selected.get());
				if (side == 0) {
					// To the top, but under what is locked there.
					int place = 0;
					while (place < now.size() && locked(now.get(place))) {
						place++;
					}
					now.add(place, id);
				} else {
					ListEntry above = neighbour(listed, at, -1);
					ListEntry below = neighbour(listed, at, 1);
					int inner = pane.width - 2 - (pane.most > 0 ? 4 : 0);
					if ((above != null || below != null) && mouseX >= pane.x + 1 + inner - 14) {
						double ey = pane.y + 1 + at * entryHeight() - Math.round(pane.scroll[1]);
						ListEntry other = mouseY < ey + entryHeight() / 2.0 ? above : below;
						if (other == null) {
							return;
						}
						java.util.Collections.swap(now, now.indexOf(id), now.indexOf(other.id()));
					} else {
						now.remove(id);
					}
				}
				setter.accept(now);
				screen.changed();
				return;
			}
		}

		private boolean locked(String id) {
			for (ListEntry entry : entries) {
				if (entry.id().equals(id)) {
					return entry.isLocked();
				}
			}
			return false;
		}
	}
}
