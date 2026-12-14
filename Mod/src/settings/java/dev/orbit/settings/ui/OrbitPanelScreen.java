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

	/**
	 * The screen's background: its style's (Orbit's grid unless a mod chose another), or Minecraft's own behind small
	 * windows and when the player turned the grid background off.
	 */
	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		dev.orbit.settings.api.Background background = style().background();
		if (isSmallWindow() || !UiPreferences.get().gridBackground() || background.isVanilla()) {
			drawMinecraftBackground(graphics, mouseX, mouseY, partialTick);
		} else {
			float shown = backgroundShown();
			if (shown < 1) {
				// Opening: the grid fades in over what was behind (the game, or the menu's panorama).
				drawMinecraftBackground(graphics, mouseX, mouseY, partialTick);
			}
			Theme.background(graphics, width, height, shown, background);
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
