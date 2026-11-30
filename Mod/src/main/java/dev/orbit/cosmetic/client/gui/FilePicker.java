package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * The system's own window for choosing files, opened with the system's tools (like {@code ImageClipboard}: Minecraft
 * runs without the Java desktop toolkit, and not every version brings a library for it): PowerShell on Windows,
 * osascript on macOS, kdialog or zenity on Linux. The game goes on meanwhile.
 */
public final class FilePicker {
	private static final AtomicBoolean OPEN = new AtomicBoolean();

	private FilePicker() {
	}

	/**
	 * Asks for PNG files. {@code chosen} is called on the game thread with at least one file; nothing happens when the
	 * player cancels. {@code missing} is called when this system has no such window.
	 */
	public static void pngs(Component title, Consumer<List<Path>> chosen, Runnable missing) {
		if (!OPEN.compareAndSet(false, true)) {
			return; // one is open already
		}
		String text = title.getString();
		Thread thread = new Thread(() -> {
			List<Path> files;
			try {
				files = ask(text);
			} finally {
				OPEN.set(false);
			}
			Minecraft.getInstance().execute(() -> {
				if (files == null) {
					missing.run();
				} else if (!files.isEmpty()) {
					chosen.accept(files);
				}
			});
		}, "Orbit file picker");
		thread.setDaemon(true);
		thread.start();
	}

	/** Opens a folder instead, where there is no window for choosing files, and says what to do. */
	public static void openFolder(Path folder) {
		dev.orbit.cosmetic.client.compat.Compat.openPath(folder);
		Notifications.info(Component.translatable("orbit_cosmetic.file_picker.missing"), Component.translatable("orbit_cosmetic.file_picker.missing.detail"));
	}

	/** The files chosen (none when cancelled), or null without a window to choose them in. */
	private static List<Path> ask(String title) {
		for (List<String> command : commands(title)) {
			try {
				ProcessBuilder builder = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD);
				// Libraries a launcher brought for the game are not for the system's programs.
				builder.environment().keySet().removeAll(List.of("LD_LIBRARY_PATH", "LD_PRELOAD"));
				Process process = builder.start();
				process.getOutputStream().close();
				String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
				int code = process.waitFor();
				List<Path> files = new ArrayList<>();
				for (String line : out.split("\\R")) {
					if (!line.isBlank() && Files.isRegularFile(Path.of(line.strip()))) {
						files.add(Path.of(line.strip()));
					}
				}
				// 1 is "cancelled" for all of them; anything else unexpected means the tool does not work here.
				if (code <= 1) {
					return files;
				}
				OrbitClient.LOGGER.debug("{} ended with {}", command.get(0), code);
			} catch (IOException | RuntimeException e) {
				// Not installed: try the next one.
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return List.of();
			}
		}
		return null;
	}

	private static List<List<String>> commands(String title) {
		return switch (Util.getPlatform()) {
			case WINDOWS -> List.of(List.of("powershell", "-NoProfile", "-STA", "-Command",
				"[Console]::OutputEncoding = [Text.Encoding]::UTF8; Add-Type -AssemblyName System.Windows.Forms;"
					+ " $owner = New-Object System.Windows.Forms.Form -Property @{TopMost = $true}; $d = New-Object System.Windows.Forms.OpenFileDialog;"
					+ " $d.Title = '" + title.replace("'", "''") + "'; $d.Filter = 'PNG (*.png)|*.png'; $d.Multiselect = $true;"
					+ " if ($d.ShowDialog($owner) -eq 'OK') { $d.FileNames | ForEach-Object { [Console]::WriteLine($_) } }"));
			case OSX -> List.of(List.of("osascript", "-e", "set chosen to choose file with prompt \"" + title.replace("\\", "\\\\").replace("\"", "\\\"")
					+ "\" of type {\"public.png\"} with multiple selections allowed", "-e", "set names to \"\"",
				"-e", "repeat with one in chosen", "-e", "set names to names & POSIX path of one & linefeed", "-e", "end repeat", "-e", "return names"));
			default -> {
				List<String> kde = List.of("kdialog", "--title", title, "--multiple", "--separate-output", "--getopenfilename", System.getProperty("user.home", "/"), "*.png|PNG (*.png)");
				List<String> gnome = List.of("zenity", "--file-selection", "--multiple", "--separator=\n", "--title=" + title, "--file-filter=PNG (*.png) | *.png *.PNG");
				String desktop = System.getenv("XDG_CURRENT_DESKTOP");
				yield desktop != null && desktop.toUpperCase(Locale.ROOT).contains("KDE") ? List.of(kde, gnome) : List.of(gnome, kde);
			}
		};
	}
}
