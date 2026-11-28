package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.input.OrbitKey;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.screenshot.ImageClipboard;
import dev.orbit.cosmetic.client.screenshot.ScreenshotLibrary;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One screenshot, as large as it fits, with what can be done with it: edit, favourite, copy, send to friends,
 * rename, show in its folder, delete. The arrows (or the arrow keys) go to the previous and next screenshot.
 */
public final class ScreenshotViewScreen extends OrbitScreen {
	private static final int BAR = 26;

	private ScreenshotLibrary.Shot shot;
	private EditBox nameBox;

	public ScreenshotViewScreen(@Nullable Screen parent, ScreenshotLibrary.Shot shot) {
		super(Component.literal(shot.name()), parent);
		this.shot = shot;
	}

	/** The viewer of a screenshot or a video. */
	public static void open(@Nullable Screen parent, ScreenshotLibrary.Shot shot) {
		Compat.setScreen(shot.isVideo() ? new VideoViewScreen(parent, shot) : new ScreenshotViewScreen(parent, shot));
	}

	/** The editor of a screenshot or a video. */
	public static void edit(@Nullable Screen parent, ScreenshotLibrary.Shot shot) {
		if (shot.isVideo()) {
			VideoEditScreen.open(parent, shot);
		} else {
			Compat.setScreen(new ScreenshotEditScreen(parent, shot));
		}
	}

	/** The screenshot or video before (-1) or after (1) this one, newest first; null at the ends. */
	static ScreenshotLibrary.@Nullable Shot next(ScreenshotLibrary.Shot shot, int direction) {
		List<ScreenshotLibrary.Shot> all = OrbitClient.get().screenshots().list();
		for (int i = 0; i < all.size(); i++) {
			if (all.get(i).path().equals(shot.path())) {
				return i + direction >= 0 && i + direction < all.size() ? all.get(i + direction) : null;
			}
		}
		return null;
	}

	/** Sends a screenshot or video to friends: opens the friend picker (with a message). */
	public static void send(@Nullable Screen parent, ScreenshotLibrary.Shot shot) {
		if (shot.isVideo()) {
			VideoFitScreen.check(parent, shot, fitting -> dev.orbit.cosmetic.client.social.ShareScreen.screenshot(parent, fitting));
		} else {
			dev.orbit.cosmetic.client.social.ShareScreen.screenshot(parent, shot);
		}
	}

	@Override
	protected void init() {
		backButton(6, 5);
		nameBox = new EditBox(font, width / 2 - 90, 9, 180, 12, Component.translatable("orbit_cosmetic.screenshots.name"));
		nameBox.setBordered(false);
		nameBox.setTextColor(Theme.TEXT);
		nameBox.setMaxLength(100);
		nameBox.setValue(shot.stem());
		addRenderableWidget(nameBox);

		int y = height - BAR + 4;
		String[] actions = {"edit", "favorite", "copy", "send", "folder", "trash"};
		int size = 18;
		int total = actions.length * (size + 4) - 4;
		int x = (width - total) / 2;
		for (String action : actions) {
			String icon = action.equals("favorite") ? (shot.favorite() ? "heart" : "heart_empty") : action;
			FlatButton button = addRenderableWidget(FlatButton.icon(x, y, size, icon, Component.translatable("orbit_cosmetic.screenshots.action." + action
				+ (action.equals("favorite") && shot.favorite() ? ".remove" : "")), action.equals("trash") ? FlatButton.Style.DANGER : FlatButton.Style.SECONDARY, b -> act(action)));
			if (action.equals("favorite") && shot.favorite()) {
				button.iconColor(Theme.RED);
			}
			x += size + 4;
		}
		addRenderableWidget(FlatButton.icon(8, height / 2 - 9, 18, "chevron_left", Component.translatable("orbit_cosmetic.screenshots.previous"), FlatButton.Style.SECONDARY,
			b -> step(-1)));
		addRenderableWidget(FlatButton.icon(width - 26, height / 2 - 9, 18, "chevron_right", Component.translatable("orbit_cosmetic.screenshots.next"), FlatButton.Style.SECONDARY,
			b -> step(1)));
	}

	private void act(String action) {
		ScreenshotLibrary library = orbit().screenshots();
		switch (action) {
			case "edit" -> Compat.setScreen(new ScreenshotEditScreen(this, shot));
			case "favorite" -> {
				shot = library.toggleFavorite(shot);
				rebuildWidgets();
			}
			case "copy" -> ImageClipboard.copy(shot.path());
			case "send" -> send(this, shot);
			case "folder" -> Compat.openPath(shot.path().getParent());
			case "trash" -> Compat.setScreen(new ConfirmScreen(yes -> {
				if (yes && library.delete(shot)) {
					onClose();
				} else {
					Compat.setScreen(this);
				}
			}, Component.translatable("orbit_cosmetic.screenshots.delete.title"), Component.translatable("orbit_cosmetic.screenshots.delete.text", shot.name())));
			default -> {
			}
		}
	}

	/** Shows the previous (-1) or next (1) screenshot of the same tab, newest first. */
	private void step(int direction) {
		rename();
		ScreenshotLibrary.Shot next = next(shot, direction);
		if (next != null && next.isVideo()) {
			open(parent, next);
		} else if (next != null) {
			shot = next;
			rebuildWidgets();
		}
	}

	/** Applies an edited name. */
	private void rename() {
		if (nameBox != null) {
			shot = orbit().screenshots().rename(shot, nameBox.getValue());
		}
	}

	@Override
	public boolean keyPressed(OrbitKey event) {
		if (!nameBox.isFocused() && (event.key() == InputConstants.KEY_LEFT || event.key() == InputConstants.KEY_RIGHT)) {
			step(event.key() == InputConstants.KEY_LEFT ? -1 : 1);
			return true;
		}
		if (nameBox.isFocused() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			rename();
			nameBox.setFocused(false);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		rename();
		super.onClose();
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, width, BAR, Theme.PANEL);
		graphics.fill(0, BAR - 1, width, BAR, Theme.BORDER);
		graphics.fill(0, height - BAR, width, height, Theme.PANEL);
		graphics.fill(0, height - BAR, width, height - BAR + 1, Theme.BORDER);
		ScreenshotLibrary.Thumbnail image = orbit().screenshots().thumbnail(shot.path(), 2048);
		if (image != null) {
			int areaW = width - 80;
			int areaH = height - BAR * 2 - 16;
			float scale = Math.min(areaW / (float) image.width(), areaH / (float) image.height());
			int w = Math.round(image.width() * scale);
			int h = Math.round(image.height() * scale);
			int x = (width - w) / 2;
			int y = BAR + 8 + (areaH - h) / 2;
			graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.BORDER);
			graphics.image(image.id(), x, y, x + w, y + h, 0, 1, 0, 1);
		}
		graphics.outline(width / 2 - 94, 5, 188, 16, nameBox.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
