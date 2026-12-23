package dev.orbit.cosmetic.client.gui.keyboard;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.ScrollBar;
import dev.orbit.settings.ui.SmoothScroll;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The menu of a key on the keyboard: what is bound to it (a click takes it off), and every other binding to put on it
 * instead of where it is now, with a search field.
 */
public final class KeyBindScreen extends OrbitScreen {
	private static final int ROW = 15;

	/** A line of the list: a heading (no binding), or a binding, on this key already or not. */
	private record Row(Component text, @Nullable KeyMapping mapping, boolean here) {
	}

	private final InputConstants.Key key;
	private final List<Row> rows = new ArrayList<>();
	private final ScrollBar bar = new ScrollBar();
	private double scroll;
	private final SmoothScroll smooth = smoothScroll(() -> scroll, v -> scroll = v);
	private EditBox search;
	private String searched = "";

	public KeyBindScreen(Screen parent, InputConstants.Key key) {
		super(Component.translatable("orbit_cosmetic.keyboard.key", key.getDisplayName()), parent);
		this.key = key;
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	@Override
	protected int[] panel() {
		int w = Math.min(width - 20, 300);
		int h = Math.min(height - 20, 280);
		return new int[] {(width - w) / 2, (height - h) / 2, w, h};
	}

	private int listTop() {
		return panel()[1] + 46;
	}

	private int listBottom() {
		return panel()[1] + panel()[3] - 32;
	}

	private double most() {
		return Math.max(0, rows.size() * ROW - (listBottom() - listTop()));
	}

	@Override
	protected void init() {
		int[] panel = panel();
		search = new EditBox(font, panel[0] + 12, panel[1] + 28, panel[2] - 24, 10, Component.translatable("orbit_cosmetic.keyboard.search"));
		search.setBordered(false);
		search.setMaxLength(64);
		search.setTextColor(Theme.TEXT);
		search.setValue(searched);
		search.setResponder(text -> {
			searched = text;
			scroll = 0;
			fill();
		});
		addRenderableWidget(search);
		setInitialFocus(search);
		addRenderableWidget(new FlatButton(panel[0] + panel[2] - 88, panel[1] + panel[3] - 26, 80, 18, CommonComponents.GUI_DONE, null, FlatButton.Style.PRIMARY,
			b -> onClose()));
		fill();
	}

	private void fill() {
		rows.clear();
		KeyMapping[] all = minecraft.options.keyMappings.clone();
		// (Minecraft's own order: by category, then by name.)
		Arrays.sort(all);
		List<KeyMapping> here = Arrays.stream(all).filter(mapping -> !mapping.isUnbound() && KeyBindings.key(mapping).equals(key)).toList();
		if (!here.isEmpty()) {
			rows.add(new Row(Component.translatable("orbit_cosmetic.keyboard.on_key"), null, true));
			here.forEach(mapping -> rows.add(new Row(KeyBindings.name(mapping), mapping, true)));
		}
		String wanted = searched.trim().toLowerCase(Locale.ROOT);
		String category = null;
		for (KeyMapping mapping : all) {
			Component name = KeyBindings.name(mapping);
			Component heading = KeyBindings.category(mapping);
			if (here.contains(mapping) || !(name.getString() + " " + heading.getString()).toLowerCase(Locale.ROOT).contains(wanted)) {
				continue;
			}
			if (!heading.getString().equals(category)) {
				category = heading.getString();
				rows.add(new Row(heading, null, false));
			}
			rows.add(new Row(name, mapping, false));
		}
		scroll = Clamp.clamp(scroll, 0, most());
	}

	private @Nullable Row rowAt(double mouseX, double mouseY) {
		int[] panel = panel();
		if (!Theme.inside(mouseX, mouseY, panel[0] + 8, listTop(), panel[2] - 22, listBottom() - listTop())) {
			return null;
		}
		int index = (int) ((mouseY - listTop() + scroll) / ROW);
		return index >= 0 && index < rows.size() && rows.get(index).mapping() != null ? rows.get(index) : null;
	}

	@Override
	public boolean mouseClicked(OrbitClick click, boolean doubleClick) {
		if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			if (bar.press(click.x(), click.y())) {
				scroll = bar.drag(click.y());
				return true;
			}
			Row row = rowAt(click.x(), click.y());
			if (row != null) {
				KeyBindings.clickSound();
				if (row.here()) {
					KeyBindings.bind(row.mapping(), InputConstants.UNKNOWN);
					fill();
				} else {
					KeyBindings.bind(row.mapping(), key);
					onClose();
				}
				return true;
			}
		}
		return super.mouseClicked(click, doubleClick);
	}

