package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.gui.ui.Widgets;
import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.input.OrbitClick;
import dev.orbit.cosmetic.client.input.OrbitKey;
import dev.orbit.cosmetic.client.screenshot.ImageClipboard;
import dev.orbit.cosmetic.client.screenshot.ScreenshotLibrary;
import dev.orbit.cosmetic.client.video.PlayerControls;
import dev.orbit.cosmetic.client.video.VideoPlayer;
import dev.orbit.cosmetic.client.video.VideoTools;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * One video, played as large as it fits, with what can be done with it: edit, favourite, copy, send to friends, open
 * in the system's player, show in its folder, rename, delete. Space plays and pauses, the arrow keys go to the
 * previous and next screenshot or video.
 */
public final class VideoViewScreen extends OrbitScreen {
	private static final int BAR = 26;
	private ScreenshotLibrary.Shot shot;
	/** A video of a chat: what is not the player's own file cannot be renamed, edited, moved or deleted. */
	private final boolean received;
	private @Nullable VideoPlayer player;
	private @Nullable PlayerControls controls;
	private EditBox nameBox;
	private final int[] area = new int[4];

	public VideoViewScreen(@Nullable Screen parent, ScreenshotLibrary.Shot shot) {
		this(parent, shot, false);
	}

	public VideoViewScreen(@Nullable Screen parent, ScreenshotLibrary.Shot shot, boolean received) {
		super(Component.literal(shot.name()), parent);
		this.shot = shot;
		this.received = received;
	}

	@Override
	public boolean isPrivate() {
		return received;
	}

	@Override
	protected void init() {
		backButton(6, 5);
		nameBox = new EditBox(font, width / 2 - 90, 9, 180, 12, Component.translatable("orbit_cosmetic.screenshots.name"));
		nameBox.setBordered(false);
		nameBox.setTextColor(Theme.TEXT);
		nameBox.setMaxLength(100);
		nameBox.setValue(shot.stem());
		Widgets.setVisible(nameBox, !received);
		addRenderableWidget(nameBox);
		String[] actions = received ? new String[] {"download", "copy", "play", "folder"} : new String[] {"edit", "favorite", "copy", "send", "play", "folder", "trash"};
		int size = 18;
		int x = (width - (actions.length * (size + 4) - 4)) / 2;
		for (String action : actions) {
			String icon = action.equals("favorite") ? shot.favorite() ? "heart" : "heart_empty" : action.equals("play") ? "popout" : action;
			FlatButton button = addRenderableWidget(FlatButton.icon(x, height - BAR + 4, size, icon, Component.translatable("orbit_cosmetic.screenshots.action."
				+ (action.equals("favorite") && shot.favorite() ? "favorite.remove" : action)), action.equals("trash") ? FlatButton.Style.DANGER : FlatButton.Style.SECONDARY,
				b -> act(action)));
			if (action.equals("favorite") && shot.favorite()) {
				button.iconColor(Theme.RED);
			}
			x += size + 4;
		}
		if (!received) {
			addRenderableWidget(FlatButton.icon(8, height / 2 - 9, 18, "chevron_left", Component.translatable("orbit_cosmetic.screenshots.previous"), FlatButton.Style.SECONDARY,
				b -> step(-1)));
			addRenderableWidget(FlatButton.icon(width - 26, height / 2 - 9, 18, "chevron_right", Component.translatable("orbit_cosmetic.screenshots.next"),
				FlatButton.Style.SECONDARY, b -> step(1)));
		}
		if (VideoTools.ffmpeg() == null) {
			addRenderableWidget(new FlatButton(width / 2 - 70, height / 2 + 10, 140, 18, Component.translatable("orbit_cosmetic.video.get"), "download", FlatButton.Style.PRIMARY,
				b -> VideoTools.need(() -> {
					if (Compat.screen() == this) {
						load();
						rebuildWidgets();
					}
				})));
		} else if (player == null) {
			load();
		}
	}

	@Nullable Screen openedFrom() {
		return parent;
	}

	private void load() {
		unload();
		player = new VideoPlayer(shot.path(), 1280, false);
		player.play();
		controls = new PlayerControls(player);
	}

	private void unload() {
		if (player != null) {
			player.close();
		}
		player = null;
		controls = null;
	}

