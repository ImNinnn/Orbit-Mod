package dev.orbit.cosmetic.common.account;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.common.util.Json;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * Signing in with a Microsoft account, as Galaxy Launcher does (with its Entra ID application, which Microsoft allows
 * to sign players into Minecraft): a code the player enters at microsoft.com/link (on any device: no password goes
 * through Orbit), then Xbox Live, then Minecraft's own token and the player's profile. The Microsoft refresh token
 * renews the session later without asking again.
 */
public final class MicrosoftAuth {
	/** Galaxy Launcher's Entra ID application. */
	public static final String CLIENT_ID = "f5fffe99-b7a7-475e-aeac-8bf4232a26be";
	private static final String SCOPE = "XboxLive.SignIn XboxLive.offline_access";
	private static final String LOGIN = "https://login.microsoftonline.com/consumers/oauth2/v2.0/";
	private static final Map<String, String> FORM = Map.of("Content-Type", "application/x-www-form-urlencoded", "Accept", "application/json");
	private static final Map<String, String> JSON = Map.of("Content-Type", "application/json", "Accept", "application/json");

	private final AuthHttp http;

	public MicrosoftAuth(AuthHttp http) {
		this.http = http;
	}

	/** What the player enters, and where; the code is good until {@code expiresAt} (ms). */
	public record DeviceCode(String userCode, String deviceCode, String verificationUri, int interval, long expiresAt) {
		/** The page with the code already filled in. */
		public String directUri() {
			return verificationUri + "?otc=" + URLEncoder.encode(userCode, StandardCharsets.UTF_8);
		}
	}

	/** Microsoft's tokens: the access token for Xbox Live, and the refresh token that renews it. */
	public record MicrosoftTokens(String accessToken, @Nullable String refreshToken) {
	}

	/** A Minecraft session: the token Minecraft plays with (good until {@code expiresAt}, ms) and the profile. */
	public record Session(String accessToken, long expiresAt, UUID uuid, String name, @Nullable String skinUrl, @Nullable String refreshToken) {
	}

	/** A Minecraft profile (the account's name and skin), from its token. */
	public record Profile(UUID uuid, String name, @Nullable String skinUrl) {
	}

	public DeviceCode startDeviceCode() throws AuthException {
		JsonObject body = json(post(LOGIN + "devicecode", FORM, form("client_id", CLIENT_ID, "scope", SCOPE)), "the sign-in code");
		long now = System.currentTimeMillis();
		return new DeviceCode(text(body, "user_code"), text(body, "device_code"), text(body, "verification_uri"), Math.max(1, number(body, "interval", 5)),
			now + number(body, "expires_in", 900) * 1000L);
	}

	/**
	 * Asks whether the player entered the code: the tokens once they did, null while they have not yet (ask again
	 * after the interval), an exception when they declined or the code ran out.
	 */
	public @Nullable MicrosoftTokens pollDeviceCode(DeviceCode code) throws AuthException {
		AuthHttp.Response response = send("POST", LOGIN + "token", FORM,
			form("client_id", CLIENT_ID, "grant_type", "urn:ietf:params:oauth:grant-type:device_code", "device_code", code.deviceCode()));
		JsonObject body = parse(response.body());
		if (response.ok()) {
			return tokens(body);
		}
		String error = body == null ? "" : text(body, "error");
		switch (error) {
			case "authorization_pending":
			case "slow_down":
				return null;
			case "authorization_declined":
			case "expired_token":
			case "bad_verification_code":
				throw new AuthException(AuthException.Reason.DECLINED, error);
			default:
				throw failure(response, "Microsoft sign-in");
		}
	}

	/** New tokens from a refresh token (it may change: keep the new one). */
	public MicrosoftTokens refresh(String refreshToken) throws AuthException {
		AuthHttp.Response response = send("POST", LOGIN + "token", FORM,
			form("client_id", CLIENT_ID, "grant_type", "refresh_token", "refresh_token", refreshToken, "scope", SCOPE));
		if (response.status() == 400 || response.status() == 401) {
			throw new AuthException(AuthException.Reason.EXPIRED, "the Microsoft session ended");
		}
		if (!response.ok()) {
			throw failure(response, "Microsoft sign-in");
		}
		return tokens(json(response, "Microsoft sign-in"));
	}

