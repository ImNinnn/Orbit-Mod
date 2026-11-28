package dev.orbit.cosmetic.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.input.OrbitClick;
import dev.orbit.cosmetic.client.input.OrbitKey;
import dev.orbit.cosmetic.client.screenshot.ScreenshotLibrary;
import dev.orbit.cosmetic.client.video.VideoPlayer;
import dev.orbit.cosmetic.client.video.VideoTask;
import dev.orbit.cosmetic.client.video.VideoTools;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.common.video.VideoEdit;
import dev.orbit.cosmetic.common.video.VideoInfo;
import dev.orbit.cosmetic.common.video.VideoJobs;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Edits a video: trim it with the handles at the ends of its timeline, crop it with the handles on its corners and
 * sides, turn it, silence it, rename it. Saving writes a copy, or (asked first) replaces the original.
 */
public final class VideoEditScreen extends OrbitScreen {
	private static final int BAR = 26;
	private static final int HANDLE = 6;
	/** The shortest part that can be kept. */
	private static final long SHORTEST = 200;

	private enum Drag { NONE, START, END, SEEK, CROP }

	private final ScreenshotLibrary.Shot shot;
	private @Nullable VideoPlayer player;
	private long from;
	private long to = -1;
	/** The kept part of the turned picture: x0, y0, x1, y1, each 0 to 1. */
	private final double[] crop = {0, 0, 1, 1};
	private int turns;
	private boolean mute;
	private EditBox nameBox;
	private Drag drag = Drag.NONE;
	private int handle;
	private @Nullable VideoTask saving;

	private VideoEditScreen(@Nullable Screen parent, ScreenshotLibrary.Shot shot) {
		super(Component.translatable("orbit_cosmetic.video.edit.title"), parent);
		this.shot = shot;
	}

	/** Opens the editor, once ffmpeg is there. */
	public static void open(@Nullable Screen parent, ScreenshotLibrary.Shot shot) {
		VideoTools.need(() -> Compat.setScreen(new VideoEditScreen(parent, shot)));
	}

	private @Nullable VideoInfo info() {
		return player == null ? null : player.info();
	}

	private long end() {
		VideoInfo info = info();
		return info == null ? 0 : to < 0 ? info.millis() : to;
	}

	@Override
	protected void init() {
		if (player == null && saving == null) {
			player = new VideoPlayer(shot.path(), 1280, false);
			player.loop(true);
		}
		backButton(6, 5);
		String name = nameBox != null ? nameBox.getValue() : Component.translatable("orbit_cosmetic.screenshots.edit.copy_name", shot.stem()).getString();
		nameBox = new EditBox(font, width / 2 - 90, 9, 180, 12, Component.translatable("orbit_cosmetic.screenshots.name"));
		nameBox.setBordered(false);
		nameBox.setTextColor(Theme.TEXT);
		nameBox.setMaxLength(100);
		nameBox.setValue(name);
		addRenderableWidget(nameBox);
		int y = height - 24;
		if (saving != null) {
			addRenderableWidget(new FlatButton(width - 88, y, 80, 18, Component.translatable("gui.cancel"), "close", FlatButton.Style.SECONDARY, b -> {
				saving.cancel();
				saving = null;
				rebuildWidgets();
			}));
			return;
		}
		Component save = Component.translatable("orbit_cosmetic.screenshots.edit.save");
		Component replace = Component.translatable("orbit_cosmetic.video.edit.replace");
		int saveW = font.width(save) + 30;
		int replaceW = font.width(replace) + 14;
		addRenderableWidget(new FlatButton(width - 8 - saveW, y, saveW, 18, save, "check", FlatButton.Style.PRIMARY, b -> save(false)));
		addRenderableWidget(new FlatButton(width - 12 - saveW - replaceW, y, replaceW, 18, replace, null, FlatButton.Style.SECONDARY, b -> Compat.setScreen(new ConfirmScreen(yes -> {
			Compat.setScreen(this);
			if (yes) {
				save(true);
			}
		}, Component.translatable("orbit_cosmetic.video.edit.replace.title"), Component.translatable("orbit_cosmetic.video.edit.replace.text", shot.name())))));
		addRenderableWidget(FlatButton.icon(8, y, 18, player != null && player.playing() ? "window" : "play", Component.translatable("orbit_cosmetic.video.play"),
			FlatButton.Style.SECONDARY, b -> toggle()));
		addRenderableWidget(FlatButton.icon(30, y, 18, "rotate", Component.translatable("orbit_cosmetic.screenshots.edit.rotate"), FlatButton.Style.SECONDARY, b -> {
			turns = (turns + 1) % 4;
			// The kept part turns with the picture.
			double x0 = crop[0];
			double x1 = crop[2];
			crop[0] = 1 - crop[3];
			crop[2] = 1 - crop[1];
			crop[1] = x0;
			crop[3] = x1;
		}));
		addRenderableWidget(FlatButton.icon(52, y, 18, "crop", Component.translatable("orbit_cosmetic.screenshots.edit.reset_crop"), FlatButton.Style.SECONDARY, b -> {
			crop[0] = 0;
			crop[1] = 0;
			crop[2] = 1;
			crop[3] = 1;
		}));
		Component muteLabel = Component.translatable(mute ? "orbit_cosmetic.video.edit.sound_off" : "orbit_cosmetic.video.edit.sound_on");
		FlatButton muteButton = addRenderableWidget(new FlatButton(74, y, font.width(muteLabel) + 14, 18, muteLabel, null, FlatButton.Style.SECONDARY, b -> {
			mute = !mute;
			player.volume(mute ? 0 : orbit().config().videoVolume);
			rebuildWidgets();
		}));
		muteButton.active = info() == null || info().sound();
	}

