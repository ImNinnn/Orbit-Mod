package dev.orbit.cosmetic.common.video;

import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.DoubleConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The ffmpeg program, which encodes, edits and decodes Orbit's videos: the one installed on the computer, else a copy
 * Orbit downloads (only when the player agrees) into its own folder, from Maven Central, checked against the sizes
 * and SHA-256 sums below. Safe from any thread.
 */
public final class Ffmpeg {
	/** A downloadable build: the system it is for, its size and its SHA-256. */
	public record Build(String platform, long bytes, String sha256) {
		public URI uri() {
			return URI.create("https://repo1.maven.org/maven2/org/bytedeco/ffmpeg/" + VERSION + "/ffmpeg-" + VERSION + "-" + platform + "-gpl.jar");
		}
	}

	/** Before the input of every video read: it is an MP4, and nothing it names is opened (friends' videos too). */
	public static final List<String> INPUT = List.of("-protocol_whitelist", "file,pipe", "-f", "mov");
	private static final String VERSION = "8.0.1-1.5.13";
	private static final boolean WINDOWS = os().contains("win");
	private static final boolean MAC = os().contains("mac");
	private static final List<Build> BUILDS = List.of(
		new Build("windows-x86_64", 34468089L, "85cc3c16b91ea6d207fedf7577be966f42767ed7f565eb63ae05cfc79860c9af"),
		new Build("linux-x86_64", 31093350L, "cf604f955fc62fc2e759beb29528e0cc6cbf9660c2e244fc79de3c40f8b078b0"),
		new Build("linux-arm64", 29900050L, "be0bad987fc4d545d637499a8485124cc0d2837a45c6143adeab432f686a649a"),
		new Build("macosx-arm64", 23050153L, "33c3facb233bd46b41fdf821660d4d246e234ff4c94f6c9b02bba93fc3aa696c"),
		new Build("macosx-x86_64", 27663544L, "df2027827cdb1946cdf1c07a303a4405712272a262943c8fd98eb036d719abfb")
	);

	private final Path program;
	/** Where its libraries are, for Orbit's own copy (null: the system's). */
	private final @Nullable Path libraries;

	private Ffmpeg(Path program, @Nullable Path libraries) {
		this.program = program;
		this.libraries = libraries;
	}