	private MicrosoftTokens tokens(@Nullable JsonObject body) throws AuthException {
		if (body == null || text(body, "access_token").isEmpty()) {
			throw new AuthException(AuthException.Reason.OTHER, "Microsoft gave no token");
		}
		String refresh = text(body, "refresh_token");
		return new MicrosoftTokens(text(body, "access_token"), refresh.isEmpty() ? null : refresh);
	}

	/** From Microsoft's tokens to a Minecraft session: Xbox Live, its token for Minecraft, Minecraft's token, the profile. */
	public Session minecraft(MicrosoftTokens microsoft) throws AuthException {
		JsonObject user = new JsonObject();
		JsonObject properties = new JsonObject();
		properties.addProperty("AuthMethod", "RPS");
		properties.addProperty("SiteName", "user.auth.xboxlive.com");
		properties.addProperty("RpsTicket", "d=" + microsoft.accessToken());
		user.add("Properties", properties);
		user.addProperty("RelyingParty", "http://auth.xboxlive.com");
		user.addProperty("TokenType", "JWT");
		JsonObject xbox = json(post("https://user.auth.xboxlive.com/user/authenticate", Map.of("Content-Type", "application/json", "Accept", "application/json",
			"x-xbl-contract-version", "1"), user.toString()), "Xbox Live");

		JsonObject authorize = new JsonObject();
		JsonObject xstsProperties = new JsonObject();
		xstsProperties.addProperty("SandboxId", "RETAIL");
		JsonArray tokens = new JsonArray();
		tokens.add(text(xbox, "Token"));
		xstsProperties.add("UserTokens", tokens);
		authorize.add("Properties", xstsProperties);
		authorize.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
		authorize.addProperty("TokenType", "JWT");
		AuthHttp.Response xstsResponse = send("POST", "https://xsts.auth.xboxlive.com/xsts/authorize", JSON, authorize.toString());
		if (xstsResponse.status() == 401) {
			throw xboxRefusal(parse(xstsResponse.body()));
		}
		JsonObject xsts = json(xstsResponse, "Xbox Live");
		String userHash = userHash(xsts);

		JsonObject login = new JsonObject();
		login.addProperty("xtoken", "XBL3.0 x=" + userHash + ";" + text(xsts, "Token"));
		login.addProperty("platform", "PC_LAUNCHER");
		JsonObject minecraft = json(post("https://api.minecraftservices.com/launcher/login", JSON, login.toString()), "Minecraft");
		String token = text(minecraft, "access_token");
		long expiresAt = System.currentTimeMillis() + number(minecraft, "expires_in", 86_400) * 1000L;
		Profile profile = profile(token);
		return new Session(token, expiresAt, profile.uuid(), profile.name(), profile.skinUrl(), microsoft.refreshToken());
	}

	/** The profile of a Minecraft token: also tells whether a token (one a launcher gave) still works. */
	public Profile profile(String minecraftToken) throws AuthException {
		AuthHttp.Response response = send("GET", "https://api.minecraftservices.com/minecraft/profile",
			Map.of("Authorization", "Bearer " + minecraftToken, "Accept", "application/json"), null);
		if (response.status() == 404) {
			throw new AuthException(AuthException.Reason.NOT_OWNED, "no Minecraft: Java Edition on this account");
		}
		if (response.status() == 401) {
			throw new AuthException(AuthException.Reason.EXPIRED, "the Minecraft session ended");
		}
		JsonObject body = json(response, "Minecraft");
		String skin = null;
		if (body.get("skins") instanceof JsonArray skins) {
			for (JsonElement element : skins) {
				if (element.isJsonObject() && "ACTIVE".equals(text(element.getAsJsonObject(), "state"))) {
					skin = text(element.getAsJsonObject(), "url");
				}
			}
		}
		return new Profile(uuid(text(body, "id")), text(body, "name"), skin);
	}