	private void toggle() {
		if (player != null && info() != null) {
			player.range(from, end());
			player.toggle();
			rebuildWidgets();
		}
	}

	// ---------------------------------------------------------------- saving

	private void save(boolean replace) {
		VideoInfo info = info();
		if (info == null || saving != null) {
			return;
		}
		int w = turns % 2 == 0 ? info.width() : info.height();
		int h = turns % 2 == 0 ? info.height() : info.width();
		int[] kept = null;
		if (crop[0] > 0 || crop[1] > 0 || crop[2] < 1 || crop[3] < 1) {
			int x = (int) Math.round(crop[0] * w);
			int y = (int) Math.round(crop[1] * h);
			kept = new int[] {x, y, Math.max(16, (int) Math.round(crop[2] * w) - x), Math.max(16, (int) Math.round(crop[3] * h) - y)};
		}
		VideoEdit edit = new VideoEdit(from, end(), kept, turns, mute);
		String name = ScreenshotLibrary.cleanName(nameBox.getValue());
		Path target = replace ? shot.path() : ScreenshotLibrary.unique(shot.path().getParent(), (name.isEmpty() ? shot.stem() + " (edited)" : name) + ".mp4");
		// The file is not read while it is replaced (Windows).
		player.close();
		player = null;
		saving = VideoTask.start((progress, cancelled) -> {
			VideoJobs.edit(VideoTools.required(), VideoTools.graphicsCard(), shot.path(), info, edit, target, progress, cancelled);
			if (!Files.isRegularFile(target)) {
				throw new java.io.IOException(target.getFileName().toString());
			}
		}, () -> {
			saving = null;
			orbit().screenshots().forget(target);
			Notifications.success(Component.translatable("orbit_cosmetic.video.edit.saved"), Component.literal(target.getFileName().toString()));
			if (Compat.screen() == this) {
				Screen back = parent instanceof VideoViewScreen view ? view.openedFrom() : parent;
				Compat.setScreen(new VideoViewScreen(back, orbit().screenshots().shot(target)));
			}
		}, error -> {
			saving = null;
			Notifications.error(Component.translatable("orbit_cosmetic.video.edit.failed"), Component.literal(error));
			if (Compat.screen() == this) {
				rebuildWidgets();
			}
		});
		rebuildWidgets();
	}

	// ---------------------------------------------------------------- where things are

	/** Where the picture is drawn: x, y, width, height. */
	private float[] canvas() {
		int areaX = 16;
		int areaY = BAR + 8;
		int areaW = width - 32;
		int areaH = height - areaY - 30 - 34;
		VideoInfo info = info();
		float w = info == null ? 16 : turns % 2 == 0 ? info.width() : info.height();
		float h = info == null ? 9 : turns % 2 == 0 ? info.height() : info.width();
		float scale = Math.min(areaW / w, areaH / h);
		return new float[] {areaX + (areaW - w * scale) / 2, areaY + (areaH - h * scale) / 2, w * scale, h * scale};
	}