	private static String os() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
	}

	private static String executable() {
		return WINDOWS ? "ffmpeg.exe" : "ffmpeg";
	}

	/** The installed ffmpeg, else Orbit's own copy in {@code ownFolder}, else null. */
	public static @Nullable Ffmpeg find(Path ownFolder) {
		List<String> folders = new ArrayList<>(List.of(System.getenv().getOrDefault("PATH", "").split(File.pathSeparator)));
		if (MAC) {
			// A game started from the Dock does not have Homebrew's folders in its path.
			folders.addAll(List.of("/opt/homebrew/bin", "/usr/local/bin"));
		}
		for (String folder : folders) {
			if (folder.isBlank()) {
				continue;
			}
			try {
				Path candidate = Path.of(folder, executable());
				if (candidate.isAbsolute() && Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
					return new Ffmpeg(candidate, null);
				}
			} catch (RuntimeException e) {
				// not a folder name this system understands
			}
		}
		return own(ownFolder);
	}

	private static @Nullable Ffmpeg own(Path folder) {
		Path program = folder.resolve(VERSION).resolve(executable());
		return Files.isRegularFile(program) ? new Ffmpeg(program, program.getParent()) : null;
	}

	/** Whether this is the copy Orbit downloaded. */
	public boolean isOwn() {
		return libraries != null;
	}

	public Path program() {
		return program;
	}

	// ---------------------------------------------------------------- downloading

	/** The build for this computer, or null when there is none. */
	public static @Nullable Build build() {
		String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
		String cpu = arch.equals("aarch64") || arch.equals("arm64") ? "arm64" : arch.equals("amd64") || arch.equals("x86_64") ? "x86_64" : "";
		String platform = (WINDOWS ? "windows-" : MAC ? "macosx-" : "linux-") + cpu;
		return BUILDS.stream().filter(build -> build.platform().equals(platform)).findFirst().orElse(null);
	}

	/** Downloads, checks and unpacks a build into {@code ownFolder}. {@code progress} gets 0 to 1. */
	public static Ffmpeg download(Build build, Path ownFolder, DoubleConsumer progress) throws IOException, InterruptedException {
		Files.createDirectories(ownFolder);
		Path archive = Files.createTempFile(ownFolder, "download", ".part");
		Path unpacked = Files.createTempDirectory(ownFolder, "unpack");
		try {
			HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();
			HttpResponse<InputStream> response = http.send(HttpRequest.newBuilder(build.uri()).header("User-Agent", "Orbit").build(),
				HttpResponse.BodyHandlers.ofInputStream());
			if (response.statusCode() != 200) {
				response.body().close();
				throw new IOException("The server answered " + response.statusCode());
			}
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			try (InputStream in = new DigestInputStream(response.body(), digest); OutputStream out = Files.newOutputStream(archive)) {
				byte[] buffer = new byte[1 << 16];
				long total = 0;
				for (int read; (read = in.read(buffer)) > 0; ) {
					total += read;
					if (total > build.bytes()) {
						throw new IOException("The file is larger than it should be");
					}
					out.write(buffer, 0, read);
					progress.accept(total / (double) build.bytes());
				}
			}
			if (!HexFormat.of().formatHex(digest.digest()).equals(build.sha256())) {
				throw new IOException("The file is not the one expected (its checksum differs)");
			}
			unpack(archive, unpacked, build);
			Path target = ownFolder.resolve(VERSION);
			if (!Files.isDirectory(target)) {
				Files.move(unpacked, target, StandardCopyOption.ATOMIC_MOVE);
			}
			Ffmpeg own = own(ownFolder);
			if (own == null) {
				throw new IOException("ffmpeg is not in the file");
			}
			return own;
		} catch (NoSuchAlgorithmException e) {
			throw new IOException(e);
		} finally {
			Files.deleteIfExists(archive);
			deleteFolder(unpacked);
		}
	}

	private static void unpack(Path archive, Path into, Build build) throws IOException {
		String prefix = "org/bytedeco/ffmpeg/" + build.platform() + "-gpl/";
		try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(Files.newInputStream(archive)))) {
			for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
				String name = entry.getName();
				if (entry.isDirectory() || !name.startsWith(prefix)) {
					continue;
				}
				String file = name.substring(prefix.length());
				// Only the program and its libraries (no folders of headers, no Java bindings).
				if (!file.matches("ffmpeg(\\.exe)?|(lib)?[A-Za-z0-9-]+[.-][A-Za-z0-9.]*") || file.contains("jni")) {
					continue;
				}
				Path target = into.resolve(file);
				Files.copy(zip, target);
				if (!WINDOWS) {
					target.toFile().setExecutable(true, true);
				}
			}
		}
	}

	private static void deleteFolder(Path folder) throws IOException {
		if (!Files.isDirectory(folder)) {
			return;
		}
		try (var files = Files.list(folder)) {
			for (Path file : files.toList()) {
				Files.deleteIfExists(file);
			}
		}
		Files.deleteIfExists(folder);
	}

	/** Deletes Orbit's own copy. */
	public static void remove(Path ownFolder) throws IOException {
		deleteFolder(ownFolder.resolve(VERSION));
	}

	// ---------------------------------------------------------------- running

	/** A process of it, not started yet. */
	public ProcessBuilder process(List<String> arguments) {
		List<String> command = new ArrayList<>();
		command.add(program.toString());
		command.add("-hide_banner");
		command.addAll(arguments);
		ProcessBuilder process = new ProcessBuilder(command);
		Map<String, String> environment = process.environment();
		// Overlays loaded into the game have no business in the encoder.
		environment.remove("LD_PRELOAD");
		if (libraries != null) {
			environment.put(MAC ? "DYLD_LIBRARY_PATH" : "LD_LIBRARY_PATH", libraries.toString());
		}
		return process;
	}

	/** Runs it to its end; returns what it printed. */
	public String run(List<String> arguments, int seconds) throws IOException {
		Path log = Files.createTempFile("orbit-ffmpeg", ".log");
		try {
			List<String> all = new ArrayList<>(List.of("-nostdin"));
			all.addAll(arguments);
			Process process = process(all).redirectErrorStream(true).redirectOutput(log.toFile()).start();
			try {
				if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
					process.destroyForcibly();
					throw new IOException("ffmpeg took too long");
				}
			} catch (InterruptedException e) {
				process.destroyForcibly();
				Thread.currentThread().interrupt();
				throw new IOException("interrupted");
			}
			return (process.exitValue() == 0 ? "" : FAILED) + Files.readString(log, StandardCharsets.ISO_8859_1);
		} finally {
			Files.deleteIfExists(log);
		}
	}

	private static final String FAILED = "[failed]\n";

	/** Like {@link #run}, for work that must succeed. */
	public void runOrThrow(List<String> arguments, int seconds) throws IOException {
		String printed = run(arguments, seconds);
		if (printed.startsWith(FAILED)) {
			throw new IOException("ffmpeg: " + lastLine(printed));
		}
	}

	public static String lastLine(String printed) {
		String[] lines = printed.strip().split("\\R");
		return lines[lines.length - 1].strip();
	}

	/** What a video file is; null when it cannot be read. */
	public @Nullable VideoInfo info(Path video) throws IOException {
		List<String> arguments = new ArrayList<>(INPUT);
		arguments.addAll(List.of("-i", video.toString()));
		return VideoInfo.parse(run(arguments, 20));
	}

	// ---------------------------------------------------------------- encoders

	private final Map<Boolean, VideoEncoder> encoders = new java.util.concurrent.ConcurrentHashMap<>();

	/** The best H.264 encoder that works here (tried once, with a fraction of a second of black). */
	public synchronized VideoEncoder encoder(boolean graphicsCard) throws IOException {
		VideoEncoder known = encoders.get(graphicsCard);
		if (known != null) {
			return known;
		}
		String available = run(List.of("-encoders"), 20);
		for (VideoEncoder encoder : VideoEncoder.values()) {
			if (encoder.graphicsCard && !graphicsCard || !available.contains(" " + encoder.ffmpegName + " ")) {
				continue;
			}
			List<String> test = new ArrayList<>(encoder.before());
			test.addAll(List.of("-f", "lavfi", "-i", "color=black:s=640x360:r=30:d=0.3", "-vf", encoder.filter("null")));
			test.addAll(encoder.quality(24, 640, 360, 30));
			test.addAll(List.of("-f", "null", "-"));
			if (!run(test, 20).startsWith(FAILED)) {
				encoders.put(graphicsCard, encoder);
				return encoder;
			}
		}
		throw new IOException("This ffmpeg has no working H.264 encoder");
	}
}
