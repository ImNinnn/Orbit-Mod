package dev.orbit.cosmetic.common.discord;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A player's own Discord application: Discord lets its owner and testers read their call through it, where Orbit's may
 * not. The permission is completed with Discord directly: with the application's secret, or without one when it is set
 * as a public client (a one-time proof, PKCE, stands in for the secret).
 */
public record DiscordApp(String id, String secret) {
	/** What the application's Redirects must list. */
	public static final String REDIRECT = "http://127.0.0.1";
	public static final String TOKEN_URL = "https://discord.com/api/oauth2/token";
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

	/** An application's ID is a long number. */
	public static boolean validId(String id) {
		return id.matches("\\d{17,20}");
	}

	public static boolean validSecret(String secret) {
		return secret.isEmpty() || secret.matches("[A-Za-z0-9_-]{16,128}");
	}

	public boolean publicClient() {
		return secret.isEmpty();
	}

	/** A new proof for one permission. */
	public static String verifier() {
		byte[] random = new byte[48];
		new SecureRandom().nextBytes(random);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
	}

	/** What is shown of a proof when the permission is asked for. */
	public static String challenge(String verifier) {
		try {
			return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	/** The token for a code (with its proof), or a new one for a refresh token. Blocks. */
	public DiscordCall.Token exchange(String url, @Nullable String code, @Nullable String refresh, @Nullable String verifier, long now) throws IOException {
		Map<String, String> form = new LinkedHashMap<>();
		form.put("client_id", id);
		if (!secret.isEmpty()) {
			form.put("client_secret", secret);
		}
		if (code != null) {
			form.put("grant_type", "authorization_code");
			form.put("code", code);
			form.put("redirect_uri", REDIRECT);
			if (verifier != null) {
				form.put("code_verifier", verifier);
			}
		} else {
			form.put("grant_type", "refresh_token");
			form.put("refresh_token", refresh == null ? "" : refresh);
		}
		StringBuilder body = new StringBuilder();
		form.forEach((key, value) -> body.append(body.isEmpty() ? "" : "&").append(key).append('=').append(URLEncoder.encode(value, StandardCharsets.UTF_8)));
		HttpResponse<String> response;
		try {
			response = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).header("Content-Type", "application/x-www-form-urlencoded")
				.header("User-Agent", "OrbitMod (+https://orbitcosmetics.dev)").POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(), HttpResponse.BodyHandlers.ofString());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted");
		}
		try {
			JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
			if (response.statusCode() != 200) {
				// Only Discord's word for it ("invalid_client"), never what was sent.
				throw new IOException(json.has("error") && json.get("error").getAsString().matches("[a-z_]{1,40}") ? json.get("error").getAsString() : "Discord answered " + response.statusCode());
			}
			return new DiscordCall.Token(json.get("access_token").getAsString(), json.get("refresh_token").getAsString(), now + json.get("expires_in").getAsLong() * 1000);
		} catch (RuntimeException e) {
			throw new IOException("Discord answered " + response.statusCode());
		}
	}
}
