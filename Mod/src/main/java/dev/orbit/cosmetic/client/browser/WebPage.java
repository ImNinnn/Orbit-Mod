package dev.orbit.cosmetic.client.browser;

import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitChar;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import org.jspecify.annotations.Nullable;

/** A page open in the in-game browser. Positions and sizes are in the page's own pixels, one per pixel of the window. */
public interface WebPage {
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

	/** Draws it in the rectangle; false while there is nothing to draw yet. */
	boolean draw(OrbitGraphics graphics, int x, int y, int width, int height);

	/** Shown now: drawn often. Otherwise it only goes on in the background (a video's sound). */
	void setShown(boolean shown);

	void setFocused(boolean focused);

	void mouseMoved(int x, int y);

	void mousePressed(OrbitClick click, int x, int y, boolean doubleClick);

	void mouseReleased(OrbitClick click, int x, int y);

	void scrolled(int x, int y, double amount);

	void keyPressed(OrbitKey key);

	void keyReleased(OrbitKey key);

	void typed(OrbitChar character);

	/** Asks Minecraft for the mouse cursor the page wants (a hand over links). */
	void requestCursor(OrbitGraphics graphics);

	void close();
}
