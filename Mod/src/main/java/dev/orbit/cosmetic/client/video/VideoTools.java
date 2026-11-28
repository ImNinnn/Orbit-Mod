package dev.orbit.cosmetic.client.video;

import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.OrbitData;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.common.video.Ffmpeg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;

/**
 * The ffmpeg program Orbit's videos need: looked for once, and downloaded when there is none, but only after the
 * player agreed.
 */
public final class VideoTools {
	private static @Nullable Ffmpeg found;
	private static boolean looked;
	/** 0 to 1 while downloading, else -1. */
	private static volatile double progress = -1;

	private VideoTools() {
	}

	/** Orbit's own copy is for every instance, like its other shared files. */
	private static Path folder() {
		return OrbitData.folder().resolve("ffmpeg");
	}

	/** ffmpeg, or null when there is none yet. Any thread (looks at folders the first time). */
	public static synchronized @Nullable Ffmpeg ffmpeg() {
		if (!looked) {
			looked = true;
			found = Ffmpeg.find(folder());
			OrbitClient.LOGGER.info("Videos: {}", found == null ? "no ffmpeg" : "ffmpeg at " + found.program());
		}
		return found;
	}

	public static Ffmpeg required() throws IOException {
		Ffmpeg ffmpeg = ffmpeg();
		if (ffmpeg == null) {
			throw new IOException(Component.translatable("orbit_cosmetic.video.no_ffmpeg").getString());
		}
		return ffmpeg;
	}

	public static boolean graphicsCard() {
		return OrbitClient.get().config().recordGraphicsCard;
	}

	/** How the download goes, 0 to 1; -1: none. */
	public static double downloading() {
		return progress;
	}

	/** Asks to download ffmpeg, over the screen that is open; then {@code ready} runs. At once when it is there. */
	public static void need(Runnable ready) {
		if (ffmpeg() != null) {
			ready.run();
			return;
		}
		if (progress >= 0) {
			Notifications.info(Component.translatable("orbit_cosmetic.video.downloading"), Component.literal((int) (progress * 100) + " %"));
			return;
		}
		Ffmpeg.Build build = Ffmpeg.build();
		if (build == null) {
			Notifications.error(Component.translatable("orbit_cosmetic.video.no_ffmpeg"), Component.translatable("orbit_cosmetic.video.no_ffmpeg.install"));
			return;
		}
		Screen before = Compat.screen();
		Compat.setScreen(new ConfirmScreen(yes -> {
			Compat.setScreen(before);
			if (yes) {
				download(build, ready);
			}
		}, Component.translatable("orbit_cosmetic.video.download.title"), Component.translatable("orbit_cosmetic.video.download.text", Math.round(build.bytes() / 1048576.0)),
			Component.translatable("orbit_cosmetic.video.download.yes"), CommonComponents.GUI_CANCEL));
	}

	private static void download(Ffmpeg.Build build, Runnable ready) {
		progress = 0;
		Notifications.info(Component.translatable("orbit_cosmetic.video.downloading"), Component.empty());
		Util.ioPool().execute(() -> {
			try {
				Ffmpeg own = Ffmpeg.download(build, folder(), done -> progress = done);
				synchronized (VideoTools.class) {
					found = own;
				}
				Notifications.success(Component.translatable("orbit_cosmetic.video.downloaded"), Component.translatable("orbit_cosmetic.video.downloaded.text"));
				Minecraft.getInstance().execute(ready);
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.warn("Videos: could not download ffmpeg", e);
				Notifications.error(Component.translatable("orbit_cosmetic.video.download.failed"), Component.literal(String.valueOf(e.getMessage())));
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} finally {
				progress = -1;
			}
		});
	}

	/** Deletes the copy Orbit downloaded. */
	public static synchronized void removeOwn() {
		if (found != null && found.isOwn()) {
			try {
				Ffmpeg.remove(folder());
			} catch (IOException e) {
				OrbitClient.LOGGER.warn("Videos: could not delete ffmpeg", e);
			}
			looked = false;
		}
	}
}