	@Override
	public boolean mouseDragged(OrbitClick click, double dx, double dy) {
		if (bar.dragging()) {
			scroll = bar.drag(click.y());
			return true;
		}
		return super.mouseDragged(click, dx, dy);
	}

	@Override
	public boolean mouseReleased(OrbitClick click) {
		bar.release();
		return super.mouseReleased(click);
	}

	@Override
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		smooth.by(-scrollY * ROW * 2, most());
		return true;
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] panel = panel();
		Theme.panel(graphics, panel[0], panel[1], panel[2], panel[3]);
		graphics.fill(panel[0], panel[1], panel[0] + 2, panel[1] + panel[3], Theme.RED);
		graphics.text(font, title, panel[0] + 8, panel[1] + 8, Theme.TEXT, false);
		graphics.fill(panel[0] + 8, panel[1] + 23, panel[0] + panel[2] - 8, panel[1] + 41, Theme.PANEL_2);
		graphics.outline(panel[0] + 8, panel[1] + 23, panel[2] - 16, 18, search.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
		if (searched.isEmpty()) {
			graphics.text(font, search.getMessage(), panel[0] + 16, panel[1] + 28, Theme.FAINT, false);
		}
		int x = panel[0] + 8;
		int w = panel[2] - 22;
		Row under = bar.dragging() ? null : rowAt(mouseX, mouseY);
		graphics.enableScissor(x, listTop(), x + w, listBottom());
		for (int i = 0; i < rows.size(); i++) {
			int y = listTop() + i * ROW - (int) Math.round(scroll);
			if (y + ROW <= listTop() || y >= listBottom()) {
				continue;
			}
			Row row = rows.get(i);
			if (row.mapping() == null) {
				graphics.text(font, row.text(), x + 2, y + 5, Theme.RED, false);
				continue;
			}
			if (row == under) {
				graphics.fill(x, y, x + w, y + ROW - 1, Theme.PANEL_HOVER);
			}
			int right = x + w - 4;
			if (row.here()) {
				Theme.icon(graphics, "close", right - 9, y + 3, row == under ? Theme.TEXT : Theme.MUTED);
				right -= 14;
			} else if (!row.mapping().isUnbound()) {
				// Where it is now: picking it moves it here.
				Component now = row.mapping().getTranslatedKeyMessage();
				int most = w / 3;
				int nowWidth = Math.min(most, font.width(now));
				graphics.text(font, Theme.clip(font, now, most), right - nowWidth, y + 4, Theme.MUTED, false);
				right -= nowWidth + 6;
			}
			graphics.text(font, Theme.clip(font, row.text(), right - x - 6), x + 6, y + 4, Theme.TEXT, false);
		}
		graphics.disableScissor();
		if (rows.isEmpty()) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.keyboard.none"), width / 2, listTop() + 8, Theme.MUTED);
		}
		int track = listBottom() - listTop();
		bar.draw(graphics, panel[0] + panel[2] - 11, listTop(), listBottom(), 3, Math.max(12, track * track / Math.max(track, rows.size() * ROW)), scroll, most(),
			mouseX, mouseY);
		Component hint = Component.translatable(under == null || !under.here() ? "orbit_cosmetic.keyboard.pick" : "orbit_cosmetic.keyboard.unbind");
		graphics.text(font, Theme.clip(font, hint, panel[2] - 104), panel[0] + 8, panel[1] + panel[3] - 21, Theme.FAINT, false);
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
