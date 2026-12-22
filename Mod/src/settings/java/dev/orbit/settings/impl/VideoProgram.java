package dev.orbit.settings.impl;

import org.jspecify.annotations.Nullable;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The ffmpeg that videos in settings pages are read with: the one installed on the computer. The library never
 * downloads one; Orbit, which can, hands over its own (as it does its menu settings: {@link UiPreferences}).
 */
public interface VideoProgram {
	/** ffmpeg with these arguments, not started yet; null when there is none. */
	@Nullable ProcessBuilder process(List<String> arguments);

	static VideoProgram get() {
		return Holder.program;
	}

	static void set(VideoProgram program) {
		Holder.program = program;
	}

	final class Holder {
		private static volatile VideoProgram program = new Installed();

		private Holder() {
		}
	}

	/** The computer's own, looked for once. */
	final class Installed implements VideoProgram {
		private @Nullable Path found;
		private boolean looked;

		private synchronized @Nullable Path find() {
			if (looked) {
				return found;
			}
			looked = true;
			String system = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
			List<String> folders = new ArrayList<>(List.of(System.getenv().getOrDefault("PATH", "").split(File.pathSeparator)));
			if (system.contains("mac")) {
				// A game started from the Dock does not have Homebrew's folders in its path.
				folders.addAll(List.of("/opt/homebrew/bin", "/usr/local/bin"));
			}
			for (String folder : folders) {
				try {
					Path candidate = Path.of(folder, system.contains("win") ? "ffmpeg.exe" : "ffmpeg");
					if (candidate.isAbsolute() && Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
						found = candidate;
						break;
					}
				} catch (RuntimeException e) {
					// not a folder name this system understands
				}
			}
			return found;
		}

		@Override
		public @Nullable ProcessBuilder process(List<String> arguments) {
			Path program = find();
			if (program == null) {
				return null;
			}
			List<String> command = new ArrayList<>(List.of(program.toString(), "-hide_banner"));
			command.addAll(arguments);
			ProcessBuilder process = new ProcessBuilder(command);
			// Overlays loaded into the game have no business in it.
			process.environment().remove("LD_PRELOAD");
			return process;
		}
	}
}
