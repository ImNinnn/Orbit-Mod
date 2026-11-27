package dev.orbit.cosmetic.client.media;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.cosmetic.common.media.MediaTrack;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * What the computer plays (music, videos), for the media component: on Linux from the MPRIS media players (through
 * gdbus, which Flatpak launchers have too), on Windows from the system's media controls (through a PowerShell script
 * that stays open). Read once a second, only while a media component is in the HUD. Play/pause, next and previous go
 * to the same player. macOS has no public way to do this.
 */
public final class SystemMedia {
	public enum Action {
		PLAY_PAUSE("PlayPause", "TryTogglePlayPauseAsync"), NEXT("Next", "TrySkipNextAsync"), PREVIOUS("Previous", "TrySkipPreviousAsync");

		final String mpris;
		final String windows;

		Action(String mpris, String windows) {
			this.mpris = mpris;
			this.windows = windows;
		}
	}

	private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
	private static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
	private static volatile @Nullable MediaTrack track;
	private static volatile boolean started;
	private static @Nullable BooleanSupplier wanted;
	private static @Nullable Process windowsReader;

	private SystemMedia() {
	}

	/** Whether this system can show media: Linux with gdbus, Windows. */
	public static boolean supported() {
		return WINDOWS || !MAC && gdbus() != null;
	}

	/** What plays now (null: nothing, or not read yet). */
	public static @Nullable MediaTrack track() {
		return track;
	}

	/** Starts reading (once), while {@code needed} says a media component is there. */
	public static synchronized void start(BooleanSupplier needed) {
		wanted = needed;
		if (started || !supported()) {
			return;
		}
		started = true;
		Thread thread = new Thread(SystemMedia::loop, "Orbit media");
		thread.setDaemon(true);
		thread.start();
	}

	private static void loop() {
		while (true) {
			try {
				BooleanSupplier needed = wanted;
				if (needed == null || !needed.getAsBoolean()) {
					stopWindowsReader();
					track = null;
					Thread.sleep(2000);
					continue;
				}
				if (WINDOWS) {
					readWindows();
				} else {
					track = readMpris();
					Thread.sleep(1000);
				}
			} catch (InterruptedException e) {
				return;
			} catch (Exception | StackOverflowError e) {
				// Whatever a player sends, the reading goes on (a thread that died would show nothing until a restart).
				OrbitClient.LOGGER.warn("Media: reading failed: {}", e.toString());
				try {
					Thread.sleep(3000);
				} catch (InterruptedException interrupted) {
					return;
				}
			}
		}
	}

	/** Plays, pauses or skips, on the player shown. */
	public static void control(Action action) {
		MediaTrack shown = track;
		Thread thread = new Thread(() -> {
			try {
				if (WINDOWS) {
					run(List.of("powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-Command",
						WINDOWS_PREAMBLE + "$s = $manager.GetCurrentSession(); if ($s) { Await ($s." + action.windows + "()) ([bool]) | Out-Null }"), 15);
				} else if (shown != null && gdbus() != null) {
					run(List.of(gdbus(), "call", "--session", "--dest", shown.player(), "--object-path", "/org/mpris/MediaPlayer2", "--method",
						"org.mpris.MediaPlayer2.Player." + action.mpris), 5);
				}
			} catch (IOException e) {
				OrbitClient.LOGGER.debug("Media: {} failed: {}", action, e.toString());
			}
		}, "Orbit media control");
		thread.setDaemon(true);
		thread.start();
	}

	// ---------------------------------------------------------------- Linux: MPRIS through gdbus

	private static @Nullable String gdbusPath;
	private static boolean gdbusLooked;

	private static synchronized @Nullable String gdbus() {
		if (!gdbusLooked) {
			gdbusLooked = true;
			for (String folder : System.getenv().getOrDefault("PATH", "/usr/bin:/bin").split(File.pathSeparator)) {
				Path candidate = Path.of(folder, "gdbus");
				if (Files.isExecutable(candidate)) {
					gdbusPath = candidate.toString();
					break;
				}
			}
		}
		return gdbusPath;
	}

	/** What each player showed last, and the position it sent then (see MediaTrack.after). */
	private record Seen(MediaTrack shown, long reported) {
	}

	private static final java.util.Map<String, Seen> SEEN = new java.util.HashMap<>();

