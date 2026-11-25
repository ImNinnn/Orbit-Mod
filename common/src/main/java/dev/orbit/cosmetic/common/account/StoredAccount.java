package dev.orbit.cosmetic.common.account;

import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * An account the player can switch to: a Microsoft one (its Minecraft token, and the Microsoft refresh token that
 * renews it when Orbit signed it in) or an offline one (a name, for singleplayer and offline-mode servers).
 */
public final class StoredAccount {
	public enum Kind {
		MICROSOFT, OFFLINE
	}

	public final UUID uuid;
	public String name;
	public final Kind kind;
	/** Where it came from: "launch" (the game was started with it), "microsoft", "offline" or a launcher's name. */
	public String source;
	public long added;
	public long lastUsed;
	public @Nullable String skinUrl;
	// Secrets (kept encrypted on disk).
	public @Nullable String accessToken;
	/** When the Minecraft token stops working (ms); 0 when not known. */
	public long accessExpires;
	public @Nullable String refreshToken;
	/** The Entra ID application the refresh token belongs to: only Orbit's (Galaxy's) can renew it. */
	public @Nullable String clientId;

	public StoredAccount(UUID uuid, String name, Kind kind, String source) {
		this.uuid = uuid;
		this.name = name;
		this.kind = kind;
		this.source = source;
		this.added = System.currentTimeMillis();
	}

	public static StoredAccount offline(String name) {
		return new StoredAccount(offlineUuid(name), name, Kind.OFFLINE, "offline");
	}

	/** Minecraft's UUID for an offline name ("OfflinePlayer:" + name, MD5, version 3). */
	public static UUID offlineUuid(String name) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
	}

	/** Valid player names: 3 to 16 letters, digits or underscores. */
	public static boolean validName(String name) {
		return name.matches("[A-Za-z0-9_]{3,16}");
	}

	/** Orbit can renew this account by itself (no new sign-in needed when its token runs out). */
	public boolean renewable() {
		return kind == Kind.MICROSOFT && refreshToken != null && MicrosoftAuth.CLIENT_ID.equals(clientId);
	}

	/** Its Minecraft token still works for a while (by its known end; tokens without one are checked when used). */
	public boolean tokenFresh(long now) {
		return accessToken != null && (accessExpires == 0 || accessExpires - now > 10 * 60_000L);
	}
}
