package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.screenshot.ScreenshotLibrary;
import dev.orbit.cosmetic.client.video.VideoTask;
import dev.orbit.cosmetic.client.video.VideoTools;
import dev.orbit.cosmetic.common.video.VideoFit;
import dev.orbit.cosmetic.common.video.VideoInfo;
import dev.orbit.cosmetic.common.video.VideoJobs;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * A video larger than chats take (20 MB): compress a copy of it to fit (saying how it will look), or trim it first.
 * The original stays as it is.
 */
public final class VideoFitScreen extends OrbitScreen {
	/** The most a video in a chat can be. */
	public static final long MAX_BYTES = 20L * 1024 * 1024;
	private static final int WIDTH = 320;
	private final ScreenshotLibrary.Shot shot;
	private final long bytes;
	private final Consumer<ScreenshotLibrary.Shot> ready;
	private @Nullable VideoInfo info;
	private @Nullable VideoFit fit;
	private boolean read;
	private @Nullable VideoTask task;
	private String error = "";

	private VideoFitScreen(@Nullable Screen parent, ScreenshotLibrary.Shot shot, long bytes, Consumer<ScreenshotLibrary.Shot> ready) {
		super(Component.translatable("orbit_cosmetic.video.fit.title"), parent);
		this.shot = shot;
		this.bytes = bytes;
		this.ready = ready;
	}

	/** Gives {@code ready} the video, or a smaller copy of it when it is too large to send. */
	public static void check(@Nullable Screen parent, ScreenshotLibrary.Shot shot, Consumer<ScreenshotLibrary.Shot> ready) {
		long bytes;
		try {
			bytes = Files.size(shot.path());
		} catch (IOException e) {
			return;
		}
		if (bytes <= MAX_BYTES) {
			ready.accept(shot);
		} else {
			VideoTools.need(() -> Compat.setScreen(new VideoFitScreen(parent, shot, bytes, ready)));
		}
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	private int left() {
		return (width - WIDTH) / 2;
	}

	private int top() {
		return height / 2 - 60;
	}

	@Override
	protected void init() {
		int y = top() + 92;
		if (!read) {
			info = OrbitClient.get().screenshots().info(shot.path());
			read = info != null;
			fit = info == null ? null : VideoFit.plan(info, MAX_BYTES);
		}
		if (task != null) {
			addRenderableWidget(new FlatButton(left(), y, WIDTH, 20, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
			return;
		}
		int third = (WIDTH - 8) / 3;
		FlatButton compress = addRenderableWidget(new FlatButton(left(), y, third, 20, Component.translatable("orbit_cosmetic.video.fit.compress"), null, FlatButton.Style.PRIMARY,
			b -> compress()));
		compress.active = fit != null;
		addRenderableWidget(new FlatButton(left() + third + 4, y, third, 20, Component.translatable("orbit_cosmetic.video.fit.trim"), null, FlatButton.Style.SECONDARY,
			b -> VideoEditScreen.open(parent, shot)));
		addRenderableWidget(new FlatButton(left() + (third + 4) * 2, y, third, 20, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
	}

	private void compress() {
		VideoInfo from = info;
		VideoFit to = fit;
		if (from == null || to == null) {
			return;
		}
		Path folder = orbit().paths().cache().resolve("videos");
		Path target = folder.resolve(shot.name());
		error = "";
		task = VideoTask.start((progress, cancelled) -> {
			Files.createDirectories(folder);
			VideoJobs.compress(VideoTools.required(), VideoTools.graphicsCard(), shot.path(), from, to, MAX_BYTES, target, progress, cancelled);
		}, () -> {
			task = null;
			if (Compat.screen() == this) {
				ready.accept(orbit().screenshots().shot(target));
			}
		}, message -> {
			task = null;
			error = message;
			if (Compat.screen() == this) {
				rebuildWidgets();
			}
		});
		rebuildWidgets();
	}

	@Override
	public void onClose() {
		if (task != null) {
			task.cancel();
			task = null;
		}
		super.onClose();
	}

	private static String size(long bytes) {
		return String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0);
	}

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.drawBackground(graphics, mouseX, mouseY, partialTick);
		if (!read && OrbitClient.get().screenshots().info(shot.path()) != null) {
			rebuildWidgets();
		}
		int left = left();
		int top = top();
		Theme.panel(graphics, left - 10, top - 10, WIDTH + 20, 132, Theme.PANEL);
		graphics.text(font, title, left, top, Theme.TEXT, false);
		Component text = Component.translatable("orbit_cosmetic.video.fit.text", size(bytes), size(MAX_BYTES));
		int y = lines(graphics, text, left, top + 16, Theme.MUTED);
		if (task != null) {
			Theme.progressBar(graphics, left, top + 70, WIDTH, 8, (float) task.progress());
		} else if (!error.isEmpty()) {
			lines(graphics, Component.literal(error), left, y + 6, 0xFFFF8A8A);
		} else if (read) {
			lines(graphics, fit != null ? Component.translatable("orbit_cosmetic.video.fit.result", Math.min(fit.width(), fit.height()) + "p", fit.fps())
				: Component.translatable("orbit_cosmetic.video.fit.too_long", VideoInfo.clock(VideoFit.longest(info, MAX_BYTES))), left, y + 6, Theme.TEXT);
		}
	}

	private int lines(OrbitGraphics graphics, Component text, int x, int y, int color) {
		for (FormattedCharSequence line : font.split(text, WIDTH)) {
			graphics.text(font, line, x, y, color, false);
			y += 10;
		}
		return y;
	}
}
