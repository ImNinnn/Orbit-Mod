package dev.orbit.cosmetic.client.video;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.client.mixin.KeyMappingAccessor;
import dev.orbit.cosmetic.common.video.Ffmpeg;
import dev.orbit.cosmetic.common.video.VideoInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The screenshot key (F2 unless changed) held for three seconds starts a recording; pressed once, it stops one. The
 * screenshot of a press is shown once the key is let go, and thrown away when the press became a recording. Also the
 * recording's indicator. Game thread.
 */
public final class RecordKey {
	private static final long HOLD_MS = 3000;
	/** Shorter presses show no ring. */
	private static final long RING_MS = 400;

	private static long pressedAt;
	private static boolean held;
	/** Ticks until the quick menu's screenshot, and whether it is being taken (it is no key press). */
	private static int screenshotIn;
	private static boolean fromMenu;
	private static boolean becameRecording;
	/** The press's screenshot has not been saved yet. */
	private static boolean awaited;
	/** The encoder was looked for, for this press. */
	private static boolean prepared;
	/** The screenshot of the press, and what shows it. */
	private static @Nullable Path shot;
	private static @Nullable Runnable show;
	/** Whether the key is held (the test harness has no keyboard). */
	private static java.util.function.BooleanSupplier down = RecordKey::isDown;

	private RecordKey() {
	}

	/** The key was pressed, a screenshot is about to be taken. Returns false when the press only stops a recording. */
	public static boolean pressed() {
		if (fromMenu) {
			return true;
		}
		Recorder recorder = Recorder.get();
		if (OrbitClient.get().config().instantReplay && down.getAsBoolean() && shift()) {
			InstantReplay.get().save();
			return false;
		}
		if (recorder.isRecording()) {
			recorder.stop();
			return false;
		}
		if (down.getAsBoolean()) {
			held = true;
			becameRecording = false;
			awaited = true;
			prepared = false;
			pressedAt = System.currentTimeMillis();
			shot = null;
			show = null;
		}
		return true;
	}

	/** The screenshot of a press was saved: {@code display} shows it, now or when the key is let go. */
	public static void saved(Path file, Runnable display) {
		boolean ofPress = awaited;
		awaited = false;
		if (ofPress && becameRecording) {
			delete(file);
		} else if (ofPress && held) {
			shot = file;
			show = display;
		} else {
			display.run();
		}
	}

	/** Takes a screenshot once the quick menu is off the screen. */
	public static void screenshotSoon() {
		screenshotIn = 3;
	}

	/** Takes one of what is on the screen now (the world map's export). */
	public static void screenshotNow() {
		screenshot();
	}

	private static void screenshot() {
		Minecraft minecraft = Minecraft.getInstance();
		fromMenu = true;
		try {
			net.minecraft.client.Screenshot.grab(minecraft.gameDirectory, null, Compat.mainRenderTarget(),
				//? if >=1.21.2
				1,
				message -> minecraft.execute(() -> dev.orbit.cosmetic.client.Notifications.info(message, Component.empty())));
		} finally {
			fromMenu = false;
		}
	}

	private static boolean shift() {
		return Compat.keyDown(InputConstants.KEY_LSHIFT) || Compat.keyDown(InputConstants.KEY_RSHIFT);
	}

	private static void delete(Path file) {
		try {
			Files.deleteIfExists(file);
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Could not delete {}", file, e);
		}
	}

	private static boolean isDown() {
		InputConstants.Key key = ((KeyMappingAccessor) Minecraft.getInstance().options.keyScreenshot).orbit$key();
		//? if >=26.3 {
		boolean keyboard = key.getType() == InputConstants.Type.KEYBOARD;
		//?} else
		/*boolean keyboard = key.getType() == InputConstants.Type.KEYSYM;*/
		return key.getValue() != InputConstants.UNKNOWN.getValue() && keyboard && Compat.keyDown(key.getValue());
	}

	/** Every tick. */
	public static void tick() {
		Recorder.get().tick();
		if (screenshotIn > 0 && --screenshotIn == 0) {
			screenshot();
		}
		if (!held) {
			return;
		}
		if (!down.getAsBoolean()) {
			held = false;
			if (show != null) {
				show.run();
			}
			shot = null;
			show = null;
		} else if (!prepared && System.currentTimeMillis() - pressedAt >= RING_MS) {
			// Looking for an encoder takes a moment the first time: done by the time the recording starts.
			prepared = true;
			Util.ioPool().execute(() -> {
				Ffmpeg ffmpeg = VideoTools.ffmpeg();
				if (ffmpeg != null) {
					try {
						ffmpeg.encoder(VideoTools.graphicsCard());
					} catch (IOException e) {
						// said when the recording starts
					}
				}
			});
		} else if (System.currentTimeMillis() - pressedAt >= HOLD_MS) {
			held = false;
			becameRecording = true;
			if (shot != null) {
				delete(shot);
			}
			shot = null;
			show = null;
			Recorder.get().start();
		}
	}

	// ---------------------------------------------------------------- drawing

	/** The ring that fills while the key is held (top centre). */
	public static void drawRing(OrbitGraphics graphics) {
		long age = System.currentTimeMillis() - pressedAt;
		if (!held || age < RING_MS) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Font font = minecraft.font;
		Component text = Component.translatable("orbit_cosmetic.record.hold");
		int w = font.width(text) + 34;
		int x = (minecraft.getWindow().getGuiScaledWidth() - w) / 2;
		int y = 10;
		Theme.panel(graphics, x, y, w, 22);
		double part = Math.min(1, age / (double) HOLD_MS);
		int steps = 40;
		for (int i = 0; i < steps; i++) {
			double angle = -Math.PI / 2 + Math.PI * 2 * i / steps;
			int px = x + 13 + (int) Math.round(Math.cos(angle) * 6);
			int py = y + 10 + (int) Math.round(Math.sin(angle) * 6);
			graphics.fill(px, py, px + 2, py + 2, i / (double) steps < part ? Theme.RED : Theme.BORDER_LIGHT);
		}
		graphics.fill(x + 12, y + 9, x + 16, y + 13, Theme.RED);
		graphics.text(font, text, x + 26, y + 7, Theme.TEXT, false);
	}

	public static final int INDICATOR_HEIGHT = 16;

	public static int indicatorWidth(Font font, String time) {
		return 18 + font.width(time) + 5;
	}

	/** A red dot and the time recorded. */
	public static void drawIndicator(OrbitGraphics graphics, Font font, String time, int textColor) {
		// The dot breathes, so it is noticed without being in the way.
		double pulse = 0.65 + 0.35 * Math.sin(System.currentTimeMillis() / 350.0);
		int color = (int) (255 * pulse) << 24 | 0xE02626;
		graphics.fill(6, 5, 12, 11, color);
		graphics.fill(7, 4, 11, 12, color);
		graphics.fill(5, 6, 13, 10, color);
		graphics.text(font, time, 18, 4, textColor, false);
	}

	public static String time() {
		return VideoInfo.clock(Recorder.get().elapsed());
	}
}
