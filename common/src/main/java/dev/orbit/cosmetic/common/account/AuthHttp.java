package dev.orbit.cosmetic.common.account;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** The web requests of signing in (an interface, so tests can answer them): any status comes back, with its body. */
public interface AuthHttp {
	record Response(int status, String body) {
		public boolean ok() {
			return status >= 200 && status < 300;
		}
	}

	Response send(String method, URI uri, Map<String, String> headers, @Nullable String body) throws IOException;

	static AuthHttp jdk(String userAgent) {
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
		return (method, uri, headers, body) -> {
			HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).header("User-Agent", userAgent)
				.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
			headers.forEach(request::header);
			try {
				HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
				return new Response(response.statusCode(), response.body());
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IOException("interrupted");
			}
		};
	}
}
