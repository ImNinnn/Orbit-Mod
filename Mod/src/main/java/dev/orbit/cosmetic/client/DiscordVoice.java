package dev.orbit.cosmetic.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.cosmetic.client.hud.HudComponent;
import dev.orbit.cosmetic.client.hud.HudLayout;
import dev.orbit.cosmetic.common.discord.DiscordApp;
import dev.orbit.cosmetic.common.discord.DiscordCall;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The player's Discord call for the Discord HUD component: connected only while there is one and the player turned it
 * on. Discord's permission (a token that stays on this computer) is completed through Orbit Cloud, which has the
 * application's secret.
 */
public final class DiscordVoice {
	private static final DiscordCall CALL = new DiscordCall(new DiscordCall.Host() {
		@Override
		public String application() {
			DiscordApp app = ownApp();
			return app != null ? app.id() : DiscordPresence.APP_ID;
		}

		@Override
		public boolean publicClient() {
			DiscordApp app = ownApp();
			return app != null && app.publicClient();
		}

		@Override
		public DiscordCall.@Nullable Token token() {
			return read();
		}

		@Override
		public void save(DiscordCall.@Nullable Token token) {
			write(token);
		}

		@Override
		public DiscordCall.Token exchange(@Nullable String code, @Nullable String refresh, @Nullable String verifier) throws IOException {
			DiscordApp app = ownApp();
			return app != null ? app.exchange(tokenUrl(), code, refresh, verifier, now()) : DiscordVoice.exchange(code, refresh);
		}

		@Override
		public long now() {
			return System.currentTimeMillis();
		}
	});
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	/** Pictures by address: a texture, or FALSE while loading and when there is none. */
	private static final Map<String, Object> PICTURES = new HashMap<>();
	private static int pictures;

	private DiscordVoice() {
	}

	public static DiscordCall.State state() {
		return CALL.state();
	}

	public static String detail() {
		return CALL.detail();
	}

	public static boolean inCall() {
		return CALL.inCall();
	}

	public static List<DiscordCall.Member> members() {
		return CALL.members();
	}

	public static boolean allowed() {
		return OrbitData.settings().discordCall;
	}

	/** The player turns it on (Discord asks them) or off (the permission is forgotten). */
	public static void allow(boolean value) {
		OrbitData.settings().discordCall = value;
		OrbitData.settings().save();
		if (!value) {
			CALL.want(false);
			write(null);
		} else {
			CALL.again();
		}
	}

	/** Every tick. */
	static void tick(Minecraft minecraft) {
		if (minecraft.player != null && minecraft.player.tickCount % 10 != 0) {
			return;
		}
		CALL.want(allowed() && HudLayout.components().stream().anyMatch(component -> component.type == HudComponent.Type.DISCORD && !component.hidden));
	}

	// ---------------------------------------------------------------- the player's own application

	private static @Nullable DiscordApp app;
	private static boolean appRead;

	private static Path appFile() {
		return OrbitData.folder().resolve("discord_app.json");
	}

	/** The player's own Discord application, or null to ask with Orbit's. */
	public static synchronized @Nullable DiscordApp ownApp() {
		if (!appRead) {
			appRead = true;
			try {
				JsonObject json = JsonParser.parseString(Files.readString(appFile(), StandardCharsets.UTF_8)).getAsJsonObject();
				DiscordApp read = new DiscordApp(json.get("id").getAsString(), json.get("secret").getAsString());
				app = DiscordApp.validId(read.id()) && DiscordApp.validSecret(read.secret()) ? read : null;
			} catch (IOException | RuntimeException e) {
				app = null;
			}
		}
		return app;
	}

	/** Asks with this application from now on (null: Orbit's). The permission of the one before is forgotten. */
	public static void useApp(@Nullable DiscordApp value) {
		CALL.want(false);
		synchronized (DiscordVoice.class) {
			write(null);
			app = value;
			appRead = true;
			if (value == null) {
				try {
					Files.deleteIfExists(appFile());
				} catch (IOException e) {
					OrbitClient.LOGGER.warn("Discord call: could not forget the application: {}", e.toString());
				}
			} else {
				JsonObject json = new JsonObject();
				json.addProperty("id", value.id());
				json.addProperty("secret", value.secret());
				writePrivate(appFile(), json);
			}
		}
		// The next tick connects again.
		OrbitData.settings().discordCall = true;
		OrbitData.settings().save();
	}

	private static String tokenUrl() {
		// Development runs may use a stand-in.
		String other = dev.orbit.cosmetic.common.util.Development.property("orbit.discordTokenUrl");
		return other != null ? other : DiscordApp.TOKEN_URL;
	}

