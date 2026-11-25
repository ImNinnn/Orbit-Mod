package dev.orbit.cosmetic.common.account;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.common.util.Json;
import org.jspecify.annotations.Nullable;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * The accounts, in gg.orbit.mod (every instance and launcher of this computer user sees them): accounts.json, with
 * each account's tokens encrypted (AES-GCM) with a key in accounts.key. Both files are readable by this user only.
 * This keeps tokens out of anything that copies the file without the key (backups, a shared screenshot of the
 * folder); software running as this user can read both, as it can any launcher's accounts.
 */
public final class AccountStore {
	private static final int VERSION = 1;
	private final Path file;
	private final Path keyFile;
	private final List<StoredAccount> accounts = new ArrayList<>();
	private @Nullable UUID current;

	public AccountStore(Path folder) {
		this.file = folder.resolve("accounts.json");
		this.keyFile = folder.resolve("accounts.key");
	}

	public synchronized List<StoredAccount> accounts() {
		List<StoredAccount> sorted = new ArrayList<>(accounts);
		sorted.sort(Comparator.comparingLong((StoredAccount account) -> -account.lastUsed).thenComparing(account -> account.name.toLowerCase(java.util.Locale.ROOT)));
		return sorted;
	}

	public synchronized @Nullable StoredAccount get(UUID uuid) {
		for (StoredAccount account : accounts) {
			if (account.uuid.equals(uuid)) {
				return account;
			}
		}
		return null;
	}

	/** Adds an account, or replaces the one with its UUID (keeping when it was added, and what the new one lacks). */
	public synchronized StoredAccount put(StoredAccount account) {
		StoredAccount old = get(account.uuid);
		if (old != null) {
			accounts.remove(old);
			account.added = old.added;
			account.lastUsed = Math.max(account.lastUsed, old.lastUsed);
			if (account.refreshToken == null && old.kind == account.kind) {
				account.refreshToken = old.refreshToken;
				account.clientId = old.clientId;
			}
			if (account.skinUrl == null) {
				account.skinUrl = old.skinUrl;
			}
		}
		accounts.add(account);
		return account;
	}

	public synchronized void remove(UUID uuid) {
		accounts.removeIf(account -> account.uuid.equals(uuid));
	}

	/** The account the game plays with now (as Orbit last set or saw it). */
	public synchronized @Nullable UUID current() {
		return current;
	}

	public synchronized void setCurrent(@Nullable UUID uuid) {
		current = uuid;
	}

	// ---------------------------------------------------------------- the files

	public synchronized void load() throws IOException {
		accounts.clear();
		if (!Files.isRegularFile(file)) {
			return;
		}
		JsonObject root = Json.parseLenient(Files.readString(file, StandardCharsets.UTF_8), 16).getAsJsonObject();
		byte[] key = Files.isRegularFile(keyFile) ? Base64.getDecoder().decode(Files.readString(keyFile).strip()) : null;
		if (root.get("accounts") instanceof JsonArray list) {
			for (JsonElement element : list) {
				try {
					accounts.add(read(element.getAsJsonObject(), key));
				} catch (RuntimeException | GeneralSecurityException e) {
					// One broken entry does not lose the others.
				}
			}
		}
	}

	public synchronized void save() throws IOException {
		Files.createDirectories(file.getParent());
		byte[] key = key();
		JsonObject root = new JsonObject();
		root.addProperty("version", VERSION);
		JsonArray list = new JsonArray();
		try {
			for (StoredAccount account : accounts) {
				list.add(write(account, key));
			}
		} catch (GeneralSecurityException e) {
			throw new IOException("could not encrypt the accounts", e);
		}
		root.add("accounts", list);
		Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(temporary, root.toString(), StandardCharsets.UTF_8);
		ownerOnly(temporary);
		Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	/** The encryption key, made the first time. */
	private byte[] key() throws IOException {
		if (Files.isRegularFile(keyFile)) {
			return Base64.getDecoder().decode(Files.readString(keyFile).strip());
		}
		byte[] key = new byte[32];
		new SecureRandom().nextBytes(key);
		Files.writeString(keyFile, Base64.getEncoder().encodeToString(key));
		ownerOnly(keyFile);
		return key;
	}

	private static void ownerOnly(Path path) {
		if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
			try {
				Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
			} catch (IOException | UnsupportedOperationException e) {
				// Windows keeps a user's AppData to them.
			}
		}
	}

