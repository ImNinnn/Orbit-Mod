package dev.orbit.cosmetic.common.audio;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Linux: microphones and programs through PulseAudio's tools ({@code pactl} and {@code parec}; PipeWire has them too).
 * A program may play several sounds at once, and start and stop them: each is heard from when it starts.
 */
public final class PulseAudio implements AudioSystem {
	private PulseAudio() {
	}

	/** Null when the tools are not there. */
	static @Nullable PulseAudio here() {
		return AudioSystem.output(List.of("pactl", "-f", "json", "info"), 3) == null || AudioSystem.output(List.of("parec", "--version"), 3) == null ? null : new PulseAudio();
	}

	@Override
	public boolean hearsApps() {
		return true;
	}

	@Override
	public List<AudioSource> find() throws IOException {
		List<AudioSource> found = new ArrayList<>();
		found.add(new AudioSource(AudioSource.Kind.MICROPHONE, "", ""));
		found.addAll(microphones(list("sources")));
		Map<String, AudioSource> apps = new LinkedHashMap<>();
		for (Stream stream : streams(list("sink-inputs"), ProcessHandle.current().pid())) {
			apps.putIfAbsent(stream.app(), new AudioSource(AudioSource.Kind.APP, stream.app(), stream.name()));
		}
		found.addAll(apps.values());
		return found;
	}

	private static String list(String what) throws IOException {
		String printed = AudioSystem.output(List.of("pactl", "-f", "json", "list", what), 4);
		if (printed == null) {
			throw new IOException("pactl failed");
		}
		return printed;
	}

	/** The devices that are not another device's echo ("monitor" of a speaker). */
	static List<AudioSource> microphones(String json) {
		List<AudioSource> found = new ArrayList<>();
		for (JsonObject source : objects(json)) {
			String name = text(source, "name");
			if (!name.isEmpty() && !name.endsWith(".monitor")) {
				String description = text(source, "description");
				found.add(new AudioSource(AudioSource.Kind.MICROPHONE, name, description.isEmpty() ? name : description));
			}
		}
		return found;
	}

	/** One sound a program plays. */
	record Stream(int index, String app, String name) {
	}

	/** The sounds programs play now; this game's own ({@code self}) is left out. */
	static List<Stream> streams(String json, long self) {
		List<Stream> found = new ArrayList<>();
		for (JsonObject input : objects(json)) {
			if (!(input.get("properties") instanceof JsonObject properties) || !input.has("index") || text(properties, "application.process.id").equals(Long.toString(self))) {
				continue;
			}
			String binary = text(properties, "application.process.binary");
			String name = text(properties, "application.name");
			String app = binary.isEmpty() ? name : binary;
			if (app.isEmpty()) {
				continue;
			}
			// Discord and others leave their engine's name here.
			String lower = name.toLowerCase(Locale.ROOT);
			boolean engine = name.isEmpty() || lower.contains("webrtc") || lower.contains("chromium") || lower.contains("alsa plug-in") || lower.contains("electron");
			String shown = engine && !binary.isEmpty() ? Character.toUpperCase(binary.charAt(0)) + binary.substring(1) : name;
			found.add(new Stream(input.get("index").getAsInt(), app, shown));
		}
		return found;
	}

	private static List<JsonObject> objects(String json) {
		List<JsonObject> out = new ArrayList<>();
		if (JsonParser.parseString(json) instanceof JsonArray array) {
			for (JsonElement element : array) {
				if (element instanceof JsonObject object) {
					out.add(object);
				}
			}
		}
		return out;
	}

	private static String text(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
	}

	private static List<String> record(String... more) {
		List<String> command = new ArrayList<>(List.of("parec", "--raw", "--format=s16le", "--rate=48000", "--channels=2", "--latency-msec=20", "--client-name=Orbit"));
		command.addAll(List.of(more));
		return command;
	}

	/** Starts a recorder whose sound goes into the buffer. */
	private static Process listen(List<String> command, AudioBuffer into) throws IOException {
		Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
		Thread thread = new Thread(() -> {
			byte[] data = new byte[1920];
			try (InputStream in = process.getInputStream()) {
				while (true) {
					int read = in.readNBytes(data, 0, data.length);
					if (read <= 0) {
						return;
					}
					into.add(data, read);
				}
			} catch (IOException e) {
				// stopped
			}
		}, "Orbit sound source");
		thread.setDaemon(true);
		thread.start();
		return process;
	}

	@Override
	public Closeable open(AudioSource source, AudioBuffer into) throws IOException {
		if (source.kind == AudioSource.Kind.MICROPHONE) {
			Process process = listen(source.id.isEmpty() ? record() : record("--device=" + source.id), into);
			return process::destroy;
		}
		return new App(source.id, into);
	}

	/** A program: its sounds are looked for every second, each has a recorder while it plays. */
	private static final class App implements Closeable {
		private final String app;
		private final AudioBuffer into;
		private final Map<Integer, Process> heard = new HashMap<>();
		private volatile boolean closed;

		App(String app, AudioBuffer into) {
			this.app = app;
			this.into = into;
			Thread thread = new Thread(this::watch, "Orbit sound source");
			thread.setDaemon(true);
			thread.start();
		}

		private void watch() {
			// Several sounds of one program: each into a buffer of its own, added up here.
			Map<Integer, AudioBuffer> buffers = new java.util.concurrent.ConcurrentHashMap<>();
			Thread adder = new Thread(() -> add(buffers), "Orbit sound source");
			adder.setDaemon(true);
			adder.start();
			while (!closed) {
				try {
					List<Integer> now = streams(list("sink-inputs"), ProcessHandle.current().pid()).stream().filter(stream -> stream.app().equals(app)).map(Stream::index).toList();
					synchronized (heard) {
						heard.entrySet().removeIf(entry -> {
							boolean gone = !now.contains(entry.getKey()) || !entry.getValue().isAlive();
							if (gone) {
								entry.getValue().destroy();
								buffers.remove(entry.getKey());
							}
							return gone;
						});
						for (int index : now) {
							if (!closed && !heard.containsKey(index)) {
								AudioBuffer buffer = new AudioBuffer();
								buffers.put(index, buffer);
								heard.put(index, listen(record("--monitor-stream=" + index), buffer));
							}
						}
					}
				} catch (IOException | RuntimeException e) {
					// asked again
				}
				try {
					Thread.sleep(1000);
				} catch (InterruptedException e) {
					return;
				}
			}
		}

		private void add(Map<Integer, AudioBuffer> buffers) {
			int frames = 480;
			long next = System.nanoTime();
			while (!closed) {
				float[] sum = new float[frames * 2];
				for (AudioBuffer buffer : buffers.values()) {
					buffer.take(sum, frames, 1);
				}
				byte[] data = new byte[frames * 4];
				for (int i = 0; i < sum.length; i++) {
					short value = (short) Math.max(-32768, Math.min(32767, sum[i]));
					data[i * 2] = (byte) value;
					data[i * 2 + 1] = (byte) (value >> 8);
				}
				into.add(data, data.length);
				next += 10_000_000L;
				long wait = next - System.nanoTime();
				try {
					if (wait > 0) {
						Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
					} else if (wait < -200_000_000L) {
						next = System.nanoTime();
					}
				} catch (InterruptedException e) {
					return;
				}
			}
		}

		@Override
		public void close() {
			closed = true;
			synchronized (heard) {
				heard.values().forEach(Process::destroy);
				heard.clear();
			}
		}
	}
}