	/**
	 * The player to show: the best of those that play, else of those paused (a browser's tab is often there twice: the
	 * browser's own entry and the desktop's browser integration, which has the cover and the artist).
	 */
	private static @Nullable MediaTrack readMpris() throws IOException {
		String names = run(List.of(gdbus(), "call", "--session", "--dest", "org.freedesktop.DBus", "--object-path", "/org/freedesktop/DBus", "--method",
			"org.freedesktop.DBus.ListNames"), 5);
		MediaTrack best = null;
		long now = System.currentTimeMillis();
		List<String> players = MediaTrack.players(names);
		SEEN.keySet().retainAll(players);
		for (String player : players) {
			String state = run(List.of(gdbus(), "call", "--session", "--dest", player, "--object-path", "/org/mpris/MediaPlayer2", "--method",
				"org.freedesktop.DBus.Properties.GetAll", "org.mpris.MediaPlayer2.Player"), 5);
			MediaTrack found = MediaTrack.fromMpris(player, state, now);
			if (found == null) {
				SEEN.remove(player);
				continue;
			}
			Seen seen = SEEN.get(player);
			MediaTrack shown = seen == null ? found : found.after(seen.shown(), seen.reported());
			SEEN.put(player, new Seen(shown, found.positionMs()));
			if (best == null || shown.quality() > best.quality()) {
				best = shown;
			}
		}
		return best;
	}