	/** Writes a file only this computer user can read. */
	private static void writePrivate(Path file, JsonObject json) {
		try {
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.deleteIfExists(temp);
			if (java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
				Files.createFile(temp, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
			}
			Files.writeString(temp, json.toString(), StandardCharsets.UTF_8);
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Discord call: could not keep {}: {}", file.getFileName(), e.toString());
		}
	}

	// ---------------------------------------------------------------- permission

	private static Path file() {
		return OrbitData.folder().resolve("discord.json");
	}

	private static synchronized DiscordCall.@Nullable Token read() {
		try {
			JsonObject json = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
			DiscordApp own = ownApp();
			String application = json.has("app") ? json.get("app").getAsString() : DiscordPresence.APP_ID;
			if (!application.equals(own != null ? own.id() : DiscordPresence.APP_ID)) {
				// Another application's.
				return null;
			}
			return new DiscordCall.Token(json.get("access").getAsString(), json.get("refresh").getAsString(), json.get("expires").getAsLong());
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	private static synchronized void write(DiscordCall.@Nullable Token token) {
		try {
			if (token == null) {
				Files.deleteIfExists(file());
				return;
			}
			JsonObject json = new JsonObject();
			json.addProperty("access", token.access());
			json.addProperty("refresh", token.refresh());
			json.addProperty("expires", token.expiresAt());
			DiscordApp own = ownApp();
			json.addProperty("app", own != null ? own.id() : DiscordPresence.APP_ID);
			writePrivate(file(), json);
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Discord call: could not forget the permission: {}", e.toString());
		}
	}

	private static DiscordCall.Token exchange(@Nullable String code, @Nullable String refresh) throws IOException {
		JsonObject body = new JsonObject();
		if (code != null) {
			body.addProperty("code", code);
		}
		if (refresh != null) {
			body.addProperty("refresh_token", refresh);
		}
		CompletableFuture<JsonObject> answer = new CompletableFuture<>();
		Minecraft.getInstance().execute(() -> OrbitClient.get().backend().socialCall("POST", "/discord/token", body, answer::complete,
			error -> answer.completeExceptionally(new IOException(error))));
		try {
			JsonObject json = answer.get(40, TimeUnit.SECONDS);
			return new DiscordCall.Token(json.get("access_token").getAsString(), json.get("refresh_token").getAsString(),
				System.currentTimeMillis() + json.get("expires_in").getAsLong() * 1000);
		} catch (ExecutionException e) {
			throw new IOException(e.getCause() == null ? "Orbit Cloud" : e.getCause().getMessage());
		} catch (TimeoutException e) {
			throw new IOException("Orbit Cloud did not answer");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted");
		} catch (RuntimeException e) {
			throw new IOException("Orbit Cloud sent something else");
		}
	}

	// ---------------------------------------------------------------- pictures

	/** A member's picture (their own, or Discord's), or null while it loads. Game thread. */
	public static @Nullable Identifier picture(DiscordCall.Member member) {
		if (!member.id().matches("\\d{1,20}")) {
			return null;
		}
		String address = member.avatar() != null ? "https://cdn.discordapp.com/avatars/" + member.id() + "/" + member.avatar() + ".png?size=64"
			: "https://cdn.discordapp.com/embed/avatars/" + (Long.parseUnsignedLong(member.id()) >>> 22) % 6 + ".png";
		Object known = PICTURES.get(address);
		if (known instanceof Identifier id) {
			return id;
		}
		if (known == null) {
			PICTURES.put(address, Boolean.FALSE);
			Util.ioPool().execute(() -> load(address));
		}
		return null;
	}

	private static void load(String address) {
		try {
			HttpResponse<byte[]> response = HTTP.send(HttpRequest.newBuilder(URI.create(address)).timeout(Duration.ofSeconds(10)).GET().build(),
				HttpResponse.BodyHandlers.ofByteArray());
			if (response.statusCode() != 200 || response.body().length > 2 << 20) {
				return;
			}
			Minecraft.getInstance().execute(() -> {
				try {
					Identifier id = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "discord_face/" + pictures++);
					OrbitTextures.register(id, "discord face", OrbitImage.read(response.body()));
					PICTURES.put(address, id);
				} catch (IOException | RuntimeException e) {
					OrbitClient.LOGGER.debug("Discord call: no picture: {}", e.toString());
				}
			});
		} catch (IOException e) {
			OrbitClient.LOGGER.debug("Discord call: no picture: {}", e.toString());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** What the settings say about the connection. */
	public static Component status() {
		String key = "orbit_cosmetic.discord_call." + state().name().toLowerCase(java.util.Locale.ROOT);
		return state() == DiscordCall.State.FAILED || state() == DiscordCall.State.DENIED ? Component.translatable(key, detail()) : Component.translatable(key);
	}
}
