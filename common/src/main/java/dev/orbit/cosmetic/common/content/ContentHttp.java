package dev.orbit.cosmetic.common.content;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** The web requests the sources make (an interface, so tests can answer them). */
public interface ContentHttp {
	/** The answer's body; an IOException for anything but 2xx. */
	String get(URI uri, Map<String, String> headers) throws IOException;

	String postJson(URI uri, String json, Map<String, String> headers) throws IOException;

	/** Java's HTTP client, with a user agent identifying Orbit (Modrinth asks for one). */
	static ContentHttp jdk(String userAgent) {
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();
		return new ContentHttp() {
			@Override
			public String get(URI uri, Map<String, String> headers) throws IOException {
				return send(HttpRequest.newBuilder(uri).GET(), headers);
			}

			@Override
			public String postJson(URI uri, String json, Map<String, String> headers) throws IOException {
				return send(HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.ofString(json)).header("Content-Type", "application/json"), headers);
			}

			private String send(HttpRequest.Builder builder, Map<String, String> headers) throws IOException {
				builder.timeout(Duration.ofSeconds(20)).header("User-Agent", userAgent).header("Accept", "application/json");
				headers.forEach(builder::header);
				try {
					HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
					if (response.statusCode() / 100 != 2) {
						throw new IOException("answered " + response.statusCode());
					}
					return response.body();
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					throw new IOException("interrupted");
				}
			}
		};
	}
}
