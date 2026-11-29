package dev.orbit.cosmetic.client.video;

import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Instant replay, when the player turned it on: in a world, the game is always being encoded and the last part of it
 * kept in memory, to be saved as a video when something was worth it. Game thread.
 */
public final class InstantReplay {
	private static final InstantReplay INSTANCE = new InstantReplay();
	/** Going to another server does not end it. */
	private static final long AFTER_WORLD_MS = 60_000;
	private long lastInWorld;
	private long triedAt;
	private @Nullable String startedWith;
	private int sizeTicks;

	private InstantReplay() {
	}

	public static InstantReplay get() {
		return INSTANCE;
	}

	/** Something is kept that can be saved. */
	public boolean isRunning() {
		return OrbitClient.get().config().instantReplay && Recorder.get().isCapturing();
	}

	/** Whether the game is to be encoded for it now. */
	boolean wanted() {
		return OrbitClient.get().config().instantReplay && lastInWorld > 0 && System.currentTimeMillis() - lastInWorld < AFTER_WORLD_MS;
	}

	static int seconds() {
		ClientConfig config = OrbitClient.get().config();
		return config.instantReplay ? config.replaySeconds : 0;
	}

	/** What it was started with: something else starts it again. */
	private static String settings() {
		ClientConfig config = OrbitClient.get().config();
		StringBuilder sources = new StringBuilder();
		config.recordSources.forEach(source -> sources.append(source.kind).append(source.id).append(source.on).append(source.volume).append(';'));
		return config.recordFps + " " + config.recordQuality + " " + config.recordResolution + " " + config.recordSound + " " + config.recordGameVolume + " "
			+ config.recordGraphicsCard + " " + config.replaySeconds + " " + sources;
	}

	/** Every tick. */
	void tick() {
		Recorder recorder = Recorder.get();
		long now = System.currentTimeMillis();
		if (Minecraft.getInstance().level != null) {
			lastInWorld = now;
		}
		if (recorder.isRecording() || recorder.isStarting()) {
			return;
		}
		if (!wanted()) {
			if (recorder.isCapturing()) {
				recorder.endCapture();
			}
			return;
		}
		if (recorder.isCapturing()) {
			// Another window size, or other settings (once the player has finished changing them): from the start.
			boolean changed = !settings().equals(startedWith) || !recorder.fitsWindow();
			sizeTicks = changed ? sizeTicks + 1 : 0;
			if (sizeTicks > 60) {
				sizeTicks = 0;
				recorder.endCapture();
				triedAt = 0;
			}
			return;
		}
		if (now - triedAt > 15_000 && VideoTools.ffmpeg() != null) {
			triedAt = now;
			startedWith = settings();
			recorder.capture(false);
		}
	}

	/** Saves the last part as a video. */
	public void save() {
		if (!OrbitClient.get().config().instantReplay) {
			Notifications.info(Component.translatable("orbit_cosmetic.replay.off"), Component.translatable("orbit_cosmetic.replay.off.text"));
		} else if (VideoTools.ffmpeg() == null) {
			VideoTools.need(() -> {
			});
		} else if (!Recorder.get().saveReplay(seconds())) {
			Notifications.info(Component.translatable("orbit_cosmetic.replay.not_yet"), Component.translatable("orbit_cosmetic.replay.not_yet.text"));
		}
	}
}
