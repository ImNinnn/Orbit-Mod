package dev.orbit.settings.ui;

import dev.orbit.settings.impl.UiPreferences;
import dev.orbit.settings.impl.UiCompat;
import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A screen in Orbit's style: the grid background, and Escape returns to the screen it was opened from. It draws in
 * {@link #draw} and {@link #drawBackground} (see {@link OrbitBaseScreen}).
 */
public abstract class OrbitPanelScreen extends OrbitBaseScreen {
	protected final @Nullable Screen parent;

	protected OrbitPanelScreen(Component title, @Nullable Screen parent) {
		super(title);
		this.parent = parent;
	}

	/**
	 * The panel of Orbit's big screens (the wardrobe, Social, Screenshots), as x, y, width and height: at most
	 * 720 by 400, centred, with room on its left for the back button.
	 */
	protected int[] panel() {
		int w = Math.min(width - 40, 720);
		int h = Math.min(height - 16, 400);
		int x = Math.max(30, (width - w) / 2);
		return new int[] {x, (height - h) / 2, Math.min(w, width - x - 8), h};
	}

	/**
	 * Small windows (the host window, statistics, dialogs) sit on Minecraft's own menu background (the blurred
	 * world or panorama) instead of Orbit's grid.
	 */
	protected boolean isSmallWindow() {
		return false;
	}

	/** How long the background takes to fade into another's when switching in place (another mod's settings). */
	private static final float BACKGROUND_FADE_SECONDS = 0.3f;
	/** The background the next screen fades in from (see {@link #fadeBackgroundIntoNext}), or null. */
	private static dev.orbit.settings.api.@Nullable Background handedOver;
	private static long handedOverAt;
	/** This screen's: the background it fades in from, and since when. */
	private dev.orbit.settings.api.@Nullable Background fadingFrom;
	private long fadeStartedAt;

	/**
	 * The next screen fades in from this one's background instead of showing its own at once: for a switch in place,
	 * such as to another mod's settings with another background.
	 */
	protected final void fadeBackgroundIntoNext() {
		handedOver = UiPreferences.get().menuAnimations() ? shownBackground() : null;
		handedOverAt = System.nanoTime();
	}

	@Override
	public void added() {
		super.added();
		// (Only right after: a screen of another kind may have come in between.)
		fadeStartedAt = System.nanoTime();
		fadingFrom = fadeStartedAt - handedOverAt < 250_000_000L ? handedOver : null;
		handedOver = null;
	}

	/** The background this screen shows: its style's, or Minecraft's own (see {@link #drawBackground}). */
	private dev.orbit.settings.api.Background shownBackground() {
		dev.orbit.settings.api.Background background = style().background();
		return isSmallWindow() || !UiPreferences.get().gridBackground() || background.isVanilla() ? dev.orbit.settings.api.Background.vanilla() : background;
	}

	private static boolean sameLook(dev.orbit.settings.api.Background a, dev.orbit.settings.api.Background b) {
		return a.isVanilla() ? b.isVanilla() : !b.isVanilla() && a.color() == b.color() && a.gridAsked() == b.gridAsked();
	}

	/**
	 * The screen's background: its style's (Orbit's grid unless a mod chose another), or Minecraft's own behind small
	 * windows and when the player turned the grid background off. Switched to from another background in place, it
	 * fades in over that one.
	 */
	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		dev.orbit.settings.api.Background background = shownBackground();
		dev.orbit.settings.api.Background from = fadingFrom;
		float switched = 1;
		if (from != null) {
			float t = Math.min(1, (System.nanoTime() - fadeStartedAt) / 1e9f / BACKGROUND_FADE_SECONDS);
			switched = t * (2 - t);
			if (t >= 1 || sameLook(from, background)) {
				fadingFrom = from = null;
				switched = 1;
			}
		}
		// Opening: the grid fades in over what was behind (the game, or the menu's panorama).
		float shown = backgroundShown();
		if (background.isVanilla() || shown < 1 || (from != null && from.isVanilla())) {
			drawMinecraftBackground(graphics, mouseX, mouseY, partialTick);
		}
		if (from != null && !from.isVanilla()) {
			// The old one stays under the new one as it comes, or fades out over Minecraft's own.
			Theme.background(graphics, width, height, background.isVanilla() ? 1 - switched : 1, from);
		}
		if (!background.isVanilla()) {
			Theme.background(graphics, width, height, shown * switched, background);
		}
		contentBegins(graphics);
	}

	@Override
	public void onClose() {
		goingBack();
		UiCompat.setScreen(parent);
	}

	@Override
	protected boolean animatesOpening() {
		return !isSmallWindow();
	}

	@Override
	protected int contentTop() {
		return panel()[1];
	}

	@Override
	protected int[] contentSpan() {
		int[] panel = panel();
		return new int[] {panel[0], panel[2]};
	}

	/** A titled panel header: the title, and a back button when there is somewhere to go back to. */
	protected FlatButton backButton(int x, int y) {
		return addRenderableWidget(FlatButton.icon(x, y, 16, "back", Component.translatable("gui.back"), FlatButton.Style.SECONDARY, b -> onClose()));
	}
}