	private static JsonObject write(StoredAccount account, byte[] key) throws GeneralSecurityException {
		JsonObject json = new JsonObject();
		json.addProperty("uuid", account.uuid.toString());
		json.addProperty("name", account.name);
		json.addProperty("kind", account.kind.name().toLowerCase(java.util.Locale.ROOT));
		json.addProperty("source", account.source);
		json.addProperty("added", account.added);
		json.addProperty("last_used", account.lastUsed);
		if (account.skinUrl != null) {
			json.addProperty("skin", account.skinUrl);
		}
		JsonObject secrets = new JsonObject();
		if (account.accessToken != null) {
			secrets.addProperty("access_token", account.accessToken);
			secrets.addProperty("access_expires", account.accessExpires);
		}
		if (account.refreshToken != null) {
			secrets.addProperty("refresh_token", account.refreshToken);
		}
		if (account.clientId != null) {
			secrets.addProperty("client_id", account.clientId);
		}
		if (secrets.size() > 0) {
			json.addProperty("secrets", encrypt(secrets.toString(), key, account.uuid));
		}
		return json;
	}

	private static StoredAccount read(JsonObject json, byte @Nullable [] key) throws GeneralSecurityException {
		UUID uuid = UUID.fromString(json.get("uuid").getAsString());
		StoredAccount account = new StoredAccount(uuid, json.get("name").getAsString(),
			StoredAccount.Kind.valueOf(json.get("kind").getAsString().toUpperCase(java.util.Locale.ROOT)), json.has("source") ? json.get("source").getAsString() : "");
		account.added = json.has("added") ? json.get("added").getAsLong() : 0;
		account.lastUsed = json.has("last_used") ? json.get("last_used").getAsLong() : 0;
		account.skinUrl = json.has("skin") ? json.get("skin").getAsString() : null;
		if (json.has("secrets") && key != null) {
			JsonObject secrets = Json.parseLenient(decrypt(json.get("secrets").getAsString(), key, uuid), 4).getAsJsonObject();
			account.accessToken = secrets.has("access_token") ? secrets.get("access_token").getAsString() : null;
			account.accessExpires = secrets.has("access_expires") ? secrets.get("access_expires").getAsLong() : 0;
			account.refreshToken = secrets.has("refresh_token") ? secrets.get("refresh_token").getAsString() : null;
			account.clientId = secrets.has("client_id") ? secrets.get("client_id").getAsString() : null;
		}
		return account;
	}

	/** AES-GCM, a fresh nonce each time, the account's UUID bound in (secrets cannot be moved to another account). */
	private static String encrypt(String text, byte[] key, UUID uuid) throws GeneralSecurityException {
		byte[] nonce = new byte[12];
		new SecureRandom().nextBytes(nonce);
		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
		cipher.updateAAD(uuid.toString().getBytes(StandardCharsets.UTF_8));
		byte[] sealed = cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
		byte[] out = new byte[nonce.length + sealed.length];
		System.arraycopy(nonce, 0, out, 0, nonce.length);
		System.arraycopy(sealed, 0, out, nonce.length, sealed.length);
		return Base64.getEncoder().encodeToString(out);
	}

	private static String decrypt(String text, byte[] key, UUID uuid) throws GeneralSecurityException {
		byte[] in = Base64.getDecoder().decode(text);
		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, in, 0, 12));
		cipher.updateAAD(uuid.toString().getBytes(StandardCharsets.UTF_8));
		return new String(cipher.doFinal(in, 12, in.length - 12), StandardCharsets.UTF_8);
	}
}