	private void act(String action) {
		ScreenshotLibrary library = orbit().screenshots();
		switch (action) {
			case "edit" -> {
				rename();
				VideoEditScreen.open(this, shot);
			}
			case "favorite" -> {
				// The file moves: nothing may have it open (Windows).
				unload();
				shot = library.toggleFavorite(shot);
				rebuildWidgets();
			}
			case "copy" -> ImageClipboard.copy(shot.path());
			case "send" -> ScreenshotViewScreen.send(this, shot);
			case "play" -> {
				if (player != null) {
					player.pause();
				}
				Compat.openPath(shot.path());
			}
			case "folder" -> Compat.openPath(shot.path().getParent());
			case "download" -> keep();
			case "trash" -> Compat.setScreen(new ConfirmScreen(yes -> {
				if (yes) {
					unload();
					if (library.delete(shot)) {
						Compat.setScreen(parent);
						return;
					}
				}
				Compat.setScreen(this);
			}, Component.translatable("orbit_cosmetic.screenshots.delete.video"), Component.translatable("orbit_cosmetic.screenshots.delete.text", shot.name())));
			default -> {
			}
		}
	}

	/** Keeps a friend's video among the player's own. */
	private void keep() {
		java.nio.file.Path from = shot.path();
		java.nio.file.Path folder = orbit().screenshots().videos();
		net.minecraft.util.Util.ioPool().execute(() -> {
			try {
				java.nio.file.Files.createDirectories(folder);
				java.nio.file.Path kept = java.nio.file.Files.copy(from, ScreenshotLibrary.unique(folder, shot.name()));
				dev.orbit.cosmetic.client.Notifications.success(Component.translatable("orbit_cosmetic.video.kept"), Component.literal(kept.getFileName().toString()));
			} catch (java.io.IOException e) {
				dev.orbit.cosmetic.client.Notifications.error(Component.translatable("orbit_cosmetic.screenshots.failed"), Component.literal(String.valueOf(e.getMessage())));
			}
		});
	}

	private void step(int direction) {
		rename();
		ScreenshotLibrary.Shot next = ScreenshotViewScreen.next(shot, direction);
		if (next != null && next.isVideo()) {
			shot = next;
			unload();
			rebuildWidgets();
		} else if (next != null) {
			ScreenshotViewScreen.open(parent, next);
		}
	}

	/** Applies an edited name. */
	private void rename() {
		if (nameBox == null || received || ScreenshotLibrary.cleanName(nameBox.getValue()).equals(shot.stem())) {
			return;
		}
		unload();
		shot = orbit().screenshots().rename(shot, nameBox.getValue());
	}

	@Override
	public boolean keyPressed(OrbitKey event) {
		if (!nameBox.isFocused()) {
			if (event.key() == InputConstants.KEY_LEFT || event.key() == InputConstants.KEY_RIGHT) {
				if (!received) {
					step(event.key() == InputConstants.KEY_LEFT ? -1 : 1);
				}
				return true;
			}
			if (event.key() == InputConstants.KEY_SPACE && player != null && !(getFocused() instanceof FlatButton)) {
				player.toggle();
				return true;
			}
		} else if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			rename();
			nameBox.setFocused(false);
			rebuildWidgets();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		if (controls != null && controls.click(event.x(), event.y())) {
			setFocused(null);
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (player != null && Theme.inside(event.x(), event.y(), area[0], area[1], area[2], area[3])) {
			setFocused(null);
			player.toggle();
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(OrbitClick event, double dx, double dy) {
		return controls != null && controls.drag(event.x()) || super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(OrbitClick event) {
		if (controls != null) {
			controls.release();
		}
		return super.mouseReleased(event);
	}

	@Override
	public void removed() {
		unload();
		super.removed();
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
		int areaW = width - 80;
		int areaH = height - BAR * 2 - 16 - PlayerControls.HEIGHT - 4;
		Identifier frame = player == null ? null : player.frame();
		if (frame != null) {
			float scale = Math.min(areaW / (float) player.width(), areaH / (float) player.height());
			int w = Math.round(player.width() * scale);
			int h = Math.round(player.height() * scale);
			int x = (width - w) / 2;
			int y = BAR + 8 + (areaH - h) / 2;
			area[0] = x;
			area[1] = y;
			area[2] = w;
			area[3] = h;
			graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.BORDER);
			graphics.image(frame, x, y, x + w, y + h, 0, 1, 0, 1);
			controls.draw(graphics, font, (width - areaW) / 2, height - BAR - 8 - PlayerControls.HEIGHT, areaW, mouseX, mouseY);
		} else {
			Component text = VideoTools.ffmpeg() == null ? Component.translatable("orbit_cosmetic.video.needs_ffmpeg")
				: Component.translatable(player != null && player.failed() ? "orbit_cosmetic.video.unreadable" : "orbit_cosmetic.screenshots.loading");
			graphics.centeredText(font, text, width / 2, height / 2 - 4, Theme.MUTED);
		}
		if (received) {
			graphics.centeredText(font, title, width / 2, 9, Theme.TEXT);
		} else {
			graphics.outline(width / 2 - 94, 5, 188, 16, nameBox.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