	private static String run(List<String> command, int seconds) throws IOException {
		Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
		try {
			byte[] out = process.getInputStream().readNBytes(1 << 20);
			if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
				process.destroy();
			}
			return new String(out, StandardCharsets.UTF_8);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			process.destroy();
			throw new IOException("interrupted");
		}
	}

	// ---------------------------------------------------------------- Windows: the system media controls through PowerShell

	/** The WinRT media session manager in PowerShell, with a helper to wait on its asynchronous calls. */
	private static final String WINDOWS_PREAMBLE = String.join("\n",
		"[Console]::OutputEncoding = [System.Text.Encoding]::UTF8",
		"Add-Type -AssemblyName System.Runtime.WindowsRuntime",
		"$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | ? { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and "
			+ "$_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]",
		"function Await($op, [Type]$type) { $task = $asTask.MakeGenericMethod($type).Invoke($null, @($op)); $task.Wait(-1) | Out-Null; $task.Result }",
		"[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime] | Out-Null",
		"$manager = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) "
			+ "([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])",
		"");

	/** Prints a line a second (see MediaTrack.fromScriptLine); the cover is written to a file when the track changes. */
	private static final String WINDOWS_READER = WINDOWS_PREAMBLE + String.join("\n",
		"[Windows.Storage.Streams.IRandomAccessStreamWithContentType,Windows.Storage.Streams,ContentType=WindowsRuntime] | Out-Null",
		"$cover = Join-Path $env:TEMP 'orbit-media-cover'",
		"$last = ''",
		"while ($true) {",
		"  try {",
		"    $s = $manager.GetCurrentSession()",
		"    if (-not $s) { [Console]::Out.WriteLine('-') } else {",
		"      $p = Await ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])",
		"      $t = $s.GetTimelineProperties(); $i = $s.GetPlaybackInfo()",
		"      $key = $p.Title + '|' + $p.Artist",
		"      $file = ''",
		"      if ($p.Thumbnail) {",
		"        $file = $cover + '-' + [Math]::Abs($key.GetHashCode()) + '.img'",
		"        if ($key -ne $last -or -not (Test-Path $file)) {",
		"          $stream = Await ($p.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])",
		"          $in = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($stream); $out = [System.IO.File]::Create($file); $in.CopyTo($out); $out.Close(); $in.Close()",
		"        }",
		"      }",
		"      $last = $key",
		"      $clean = { param($x) ([string]$x) -replace \"[`t`r`n]\", ' ' }",
		"      $playing = if ([string]$i.PlaybackStatus -eq 'Playing') { '1' } else { '0' }",
		"      [Console]::Out.WriteLine((& $clean $s.SourceAppUserModelId) + \"`t\" + (& $clean $p.Title) + \"`t\" + (& $clean $p.Artist) + \"`t\" + (& $clean $p.AlbumTitle) + \"`t\" + $file + \"`t\" + "
			+ "[long]$t.EndTime.TotalMilliseconds + \"`t\" + [long]$t.Position.TotalMilliseconds + \"`t\" + $playing)",
		"    }",
		"  } catch { [Console]::Out.WriteLine('-') }",
		"  [Console]::Out.Flush()",
		"  Start-Sleep -Milliseconds 1000",
		"}");

	private static void readWindows() throws IOException, InterruptedException {
		Process reader = windowsReader;
		if (reader == null || !reader.isAlive()) {
			reader = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-Command", WINDOWS_READER)
				.redirectErrorStream(true).start();
			windowsReader = reader;
		}
		BufferedReader lines = new BufferedReader(new InputStreamReader(reader.getInputStream(), StandardCharsets.UTF_8));
		String line;
		while ((line = lines.readLine()) != null) {
			MediaTrack read = MediaTrack.fromScriptLine(line, System.currentTimeMillis());
			// Windows' timeline is only updated now and then: the position read counts from its own last update.
			track = read == null ? null : read.art() == null ? read : new MediaTrack(read.player(), read.title(), read.artist(), read.album(),
				Path.of(read.art()).toUri().toString(), null, read.lengthMs(), read.positionMs(), read.playing(), read.readAt());
			BooleanSupplier needed = wanted;
			if (needed == null || !needed.getAsBoolean()) {
				return;
			}
		}
		Thread.sleep(3000);
	}

	private static synchronized void stopWindowsReader() {
		if (windowsReader != null) {
			windowsReader.destroy();
			windowsReader = null;
		}
	}

	// ---------------------------------------------------------------- covers

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();
	private static final Identifier COVER = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "media_cover");
	private static @Nullable String coverOf;
	private static boolean coverReady;
	private static final List<String> LOADING = new ArrayList<>();

	/** The track's cover as a texture (null while it loads, or when there is none): its own, else the stand-in. */
	public static synchronized @Nullable Identifier cover(MediaTrack track) {
		List<String> candidates = new ArrayList<>();
		for (String art : new String[] {track.art(), track.fallbackArt()}) {
			if (art != null && !art.isBlank()) {
				candidates.add(art);
			}
		}
		if (candidates.isEmpty()) {
			return null;
		}
		String key = String.join("\n", candidates);
		if (!key.equals(coverOf) && !LOADING.contains(key)) {
			LOADING.add(key);
			Thread thread = new Thread(() -> loadCover(key, candidates), "Orbit media cover");
			thread.setDaemon(true);
			thread.start();
		}
		return coverReady && key.equals(coverOf) ? COVER : null;
	}

	/** The first of the addresses that can be read. */
	private static void loadCover(String key, List<String> candidates) {
		for (String art : candidates) {
			try {
				byte[] png = asPng(download(art));
				Minecraft.getInstance().execute(() -> {
					try {
						OrbitImage image = OrbitImage.read(png);
						synchronized (SystemMedia.class) {
							OrbitTextures.release(COVER);
							OrbitTextures.register(COVER, "media cover", image);
							coverOf = key;
							coverReady = true;
							LOADING.remove(key);
						}
					} catch (IOException | RuntimeException e) {
						coverFailed(key);
					}
				});
				return;
			} catch (Exception e) {
				OrbitClient.LOGGER.debug("Media: no cover from {}: {}", art, e.toString());
			}
		}
		coverFailed(key);
	}

	private static byte[] download(String art) throws IOException, InterruptedException {
		URI uri = URI.create(art);
		if ("file".equals(uri.getScheme())) {
			Path path = Path.of(uri);
			if (Files.size(path) > 8 << 20) {
				throw new IOException("too large");
			}
			return Files.readAllBytes(path);
		}
		if ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) {
			HttpResponse<byte[]> response = HTTP.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
			if (response.statusCode() != 200 || response.body().length > 8 << 20) {
				throw new IOException("answered " + response.statusCode());
			}
			return response.body();
		}
		throw new IOException("not a file or web address");
	}

	private static synchronized void coverFailed(String key) {
		coverOf = key;
		coverReady = false;
		LOADING.remove(key);
	}

	/** Covers are often JPEG (Minecraft reads only PNG), and video thumbnails wide: the middle square, as a PNG. */
	private static byte[] asPng(byte[] bytes) throws IOException {
		java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
		if (image == null) {
			throw new IOException("not an image");
		}
		int side = Math.min(image.getWidth(), image.getHeight());
		int fromX = (image.getWidth() - side) / 2;
		int fromY = (image.getHeight() - side) / 2;
		// Small enough for the HUD.
		int size = Math.min(128, side);
		java.awt.image.BufferedImage scaled = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		java.awt.Graphics2D graphics = scaled.createGraphics();
		graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		graphics.drawImage(image, 0, 0, size, size, fromX, fromY, fromX + side, fromY + side, null);
		graphics.dispose();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		javax.imageio.ImageIO.write(scaled, "png", out);
		return out.toByteArray();
	}
}
