package dev.orbit.cosmetic.client.video;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.video.VideoJobs;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/** Work on a video in the background: how far it is, and cancelling it. */
public final class VideoTask {
	@FunctionalInterface
	public interface Work {
		void run(DoubleConsumer progress, BooleanSupplier cancelled) throws IOException;
	}

	private volatile double progress;
	private volatile boolean cancelled;

	/** Starts; {@code done} or {@code failed} runs on the game thread (neither when it was cancelled). */
	public static VideoTask start(Work work, Runnable done, Consumer<String> failed) {
		VideoTask task = new VideoTask();
		Util.ioPool().execute(() -> {
			try {
				work.run(value -> task.progress = value, () -> task.cancelled);
				Minecraft.getInstance().execute(() -> {
					if (!task.cancelled) {
						done.run();
					}
				});
			} catch (VideoJobs.CancelledException e) {
				OrbitClient.LOGGER.debug("Video: cancelled");
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.warn("Video: failed", e);
				Minecraft.getInstance().execute(() -> {
					if (!task.cancelled) {
						failed.accept(String.valueOf(e.getMessage()));
					}
				});
			}
		});
		return task;
	}

	/** 0 to 1. */
	public double progress() {
		return progress;
	}

	public void cancel() {
		cancelled = true;
	}
}
