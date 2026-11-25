package dev.orbit.cosmetic.common.account;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.common.util.Json;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Accounts other launchers keep, for importing them (only when the player agrees): Prism Launcher and its family
 * (MultiMC, PolyMC, Galaxy Launcher) in their accounts.json, and Minecraft's own launcher in launcher_accounts.json.
 * {@link #find} only says which launchers have an accounts file; {@link #read} reads one.
 *
 * <p>A Microsoft account comes with its Minecraft token, which works until it runs out (about a day). Galaxy's also
 * comes with a refresh token of the application Orbit uses, so Orbit can renew it; other launchers' refresh tokens
 * belong to their own applications and are left out.
 */
public final class LauncherAccounts {
	/** A launcher with an accounts file. */
	public record Launcher(String name, Path file, Format format) {
	}

	public enum Format {
		/** Prism Launcher's accounts.json (format 3), also MultiMC's, PolyMC's and Galaxy's. */
		PRISM,
		/** Minecraft's own launcher. */
		VANILLA
	}

	/** An account found in a launcher's file. */
	public record Found(StoredAccount account, String launcher) {
	}

	private LauncherAccounts() {
	}

	/**
	 * The launchers with an accounts file on this computer: the one that started this game first (found from its
	 * instance folder, wherever it is), then the usual places.
	 *
	 * @param instanceDir the instance folder a launcher of the MultiMC family gave the game (INST_DIR), or null
	 * @param env         the environment (APPDATA, XDG_DATA_HOME, HOME)
	 */
	public static List<Launcher> find(@Nullable Path instanceDir, Map<String, String> env, String os) {
		Map<Path, Launcher> found = new LinkedHashMap<>();
		if (instanceDir != null) {
			// <launcher>/instances/<instance>: the launcher's accounts are two folders up.
			Path root = instanceDir.toAbsolutePath().normalize().getParent();
			root = root == null ? null : root.getParent();
			if (root != null) {
				add(found, root.getFileName() == null ? "Launcher" : prettyName(root.getFileName().toString()), root.resolve("accounts.json"), Format.PRISM);
			}
		}
		String home = env.getOrDefault("HOME", System.getProperty("user.home", ""));
		List<Path> dataFolders = new ArrayList<>();
		String lower = os.toLowerCase(Locale.ROOT);
		if (lower.startsWith("windows")) {
			if (env.containsKey("APPDATA")) {
				dataFolders.add(Path.of(env.get("APPDATA")));
			}
		} else if (lower.contains("mac")) {
			dataFolders.add(Path.of(home, "Library", "Application Support"));
		} else {
			dataFolders.add(env.containsKey("XDG_DATA_HOME") && !env.get("XDG_DATA_HOME").isBlank() ? Path.of(env.get("XDG_DATA_HOME"))
				: Path.of(home, ".local", "share"));
			dataFolders.add(Path.of(home, ".local", "share"));
			// Flatpak launchers keep their data in their own folder.
			for (String[] flatpak : new String[][] {{"org.prismlauncher.PrismLauncher", "PrismLauncher"},
				{"io.github.galaxylauncher.GalaxyLauncher", "GalaxyLauncher"}, {"org.polymc.PolyMC", "PolyMC"}}) {
				add(found, prettyName(flatpak[1]), Path.of(home, ".var", "app", flatpak[0], "data", flatpak[1], "accounts.json"), Format.PRISM);
			}
		}
		for (Path data : dataFolders) {
			for (String name : List.of("GalaxyLauncher", "PrismLauncher", "PolyMC", "multimc")) {
				add(found, prettyName(name), data.resolve(name).resolve("accounts.json"), Format.PRISM);
			}
			Path vanilla = lower.contains("mac") ? data.resolve("minecraft") : data.resolve(".minecraft");
			add(found, "Minecraft Launcher", vanilla.resolve("launcher_accounts_microsoft_store.json"), Format.VANILLA);
			add(found, "Minecraft Launcher", vanilla.resolve("launcher_accounts.json"), Format.VANILLA);
		}
		if (!lower.startsWith("windows") && !lower.contains("mac")) {
			add(found, "Minecraft Launcher", Path.of(home, ".minecraft", "launcher_accounts.json"), Format.VANILLA);
		}
		return new ArrayList<>(found.values());
	}

	private static void add(Map<Path, Launcher> found, String name, Path file, Format format) {
		Path normalized = file.toAbsolutePath().normalize();
		if (Files.isRegularFile(normalized) && !found.containsKey(normalized)) {
			found.put(normalized, new Launcher(name, normalized, format));
		}
	}

	private static String prettyName(String folder) {
		return switch (folder.toLowerCase(Locale.ROOT)) {
			case "galaxylauncher" -> "Galaxy Launcher";
			case "prismlauncher" -> "Prism Launcher";
			case "polymc" -> "PolyMC";
			case "multimc" -> "MultiMC";
			default -> folder;
		};
	}

	/** The accounts in a launcher's file. */
	public static List<Found> read(Launcher launcher) throws IOException {
		JsonElement root = Json.parseLenient(Files.readString(launcher.file(), StandardCharsets.UTF_8), 32);
		return launcher.format() == Format.PRISM ? readPrism(root, launcher.name()) : readVanilla(root, launcher.name());
	}

	static List<Found> readPrism(JsonElement root, String launcher) {
		List<Found> out = new ArrayList<>();
		if (!root.isJsonObject() || !(root.getAsJsonObject().get("accounts") instanceof com.google.gson.JsonArray list)) {
			return out;
		}
		for (JsonElement element : list) {
			try {
				JsonObject json = element.getAsJsonObject();
				JsonObject profile = json.getAsJsonObject("profile");
				String type = MicrosoftAuth.text(json, "type");
				if (profile == null || MicrosoftAuth.text(profile, "name").isEmpty()) {
					continue;
				}
				String name = MicrosoftAuth.text(profile, "name");
				if (type.equals("Offline")) {
					StoredAccount account = StoredAccount.offline(name);
					account.source = launcher;
					out.add(new Found(account, launcher));
					continue;
				}
				if (!type.equals("MSA")) {
					continue;
				}
				StoredAccount account = new StoredAccount(MicrosoftAuth.uuid(MicrosoftAuth.text(profile, "id")), name, StoredAccount.Kind.MICROSOFT, launcher);
				if (json.get("ygg") instanceof JsonObject ygg && !MicrosoftAuth.text(ygg, "token").isEmpty()) {
					account.accessToken = MicrosoftAuth.text(ygg, "token");
					account.accessExpires = ygg.has("exp") ? ygg.get("exp").getAsLong() * 1000L : 0;
				}
				// Only a refresh token of Orbit's application is any use (Galaxy's).
				String clientId = MicrosoftAuth.text(json, "msa-client-id");
				if (MicrosoftAuth.CLIENT_ID.equals(clientId) && json.get("msa") instanceof JsonObject msa && !MicrosoftAuth.text(msa, "refresh_token").isEmpty()) {
					account.refreshToken = MicrosoftAuth.text(msa, "refresh_token");
					account.clientId = clientId;
				}
				out.add(new Found(account, launcher));
			} catch (RuntimeException e) {
				// An entry this does not understand.
			}
		}
		return out;
	}

	static List<Found> readVanilla(JsonElement root, String launcher) {
		List<Found> out = new ArrayList<>();
		if (!root.isJsonObject() || !(root.getAsJsonObject().get("accounts") instanceof JsonObject accounts)) {
			return out;
		}
		for (Map.Entry<String, JsonElement> entry : accounts.entrySet()) {
			try {
				JsonObject json = entry.getValue().getAsJsonObject();
				JsonObject profile = json.getAsJsonObject("minecraftProfile");
				if (profile == null || MicrosoftAuth.text(profile, "id").isEmpty()) {
					continue;
				}
				StoredAccount account = new StoredAccount(MicrosoftAuth.uuid(MicrosoftAuth.text(profile, "id")), MicrosoftAuth.text(profile, "name"),
					StoredAccount.Kind.MICROSOFT, launcher);
				String token = MicrosoftAuth.text(json, "accessToken");
				if (!token.isEmpty()) {
					account.accessToken = token;
					String expires = MicrosoftAuth.text(json, "accessTokenExpiresAt");
					account.accessExpires = expires.isEmpty() ? 0 : Instant.parse(expires).toEpochMilli();
				}
				out.add(new Found(account, launcher));
			} catch (RuntimeException e) {
				// An entry this does not understand.
			}
		}
		return out;
	}
}
