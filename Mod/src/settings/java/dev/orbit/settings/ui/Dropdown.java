package dev.orbit.settings.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/**
 * The list a choice opens: every value under its box (over it when there is no room), the current one marked. A click,
 * or the arrow keys and Enter, picks one; Escape or a click elsewhere closes it. Open with
 * {@link OrbitBaseScreen#openDropdown}, which draws it over everything and gives it the mouse and the keys first.
 */
public final class Dropdown {
	static final int ROW = 14;
	private static final int MOST_ROWS = 10;

	/** The box it opens from. */
	private final int x;
	private final int y;
	private final int width;
	private final int height;
	private final List<Component> values;
	private final @Nullable IntFunction<@Nullable Component> tooltip;
	private final int current;
	private final IntConsumer picked;
	private final long opened = System.nanoTime();
	/** The row under the mouse or the arrow keys, and where the mouse was (it takes over only once it moves). */
	private int marked;
	private double lastMouseX = Double.NaN;
	private double lastMouseY;
	private double scroll;
	private final SmoothScroll smooth = new SmoothScroll(() -> scroll, v -> scroll = v, null);

	Dropdown(int x, int y, int width, int height, List<Component> values, int current, @Nullable IntFunction<@Nullable Component> tooltip, IntConsumer picked) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.values = List.copyOf(values);
		this.current = current;
		this.marked = current;
		this.tooltip = tooltip;
		this.picked = picked;
	}

	/** Where the list is on a screen this big: x, y, width, height. */
	private int[] list(int screenWidth, int screenHeight) {
		Font font = Minecraft.getInstance().font;
		int wide = width;
		for (Component value : values) {
			wide = Math.max(wide, font.width(value) + 22);
		}
		wide = Math.min(wide, screenWidth - 8);
		int below = screenHeight - 4 - (y + height);
		int above = y - 4;
		int wanted = Math.min(values.size(), MOST_ROWS) * ROW + 2;
		boolean down = below >= wanted || below >= above;
		int rows = Math.max(1, Math.min(Math.min(values.size(), MOST_ROWS), ((down ? below : above) - 2) / ROW));
		int tall = rows * ROW + 2;
		return new int[] {Math.max(4, Math.min(x, screenWidth - 4 - wide)), down ? y + height - 1 : y - tall + 1, wide, tall};
	}

	private int most(int[] list) {
		return Math.max(0, values.size() * ROW - (list[3] - 2));
	}

	/** Scrolls so a row shows whole. */
	private void show(int row, int[] list) {
		double top = row * ROW;
		double bottom = top + ROW - (list[3] - 2);
		double target = smooth.target();
		smooth.to(Math.max(0, Math.min(most(list), Math.max(bottom, Math.min(top, target)))));
	}

	void draw(OrbitGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY) {
		Font font = Minecraft.getInstance().font;
		int[] list = list(screenWidth, screenHeight);
		if (Double.isNaN(lastMouseX)) {
			lastMouseX = mouseX;
			lastMouseY = mouseY;
			scroll = Math.max(0, Math.min(most(list), current * ROW - (list[3] - ROW) / 2.0));
		}
		smooth.step();
		if (mouseX != lastMouseX || mouseY != lastMouseY) {
			lastMouseX = mouseX;
			lastMouseY = mouseY;
			int over = rowAt(list, mouseX, mouseY);
			if (over >= 0) {
				marked = over;
			}
		}
		graphics.layer();
		float shown = dev.orbit.settings.impl.UiPreferences.get().menuAnimations() ? Motion.at((System.nanoTime() - opened) / 1e9f * 1.6f) : 1;
		int tall = Math.max(2, Math.round(list[3] * shown));
		int top = list[1] < y ? list[1] + list[3] - tall : list[1];
		graphics.enableScissor(list[0], top, list[0] + list[2], top + tall);
		float was = OrbitGraphics.fade(0.3f + 0.7f * shown);
		graphics.fill(list[0], list[1], list[0] + list[2], list[1] + list[3], Theme.PANEL_2 | 0xFF000000);
		for (int i = 0; i < values.size(); i++) {
			int ry = list[1] + 1 + i * ROW - (int) Math.round(scroll);
			if (ry + ROW <= list[1] || ry >= list[1] + list[3]) {
				continue;
			}
			if (i == marked) {
				graphics.fill(list[0] + 1, ry, list[0] + list[2] - 1, ry + ROW, Theme.PANEL_HOVER);
			}
			if (i == current) {
				graphics.fill(list[0] + 1, ry, list[0] + 3, ry + ROW, Theme.accent());
			}
			graphics.text(font, Theme.clip(font, values.get(i), list[2] - 18), list[0] + 7, ry + 3, i == marked || i == current ? Theme.TEXT : Theme.MUTED, false);
		}
		int track = list[3] - 2;
		bar.draw(graphics, list[0] + list[2] - 3, list[1] + 1, list[1] + 1 + track, 2, Math.max(8, track * track / Math.max(1, values.size() * ROW)), scroll, most(list),
			mouseX, mouseY);
		OrbitGraphics.endFade(was);
		graphics.disableScissor();
		graphics.outline(list[0], top, list[2], tall, Theme.BORDER_LIGHT);
		int over = rowAt(list, mouseX, mouseY);
		if (tooltip != null && over >= 0) {
			Component text = tooltip.apply(over);
			if (text != null && !text.getString().isEmpty()) {
				graphics.tooltip(font, font.split(text, 190), mouseX, mouseY);
			}
		}
	}

	private int rowAt(int[] list, double mouseX, double mouseY) {
		if (!Theme.inside(mouseX, mouseY, list[0], list[1] + 1, list[2], list[3] - 2)) {
			return -1;
		}
		int row = (int) ((mouseY - list[1] - 1 + scroll) / ROW);
		return row >= 0 && row < values.size() ? row : -1;
	}

	/** Its scroll bar, which the mouse can drag. */
	private final ScrollBar bar = new ScrollBar();

	/** A click while it is open: on the scroll bar, it takes it; on a value, what to pick; anywhere else, the list closes. */
	void click(OrbitBaseScreen screen, OrbitClick click) {
		if (bar.press(click.x(), click.y())) {
			scroll = bar.drag(click.y());
			return;
		}
		int row = rowAt(list(screen.width, screen.height), click.x(), click.y());
		screen.closeDropdown();
		if (row >= 0) {
			pick(row);
		}
	}

	private void pick(int row) {
		//? if >=26.4 {
		/*Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F, 0.25F));
		*///?} else {
		Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
		//?}
		if (row != current) {
			picked.accept(row);
		}
	}

	/** The mouse moves with a button held: whether the list's scroll bar is held (the list follows it). */
	boolean drag(double mouseY) {
		if (!bar.dragging()) {
			return false;
		}
		scroll = bar.drag(mouseY);
		return true;
	}

	void release() {
		bar.release();
	}

	void scroll(OrbitBaseScreen screen, double amount) {
		smooth.by(-amount * ROW * 2, most(list(screen.width, screen.height)));
	}

	void key(OrbitBaseScreen screen, OrbitKey key) {
		int code = key.key();
		if (code == InputConstants.KEY_DOWN || code == InputConstants.KEY_UP) {
			marked = Math.floorMod(marked + (code == InputConstants.KEY_DOWN ? 1 : -1), values.size());
			show(marked, list(screen.width, screen.height));
		} else if (code == InputConstants.KEY_RETURN || code == InputConstants.KEY_NUMPADENTER || code == InputConstants.KEY_SPACE) {
			screen.closeDropdown();
			if (marked >= 0 && marked < values.size()) {
				pick(marked);
			}
		} else if (code == InputConstants.KEY_ESCAPE || code == InputConstants.KEY_TAB) {
			screen.closeDropdown();
		}
	}
}
