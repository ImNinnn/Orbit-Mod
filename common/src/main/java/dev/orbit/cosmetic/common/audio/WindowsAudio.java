package dev.orbit.cosmetic.common.audio;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Windows: microphones through Java, programs through Windows' own "process loopback" (Windows 10 2004 and later), in
 * a PowerShell process of its own, so that nothing there can harm the game. The script is audio.ps1 beside this class.
 */
public final class WindowsAudio extends JavaAudio {
	@Override
	public boolean hearsApps() {
		return true;
	}

	@Override
	public List<AudioSource> find() throws IOException {
		List<AudioSource> found = new ArrayList<>(super.find());
		String printed = AudioSystem.output(command("list", Long.toString(ProcessHandle.current().pid())), 20);
		if (printed != null) {
			found.addAll(apps(printed));
		}
		return found;
	}

	/** The script's list: a program's name and its title on each line. */
	static List<AudioSource> apps(String printed) {
		Map<String, AudioSource> apps = new LinkedHashMap<>();
		for (String line : printed.split("\\R")) {
			String[] parts = line.strip().split("\t", 2);
			if (parts.length == 2 && !parts[0].isBlank()) {
				apps.putIfAbsent(parts[0], new AudioSource(AudioSource.Kind.APP, parts[0], parts[1].isBlank() ? parts[0] : parts[1]));
			}
		}
		return List.copyOf(apps.values());
	}

	private static synchronized Path script() throws IOException {
		Path script = Path.of(System.getProperty("java.io.tmpdir"), "orbit-audio-" + ProcessHandle.current().pid() + ".ps1");
		if (!Files.isRegularFile(script)) {
			try (InputStream in = WindowsAudio.class.getResourceAsStream("audio.ps1")) {
				if (in == null) {
					throw new IOException("audio.ps1 is missing");
				}
				// PowerShell 5 reads a script as UTF-8 only with this mark.
				byte[] body = in.readAllBytes();
				byte[] all = new byte[body.length + 3];
				all[0] = (byte) 0xEF;
				all[1] = (byte) 0xBB;
				all[2] = (byte) 0xBF;
				System.arraycopy(body, 0, all, 3, body.length);
				Files.write(script, all);
				script.toFile().deleteOnExit();
			}
		}
		return script;
	}

	private static List<String> command(String... arguments) throws IOException {
		List<String> command = new ArrayList<>(List.of("powershell", "-NoProfile", "-NonInteractive", "-MTA", "-ExecutionPolicy", "Bypass", "-File", script().toString()));
		command.addAll(List.of(arguments));
		return command;
	}

	@Override
	public Closeable open(AudioSource source, AudioBuffer into) throws IOException {
		if (source.kind == AudioSource.Kind.MICROPHONE) {
			return super.open(source, into);
		}
		Path log = Files.createTempFile("orbit-audio", ".log");
		Process process = new ProcessBuilder(command("capture", source.id, Long.toString(ProcessHandle.current().pid()))).redirectError(log.toFile()).start();
		Thread thread = new Thread(() -> {
			byte[] data = new byte[1920];
			try (InputStream in = process.getInputStream()) {
				while (true) {
					int read = in.readNBytes(data, 0, data.length);
					if (read <= 0) {
						break;
					}
					into.add(data, read);
				}
			} catch (IOException e) {
				// stopped
			}
			try {
				String said = Files.readString(log, StandardCharsets.ISO_8859_1).strip();
				if (!said.isEmpty()) {
					org.slf4j.LoggerFactory.getLogger("Orbit").warn("Recording: {} is not heard: {}", source.name, said);
				}
				Files.deleteIfExists(log);
			} catch (IOException e) {
				// nothing to say
			}
		}, "Orbit sound source");
		thread.setDaemon(true);
		thread.start();
		return process::destroyForcibly;
	}
}