	/** Minecraft's UUIDs come without dashes. */
	public static UUID uuid(String id) {
		String plain = id.replace("-", "");
		if (plain.length() != 32) {
			throw new IllegalArgumentException("not a UUID: " + id);
		}
		return new UUID(Long.parseUnsignedLong(plain.substring(0, 16), 16), Long.parseUnsignedLong(plain.substring(16), 16));
	}

	/** Xbox Live's refusals, by their XErr numbers. */
	private static AuthException xboxRefusal(@Nullable JsonObject body) {
		long code = body == null ? 0 : number(body, "XErr", 0L);
		if (code == 2148916233L) {
			return new AuthException(AuthException.Reason.NO_XBOX, "no Xbox profile");
		}
		if (code == 2148916238L) {
			return new AuthException(AuthException.Reason.CHILD, "a child account outside a family");
		}
		if (code == 2148916235L) {
			return new AuthException(AuthException.Reason.COUNTRY, "Xbox Live is not available in this country");
		}
		if (code == 2148916236L || code == 2148916237L) {
			return new AuthException(AuthException.Reason.VERIFY, "the account needs verifying");
		}
		return new AuthException(AuthException.Reason.OTHER, "Xbox Live refused (" + code + ")");
	}

	private static String userHash(JsonObject xsts) throws AuthException {
		if (xsts.get("DisplayClaims") instanceof JsonObject claims && claims.get("xui") instanceof JsonArray xui && !xui.isEmpty() && xui.get(0).isJsonObject()) {
			return text(xui.get(0).getAsJsonObject(), "uhs");
		}
		throw new AuthException(AuthException.Reason.OTHER, "Xbox Live gave no user");
	}

	// ---------------------------------------------------------------- requests

	private AuthHttp.Response post(String url, Map<String, String> headers, String body) throws AuthException {
		AuthHttp.Response response = send("POST", url, headers, body);
		if (!response.ok()) {
			throw failure(response, url);
		}
		return response;
	}

	private AuthHttp.Response send(String method, String url, Map<String, String> headers, @Nullable String body) throws AuthException {
		try {
			return http.send(method, URI.create(url), headers, body);
		} catch (IOException e) {
			throw new AuthException(AuthException.Reason.NETWORK, e.getMessage() == null ? e.toString() : e.getMessage());
		}
	}

	private static AuthException failure(AuthHttp.Response response, String what) {
		if (response.status() == 429) {
			return new AuthException(AuthException.Reason.RATE_LIMITED, "too many sign-ins");
		}
		return new AuthException(AuthException.Reason.OTHER, what + " answered " + response.status());
	}

	private static JsonObject json(AuthHttp.Response response, String what) throws AuthException {
		JsonObject body = parse(response.body());
		if (body == null) {
			throw new AuthException(AuthException.Reason.OTHER, what + " gave an unexpected answer");
		}
		return body;
	}

	private static @Nullable JsonObject parse(String text) {
		try {
			JsonElement element = Json.parseLenient(text, 32);
			return element.isJsonObject() ? element.getAsJsonObject() : null;
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static String form(String... pairs) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < pairs.length; i += 2) {
			out.append(i == 0 ? "" : "&").append(URLEncoder.encode(pairs[i], StandardCharsets.UTF_8)).append('=')
				.append(URLEncoder.encode(pairs[i + 1], StandardCharsets.UTF_8));
		}
		return out.toString();
	}

	static String text(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
	}

	private static long number(JsonObject json, String key, long fallback) {
		JsonElement value = json.get(key);
		try {
			return value != null && value.isJsonPrimitive() ? value.getAsLong() : fallback;
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static int number(JsonObject json, String key, int fallback) {
		return (int) number(json, key, (long) fallback);
	}
}
