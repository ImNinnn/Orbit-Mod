package dev.orbit.settings.ui;

import dev.orbit.settings.gfx.OrbitGraphics;

/**
 * A list's scroll bar that the mouse can drag: pressing the thumb takes hold of it where it was pressed, pressing the
 * track elsewhere brings the thumb's middle there, and the list follows the mouse until it is let go. The bar is thin,
 * so it can be pressed a few pixels to either side.
 * <p>
 * Drawn every frame with where it is ({@link #draw}); the screen hands it the mouse ({@link #press}, {@link #drag},
 * {@link #release}) and sets the list's scroll to what {@link #drag} gives.
 */
public final class ScrollBar {
	/** How far beside the bar a press still takes it. */
	private static final int REACH = 3;

	private int x;
	private int top;
	private int bottom;
	private int width;
	private int thumb;
	private double most;
	private double scroll;
	/** Where on the thumb the mouse holds it (pixels from its top), or NaN when it is not held. */
	private double held = Double.NaN;

	/**
	 * Draws the bar when the list does not all fit ({@code most} > 0), and keeps where it is for the mouse.
	 *
	 * @param thumb the thumb's height
	 * @param scroll how far the list is scrolled, 0 to {@code most}
	 * @param most the furthest the list scrolls
	 */
	public void draw(OrbitGraphics graphics, int x, int top, int bottom, int width, int thumb, double scroll, double most, int mouseX, int mouseY) {
		this.x = x;
		this.top = top;
		this.bottom = bottom;
		this.width = width;
		this.thumb = Math.min(thumb, bottom - top);
		this.most = most;
		this.scroll = scroll;
		if (most <= 0) {
			held = Double.NaN;
			return;
		}
		graphics.fill(x, top, x + width, bottom, Theme.PANEL_2);
		int y = thumbY();
		boolean lit = dragging() || over(mouseX, mouseY);
		graphics.fill(x, y, x + width, y + this.thumb, lit ? Theme.TEXT : Theme.BORDER_LIGHT);
	}

	private int thumbY() {
		return top + (int) Math.round((bottom - top - thumb) * Math.max(0, Math.min(1, scroll / most)));
	}

	/** Whether the mouse is on the bar (or near enough to take it). */
	public boolean over(double mouseX, double mouseY) {
		return most > 0 && mouseX >= x - REACH && mouseX < x + width + REACH && mouseY >= top && mouseY < bottom;
	}

	/** A press: whether it took the bar. Then {@link #drag} gives where the list scrolls to (at once, for a press on the track). */
	public boolean press(double mouseX, double mouseY) {
		if (!over(mouseX, mouseY)) {
			return false;
		}
		int y = thumbY();
		held = mouseY >= y && mouseY < y + thumb ? mouseY - y : thumb / 2.0;
		return true;
	}

	public boolean dragging() {
		return !Double.isNaN(held);
	}

	/** Where the list scrolls to with the mouse here, while it holds the bar. */
	public double drag(double mouseY) {
		int track = bottom - top - thumb;
		if (track <= 0) {
			return scroll;
		}
		return Math.max(0, Math.min(most, (mouseY - held - top) / track * most));
	}

	public void release() {
		held = Double.NaN;
	}
}
