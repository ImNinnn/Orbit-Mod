package dev.orbit.cosmetic.common.audio;

import org.jspecify.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/** How this system's microphones and programs are listed and heard. Everything here may block. */
public interface AudioSystem {
	/** The microphones there are, and the programs playing sound now. */
	List<AudioSource> find() throws IOException;

	/** Whether programs can be heard one by one here. */
	boolean hearsApps();

	/** Starts hearing a source (its own threads), until closed. */
	Closeable open(AudioSource source, AudioBuffer into) throws IOException;

	/** The system this computer has. */
	static AudioSystem current() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		if (os.contains("win")) {
			return new WindowsAudio();
		}
		PulseAudio pulse = os.contains("mac") ? null : PulseAudio.here();
		return pulse != null ? pulse : new JavaAudio();
	}

	/** Waits a little for what a program prints; null when it fails or takes too long. */
	static @Nullable String output(List<String> command, int seconds) {
		Process process = null;
		try {
			process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
			Process running = process;
			java.util.concurrent.CompletableFuture<byte[]> read = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
				try {
					return running.getInputStream().readAllBytes();
				} catch (IOException e) {
					return new byte[0];
				}
			});
			byte[] printed = read.get(seconds, java.util.concurrent.TimeUnit.SECONDS);
			return process.waitFor(seconds, java.util.concurrent.TimeUnit.SECONDS) && process.exitValue() == 0 ? new String(printed, java.nio.charset.StandardCharsets.UTF_8) : null;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		} catch (IOException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
			return null;
		} finally {
			if (process != null) {
				process.destroyForcibly();
			}
		}
	}
}
