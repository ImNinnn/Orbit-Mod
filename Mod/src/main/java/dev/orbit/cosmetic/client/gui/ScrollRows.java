package dev.orbit.cosmetic.client.gui;

import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.gui.components.AbstractWidget;

import java.util.ArrayList;
import java.util.List;

/**
 * The list of an editor tab (see EditorScreen): rows of widgets that scroll with the mouse wheel
 * when there are more than fit. The widgets move with the list, and only the rows wholly inside it show and take
 * clicks, so nothing is drawn over the header or the footer. Made once per screen; {@link #start} at every layout
 * keeps where the list was scrolled to.
 */
final class ScrollRows {
	private final int rowHeight;
	private int top;
	private int bottom;
	private int count;
	/** How far down the list is scrolled, in pixels (moved by the screen's SmoothScroll). */
	double scroll;
	private final List<AbstractWidget> widgets = new ArrayList<>();
	private final List<Integer> rowOf = new ArrayList<>();

	ScrollRows(int rowHeight) {
		this.rowHeight = rowHeight;
	}

	/** A new layout: the list goes from {@code top} to {@code bottom}; its rows follow ({@link #next}, {@link #finish}). */
	void start(int top, int bottom) {
		this.top = top;
		this.bottom = bottom;
		count = 0;
		widgets.clear();
		rowOf.clear();
	}

	/** One more row at the end; its number. */
	int next() {
		return count++;
	}

	/** Every row is there: the list stays where it was scrolled to, or at its new end. */
	void finish() {
		scroll = Math.max(0, Math.min(scroll, max()));
		place();
	}

	int top() {
		return top;
	}

	int bottom() {
		return bottom;
	}

	/** Where a row is drawn now. */
	int y(int row) {
		return top + row * rowHeight - (int) Math.round(scroll);
	}

	/** Whether a row is wholly inside the list (its widgets show, its text is drawn). */
	boolean shown(int row) {
		int y = y(row);
		return y >= top && y + rowHeight - 4 <= bottom;
	}

	/** A widget of a row, placed at the row's y. */
	<T extends AbstractWidget> T add(int row, T widget) {
		widgets.add(widget);
		rowOf.add(row);
		place(widget, row);
		return widget;
	}

	/** Moves the widgets to where their rows are now (after a scroll). */
	void place() {
		for (int i = 0; i < widgets.size(); i++) {
			place(widgets.get(i), rowOf.get(i));
		}
	}

	private void place(AbstractWidget widget, int row) {
		widget.setY(y(row));
		dev.orbit.settings.ui.Widgets.setVisible(widget, shown(row));
	}

	/** The furthest the list scrolls: in whole rows, so the top row is never cut off (and hidden) at the end. */
	double max() {
		int over = count * rowHeight - (bottom - top);
		return over <= 0 ? 0 : (double) ((over + rowHeight - 1) / rowHeight) * rowHeight;
	}

	boolean contains(double x, double y, int left, int right) {
		return x >= left && x < right && y >= top && y < bottom;
	}

	/**
	 * A group's path (BODY > tail > tail_end) cut at the start when it is too wide, so the group's own name always
	 * shows: "…tail > tail_end".
	 */
	static String tail(net.minecraft.client.gui.Font font, String text, int width) {
		if (font.width(text) <= width) {
			return text;
		}
		int from = 0;
		while (from < text.length() - 1 && font.width("…" + text.substring(from)) > width) {
			from++;
		}
		return "…" + text.substring(from);
	}

	private final dev.orbit.settings.ui.ScrollBar bar = new dev.orbit.settings.ui.ScrollBar();

	/** A thin scroll bar at {@code x} when the rows do not all fit; it can be dragged ({@link #press}, {@link #drag}). */
	void drawBar(OrbitGraphics graphics, int x, int mouseX, int mouseY) {
		int height = bottom - top;
		int content = Math.max(1, count * rowHeight);
		bar.draw(graphics, x, top, bottom, 2, Math.max(16, height * height / content), scroll, max(), mouseX, mouseY);
	}

	/** A press: whether it took the scroll bar (the list moves to the mouse at once). */
	boolean press(double mouseX, double mouseY) {
		if (!bar.press(mouseX, mouseY)) {
			return false;
		}
		drag(mouseY);
		return true;
	}

	/** While the bar is held: the list follows the mouse. Whether it is held. */
	boolean drag(double mouseY) {
		if (!bar.dragging()) {
			return false;
		}
		scroll = bar.drag(mouseY);
		place();
		return true;
	}

	void release() {
		bar.release();
	}
}