	private int lineX() {
		return 20;
	}

	private int lineW() {
		return width - 40;
	}

	private int lineY() {
		return height - 54;
	}

	private int at(long millis) {
		VideoInfo info = info();
		return lineX() + (info == null ? 0 : (int) Math.round(lineW() * (millis / (double) info.millis())));
	}

	private long millisAt(double x) {
		VideoInfo info = info();
		return info == null ? 0 : Math.round(Clamp.clamp((x - lineX()) / lineW(), 0, 1) * info.millis());
	}

	private float[][] handles() {
		float[] c = canvas();
		float x0 = c[0] + (float) crop[0] * c[2];
		float y0 = c[1] + (float) crop[1] * c[3];
		float x1 = c[0] + (float) crop[2] * c[2];
		float y1 = c[1] + (float) crop[3] * c[3];
		return new float[][] {{x0, y0}, {x1, y0}, {x0, y1}, {x1, y1}, {(x0 + x1) / 2, y0}, {(x0 + x1) / 2, y1}, {x0, (y0 + y1) / 2}, {x1, (y0 + y1) / 2}};
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (info() == null || player == null) {
			return false;
		}
		double mx = event.x();
		double my = event.y();
		if (my >= lineY() - 4 && my <= lineY() + 18) {
			double toStart = Math.abs(mx - at(from));
			double toEnd = Math.abs(mx - at(end()));
			player.pause();
			if (Math.min(toStart, toEnd) <= 7) {
				// Both at one place: the one that can move there.
				drag = toStart < toEnd || toStart == toEnd && mx > lineX() + lineW() / 2.0 ? Drag.START : Drag.END;
			} else {
				drag = Drag.SEEK;
			}
			trim(mx);
			return true;
		}
		float[][] handles = handles();
		for (int i = 0; i < handles.length; i++) {
			if (Math.abs(mx - handles[i][0]) <= HANDLE && Math.abs(my - handles[i][1]) <= HANDLE) {
				drag = Drag.CROP;
				handle = i;
				return true;
			}
		}
		float[] c = canvas();
		if (Theme.inside(mx, my, (int) c[0], (int) c[1], (int) c[2], (int) c[3])) {
			setFocused(null);
			toggle();
			return true;
		}
		return false;
	}

	private void trim(double mx) {
		long millis = millisAt(mx);
		switch (drag) {
			case START -> {
				from = Clamp.clamp(millis, 0, Math.max(0, end() - SHORTEST));
				player.seek(from);
			}
			case END -> {
				long last = info().millis();
				to = Math.min(last, Math.max(from + SHORTEST, millis));
				// The last picture kept.
				player.seek(Math.max(from, to - 60));
			}
			case SEEK -> player.seek(Clamp.clamp(millis, from, end()));
			default -> {
			}
		}
	}

