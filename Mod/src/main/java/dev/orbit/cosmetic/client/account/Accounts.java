package dev.orbit.cosmetic.client.account;

import com.google.gson.JsonObject;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.OrbitData;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.account.AccountStore;
import dev.orbit.cosmetic.common.account.AuthException;
import dev.orbit.cosmetic.common.account.AuthHttp;
import dev.orbit.cosmetic.common.account.LauncherAccounts;
import dev.orbit.cosmetic.common.account.MicrosoftAuth;
import dev.orbit.cosmetic.common.account.StoredAccount;
import dev.orbit.cosmetic.common.util.Json;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The player's accounts (kept in gg.orbit.mod, for every instance): the one the game was started with is added (or
 * its token updated) at launch; more come from signing in with Microsoft, offline names, and other launchers' accounts
 * (only when the player agreed). Switching makes sure the account's token works (renewing it when Orbit can), then
 * swaps Minecraft's session and signs Orbit Cloud in again.
 */
public final class Accounts {
	private static @Nullable Accounts instance;

	private final AccountStore store = new AccountStore(OrbitData.folder());
	private final MicrosoftAuth auth = new MicrosoftAuth(AuthHttp.jdk("OrbitMod/" + OrbitPlatform.version() + " (+https://orbitcosmetics.dev)"));
	private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "Orbit accounts");
		thread.setDaemon(true);
		return thread;
	});
	private boolean started;

	private Accounts() {
	}

	public static synchronized Accounts get() {
		if (instance == null) {
			instance = new Accounts();
		}
		return instance;
	}

	public MicrosoftAuth auth() {
		return auth;
	}

	public ExecutorService worker() {
		return worker;
	}

	/** Every tick: on the first, the accounts are read and the one the game started with is remembered. */
	public void tick() {
		if (started) {
			return;
		}
		started = true;
		try {
			store.load();
		} catch (IOException | RuntimeException e) {
			OrbitClient.LOGGER.warn("Accounts: could not read them: {}", e.toString());
		}
		rememberLaunch();
	}

	/** The game's own account: a Microsoft one when its token is one of Minecraft's (a JWT), else an offline name. */
	private void rememberLaunch() {
		User user = Minecraft.getInstance().getUser();
		UUID uuid = user.getProfileId();
		if (uuid == null || !StoredAccount.validName(user.getName())) {
			return;
		}
		String token = user.getAccessToken();
		long expires = jwtExpiry(token);
		StoredAccount account;
		if (expires > 0) {
			account = new StoredAccount(uuid, user.getName(), StoredAccount.Kind.MICROSOFT, "launch");
			account.accessToken = token;
			account.accessExpires = expires;
		} else {
			account = new StoredAccount(uuid, user.getName(), StoredAccount.Kind.OFFLINE, "launch");
		}
		StoredAccount old = store.get(uuid);
		if (old != null) {
			account.source = old.source;
		}
		account.lastUsed = System.currentTimeMillis();
		store.put(account);
		store.setCurrent(uuid);
		save();
		// The skin and cape chosen in Orbit are this account's (another's when the game last played as someone else).
		OrbitClient.get().state().startedAs(uuid.toString());
		OrbitClient.get().state().save();
	}

	/** When a Minecraft token (a JWT) stops working, from its "exp" claim (ms); 0 when it is not one. */
	static long jwtExpiry(String token) {
		String[] parts = token.split("\\.");
		if (parts.length != 3) {
			return 0;
		}
		try {
			JsonObject claims = Json.parseLenient(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8), 8).getAsJsonObject();
			return claims.has("exp") ? claims.get("exp").getAsLong() * 1000L : 0;
		} catch (RuntimeException e) {
			return 0;
		}
	}

	public List<StoredAccount> accounts() {
		return store.accounts();
	}

	public @Nullable StoredAccount current() {
		UUID uuid = Minecraft.getInstance().getUser().getProfileId();
		return uuid == null ? null : store.get(uuid);
	}

	public boolean isCurrent(StoredAccount account) {
		return account.uuid.equals(Minecraft.getInstance().getUser().getProfileId());
	}

	/** Accounts are switched between worlds only (a world or server belongs to the account it was joined with). */
	public static boolean canSwitch() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level == null && minecraft.getConnection() == null;
	}

	private void save() {
		try {
			store.save();
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Accounts: could not save them: {}", e.toString());
		}
	}

	// ---------------------------------------------------------------- adding and removing

	/** A Microsoft account just signed in. */
	public StoredAccount addSignedIn(MicrosoftAuth.Session session) {
		StoredAccount account = new StoredAccount(session.uuid(), session.name(), StoredAccount.Kind.MICROSOFT, "microsoft");
		account.accessToken = session.accessToken();
		account.accessExpires = session.expiresAt();
		account.refreshToken = session.refreshToken();
		account.clientId = MicrosoftAuth.CLIENT_ID;
		account.skinUrl = session.skinUrl();
		StoredAccount stored = store.put(account);
		save();
		return stored;
	}

	public StoredAccount addOffline(String name) {
		StoredAccount stored = store.put(StoredAccount.offline(name));
		save();
		return stored;
	}

	/** Forgets an account (not the one playing). */
	public void remove(StoredAccount account) {
		if (!isCurrent(account)) {
			store.remove(account.uuid);
			save();
		}
	}

	/** The launchers that have accounts (found by their files; nothing is read yet). */
	public List<LauncherAccounts.Launcher> launchers() {
		String instance = System.getenv("INST_DIR");
		return LauncherAccounts.find(instance == null || instance.isBlank() ? null : Path.of(instance), System.getenv(), System.getProperty("os.name", ""));
	}

	/**
	 * Imports the accounts of the launchers the player chose. An account already here keeps what Orbit can renew it
	 * with; a newer token replaces an older one. Completes with how many were added or updated.
	 */
	public CompletableFuture<Integer> importFrom(List<LauncherAccounts.Launcher> launchers) {
		return CompletableFuture.supplyAsync(() -> {
			int count = 0;
			for (LauncherAccounts.Launcher launcher : launchers) {
				try {
					for (LauncherAccounts.Found found : LauncherAccounts.read(launcher)) {
						StoredAccount imported = found.account();
						StoredAccount old = store.get(imported.uuid);
						if (old != null && old.kind == imported.kind && old.accessExpires >= imported.accessExpires && (old.renewable() || !imported.renewable())) {
							continue;
						}
						store.put(imported);
						count++;
					}
				} catch (IOException | RuntimeException e) {
					OrbitClient.LOGGER.warn("Accounts: could not read {}'s accounts: {}", launcher.name(), e.toString());
				}
			}
			save();
			return count;
		}, worker);
	}

	// ---------------------------------------------------------------- switching

	/**
	 * Switches to an account: its token checked (renewed when it ran out and Orbit can), Minecraft's session swapped,
	 * Orbit Cloud signed in again. Fails with an {@link AuthException} (EXPIRED: sign in again) when it cannot.
	 */
	public CompletableFuture<StoredAccount> switchTo(StoredAccount account) {
		CompletableFuture<StoredAccount> result = new CompletableFuture<>();
		if (!canSwitch()) {
			result.completeExceptionally(new IllegalStateException("leave the world first"));
			return result;
		}
		worker.execute(() -> {
			try {
				if (account.kind == StoredAccount.Kind.MICROSOFT) {
					ensureToken(account);
				}
				SessionSwitch.Prepared prepared = SessionSwitch.prepare(account);
				Minecraft.getInstance().execute(() -> {
					try {
						UUID old = Minecraft.getInstance().getUser().getProfileId();
						SessionSwitch.apply(prepared);
						account.lastUsed = System.currentTimeMillis();
						store.put(account);
						store.setCurrent(account.uuid);
						save();
						OrbitClient.get().accountChanged(old, account.uuid);
						result.complete(account);
					} catch (RuntimeException e) {
						OrbitClient.LOGGER.error("Accounts: switching to {} failed", account.name, e);
						result.completeExceptionally(e);
					}
				});
			} catch (AuthException | RuntimeException e) {
				result.completeExceptionally(e);
			}
		});
		return result;
	}

	/** Makes sure a Microsoft account's token works: checked with Mojang, renewed when it ran out and Orbit can. */
	private void ensureToken(StoredAccount account) throws AuthException {
		long now = System.currentTimeMillis();
		if (account.tokenFresh(now)) {
			try {
				MicrosoftAuth.Profile profile = auth.profile(account.accessToken);
				account.name = profile.name();
				account.skinUrl = profile.skinUrl();
				return;
			} catch (AuthException e) {
				if (e.reason != AuthException.Reason.EXPIRED) {
					throw e;
				}
			}
		}
		if (!account.renewable()) {
			throw new AuthException(AuthException.Reason.EXPIRED, "sign in again");
		}
		MicrosoftAuth.Session session = auth.minecraft(auth.refresh(account.refreshToken));
		account.accessToken = session.accessToken();
		account.accessExpires = session.expiresAt();
		if (session.refreshToken() != null) {
			account.refreshToken = session.refreshToken();
		}
		account.name = session.name();
		account.skinUrl = session.skinUrl();
	}
}
