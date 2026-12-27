package dev.orbit.cosmetic.client.browser;

import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitChar;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import org.jspecify.annotations.Nullable;

/** A page open in the in-game browser. Positions and sizes are in the page's own pixels, one per pixel of the window. */
public interface WebPage {
	/** What a page plays: where its largest video is (width 0 without one), and whether it (or a sound) plays or is paused. */
	record Media(int x, int y, int width, int height, boolean playing, boolean paused) {
		static final Media NONE = new Media(0, 0, 0, 0, false, false);

		/** As the page's script tells it; {@link #NONE} when that is not what it says. */
		static Media of(String told) {
			String[] parts = told.split(",");
			try {
				int state = Integer.parseInt(parts[4]);
				return new Media(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), state == 1, state == 2);
			} catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
				return NONE;
			}
		}

		boolean any() {
			return playing || paused;
		}
	}

	/** Its address and title now (the title is empty until the page gives one). */
	String address();

	String title();

	boolean isLoading();

	boolean canGoBack();

	boolean canGoForward();

	/** Why the page could not be opened, or null. */
	@Nullable String error();

	/** A video (or the page) asked for the whole window: Escape is for the page then. */
	boolean isFullscreen();

	void open(String address);

	void back();

	void forward();

	void reload();

	void stop();

	/** Larger (1), smaller (-1) or as the page was made (0). */
	void zoom(int step);

	void resize(int width, int height);

	int width();

	int height();

	/** Draws the part of it between these fractions of its size in the rectangle; false while there is nothing to draw yet. */
	boolean draw(OrbitGraphics graphics, int x, int y, int width, int height, float u0, float u1, float v0, float v1);

	/** How often it is drawn, a second: in the background it only goes on (a video's sound). */
	void setFrameRate(int rate);

	/** What it plays, kept up to date while {@link #watchMedia} is on. */
	Media media();

	void watchMedia(boolean on);

	void play(boolean on);

	/** 0 to 1, times the page's own volume. */
	void setVolume(float volume);

	void setFocused(boolean focused);

	void mouseMoved(int x, int y);

	void mousePressed(OrbitClick click, int x, int y, boolean doubleClick);

	void mouseReleased(OrbitClick click, int x, int y);

	/** The left button alone, where Minecraft's own event is not known. */
	void leftButton(boolean down, int x, int y);

	void scrolled(int x, int y, double amount);

	void keyPressed(OrbitKey key);

	void keyReleased(OrbitKey key);

	void typed(OrbitChar character);

	/** Asks Minecraft for the mouse cursor the page wants (a hand over links). */
	void requestCursor(OrbitGraphics graphics);

	void close();
}