	@Override
	public boolean mouseDragged(OrbitClick event, double dx, double dy) {
		if (drag == Drag.CROP) {
			float[] c = canvas();
			double x = Clamp.clamp((event.x() - c[0]) / c[2], 0, 1);
			double y = Clamp.clamp((event.y() - c[1]) / c[3], 0, 1);
			double min = 0.05;
			if (handle == 0 || handle == 2 || handle == 6) {
				crop[0] = Math.min(x, crop[2] - min);
			}
			if (handle == 1 || handle == 3 || handle == 7) {
				crop[2] = Math.max(x, crop[0] + min);
			}
			if (handle == 0 || handle == 1 || handle == 4) {
				crop[1] = Math.min(y, crop[3] - min);
			}
			if (handle == 2 || handle == 3 || handle == 5) {
				crop[3] = Math.max(y, crop[1] + min);
			}
			return true;
		}
		if (drag != Drag.NONE && player != null && info() != null) {
			trim(event.x());
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(OrbitClick event) {
		if (drag != Drag.NONE && player != null) {
			player.range(from, end());
			rebuildWidgets();
		}
		drag = Drag.NONE;
		return super.mouseReleased(event);
	}

	@Override
	public boolean keyPressed(OrbitKey event) {
		if (!nameBox.isFocused() && event.key() == InputConstants.KEY_SPACE && !(getFocused() instanceof FlatButton)) {
			toggle();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		if (saving != null) {
			saving.cancel();
			saving = null;
		}
		super.onClose();
	}

	@Override
	public void removed() {
		if (player != null) {
			player.close();
			player = null;
		}
		super.removed();
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, width, BAR, Theme.PANEL);
		graphics.fill(0, BAR - 1, width, BAR, Theme.BORDER);
		graphics.outline(width / 2 - 94, 5, 188, 16, nameBox.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
		if (saving != null) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.video.edit.saving", (int) (saving.progress() * 100)), width / 2, height / 2 - 14, Theme.TEXT);
			Theme.progressBar(graphics, width / 2 - 100, height / 2, 200, 8, (float) saving.progress());
			drawWidgets(graphics, mouseX, mouseY, partialTick);
			return;
		}
		Identifier frame = player == null ? null : player.frame();
		if (frame != null) {
			float[] c = canvas();
			// The picture, turned.
			graphics.push();
			graphics.translate(c[0] + c[2] / 2, c[1] + c[3] / 2);
			graphics.rotate(turns * 90);
			int w = Math.round(turns % 2 == 0 ? c[2] : c[3]);
			int h = Math.round(turns % 2 == 0 ? c[3] : c[2]);
			graphics.image(frame, -w / 2, -h / 2, w - w / 2, h - h / 2, 0, 1, 0, 1);
			graphics.pop();
			int x = Math.round(c[0]);
			int y = Math.round(c[1]);
			int x1 = Math.round(c[0] + c[2]);
			int y1 = Math.round(c[1] + c[3]);
			int cx0 = (int) Math.round(c[0] + crop[0] * c[2]);
			int cy0 = (int) Math.round(c[1] + crop[1] * c[3]);
			int cx1 = (int) Math.round(c[0] + crop[2] * c[2]);
			int cy1 = (int) Math.round(c[1] + crop[3] * c[3]);
			graphics.fill(x, y, x1, cy0, 0x99000000);
			graphics.fill(x, cy1, x1, y1, 0x99000000);
			graphics.fill(x, cy0, cx0, cy1, 0x99000000);
			graphics.fill(cx1, cy0, x1, cy1, 0x99000000);
			graphics.outline(cx0, cy0, cx1 - cx0, cy1 - cy0, 0xC0FFFFFF);
			for (float[] point : handles()) {
				int hx = Math.round(point[0]);
				int hy = Math.round(point[1]);
				graphics.fill(hx - 3, hy - 3, hx + 3, hy + 3, 0xFFE6E6EA);
				graphics.outline(hx - 3, hy - 3, 6, 6, Theme.EDGE);
			}
			drawTimeline(graphics);
		} else {
			graphics.centeredText(font, Component.translatable(player != null && player.failed() ? "orbit_cosmetic.video.unreadable" : "orbit_cosmetic.screenshots.loading"),
				width / 2, height / 2, Theme.MUTED);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}

	private void drawTimeline(OrbitGraphics graphics) {
		int y = lineY();
		int start = at(from);
		int end = at(end());
		graphics.fill(lineX(), y, lineX() + lineW(), y + 14, Theme.PANEL_2);
		graphics.fill(start, y, end, y + 14, 0xFF4A1C20);
		graphics.outline(start, y, Math.max(1, end - start), 14, Theme.RED);
		for (int x : new int[] {start, end}) {
			graphics.fill(x - 3, y - 2, x + 3, y + 16, Theme.TEXT);
			graphics.fill(x - 1, y + 3, x + 1, y + 11, 0xFF141416);
		}
		int now = at(player.position());
		graphics.fill(now, y - 3, now + 1, y + 17, 0xFFFFFFFF);
		String kept = VideoInfo.clock(from) + " – " + VideoInfo.clock(end());
		graphics.text(font, kept, lineX(), y + 19, Theme.MUTED, false);
		String length = Component.translatable("orbit_cosmetic.video.edit.kept", String.format(java.util.Locale.ROOT, "%.1f", (end() - from) / 1000.0)).getString();
		graphics.text(font, length, lineX() + lineW() - font.width(length), y + 19, Theme.MUTED, false);
	}
}
