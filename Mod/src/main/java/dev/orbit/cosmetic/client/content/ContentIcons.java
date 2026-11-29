package dev.orbit.cosmetic.client.content;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.cosmetic.client.net.OrbitCloud;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Project icons for the Content menu. The sources' icons are often WebP, which Minecraft cannot read: Orbit Cloud
 * turns them into small PNGs (only from the sources' own image hosts). Each is loaded once, then kept as a texture.
 */
public final class ContentIcons {
	private static final Object LOADING = new Object();
	private static final Map<String, Object> ICONS = new HashMap<>();
	private static final ExecutorService WORKER = Executors.newFixedThreadPool(3, runnable -> {
		Thread thread = new Thread(runnable, "Orbit content icons");
		thread.setDaemon(true);
		return thread;
	});
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();
	private static int count;

	private ContentIcons() {
	}

	/** The icon's texture, or null while it loads (or when there is none). */
	public static @Nullable Identifier get(@Nullable String url) {
		if (url == null || url.isBlank()) {
			return null;
		}
		Object known = ICONS.get(url);
		if (known instanceof Identifier id) {
			return id;
		}
		if (known == null && !OrbitClient.get().config().cloudAllowed()) {
			return null;
		}
		if (known == null) {
			ICONS.put(url, LOADING);
			WORKER.execute(() -> load(url));
		}
		return null;
	}

	private static void load(String url) {
		try {
			URI uri = URI.create(OrbitCloud.url() + "/v1/content/icon?url=" + URLEncoder.encode(url, StandardCharsets.UTF_8));
			HttpResponse<byte[]> response = HTTP.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
			if (response.statusCode() != 200) {
				throw new java.io.IOException("answered " + response.statusCode());
			}
			byte[] png = response.body();
			Minecraft.getInstance().execute(() -> {
				try {
					OrbitImage image = OrbitImage.read(png);
					Identifier id = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "content_icon/" + (count++));
					OrbitTextures.register(id, "content icon", image);
					ICONS.put(url, id);
				} catch (java.io.IOException | RuntimeException e) {
					ICONS.put(url, Boolean.FALSE);
				}
			});
		} catch (Exception e) {
			Minecraft.getInstance().execute(() -> ICONS.put(url, Boolean.FALSE));
		}
	}
}
