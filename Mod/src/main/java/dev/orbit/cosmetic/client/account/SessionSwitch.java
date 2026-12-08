package dev.orbit.cosmetic.client.account;

import com.mojang.authlib.minecraft.UserApiService;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.mixin.MinecraftSessionAccessor;
import dev.orbit.cosmetic.common.account.StoredAccount;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.social.PlayerSocialManager;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.client.multiplayer.chat.report.ReportEnvironment;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Plays on with another account, without restarting: Minecraft's user, and what it made from it at launch (the
 * account's services: chat signing keys, social interactions and reports, the profile and its properties, and on
 * 26.2 and later the friend list), made again for the new account. Only between worlds (Orbit's Account screen
 * checks). Telemetry and Realms keep the account the game started with until it restarts.
 */
public final class SessionSwitch {
	private SessionSwitch() {
	}

	/** The new account's services, made off the game thread (making them can ask Mojang). */
	public static final class Prepared {
		final User user;
		final UserApiService api;
		final @Nullable Object friends;

		Prepared(User user, UserApiService api, @Nullable Object friends) {
			this.user = user;
			this.api = api;
			this.friends = friends;
		}
	}

	/** The user Minecraft plays with, for an account (its token checked already for a Microsoft one). */
	static User user(StoredAccount account) {
		String token = account.kind == StoredAccount.Kind.MICROSOFT && account.accessToken != null ? account.accessToken : "0";
		//? if >=1.21.9 {
		return new User(account.name, account.uuid, token, Optional.empty(), Optional.empty());
		//?} else if >=1.21 {
		/*return new User(account.name, account.uuid, token, Optional.empty(), Optional.empty(),
			account.kind == StoredAccount.Kind.MICROSOFT ? User.Type.MSA : User.Type.LEGACY);
		*///?} else {
		/*return new User(account.name, account.uuid.toString().replace("-", ""), token, Optional.empty(), Optional.empty(),
			account.kind == StoredAccount.Kind.MICROSOFT ? User.Type.MSA : User.Type.LEGACY);
		*///?}
	}

	/** Makes the account's services; runs off the game thread. */
	public static Prepared prepare(StoredAccount account) {
		Minecraft minecraft = Minecraft.getInstance();
		User user = user(account);
		boolean online = account.kind == StoredAccount.Kind.MICROSOFT;
		UserApiService api = UserApiService.OFFLINE;
		Object friends = null;
		try {
			//? if >=26.3 {
			//? if >=26.4 {
			/*// (Since 26.4 the services are told the game's version, as the game does.)
			var services = com.mojang.authlib.services.MinecraftServicesDiscoveryService.create(minecraft.getProxy(),
				net.minecraft.SharedConstants.getCurrentVersion().id());
			*///?} else {
			var services = com.mojang.authlib.services.MinecraftServicesDiscoveryService.create(minecraft.getProxy());
			//?}
			if (online) {
				api = services.createUserApiService(user.getAccessToken());
			}
			friends = services.createFriendsService(user.getAccessToken());
			//?} else {
			/*var services = new com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService(minecraft.getProxy());
			if (online) {
				api = services.createUserApiService(user.getAccessToken());
			}
			*///?}
			//? if >=26.2 && <26.3
			/*friends = services.createFriendsService(user.getAccessToken());*/
		} catch (Exception e) {
			OrbitClient.LOGGER.warn("Accounts: Mojang's services refused {} ({}): playing as offline", account.name, e.toString());
		}
		return new Prepared(user, api, friends);
	}

	/** Puts the account in place; on the game thread, between worlds. */
	public static void apply(Prepared prepared) {
		Minecraft minecraft = Minecraft.getInstance();
		MinecraftSessionAccessor session = (MinecraftSessionAccessor) minecraft;
		User user = prepared.user;
		UserApiService api = prepared.api;
		//? if >=26.2 {
		// The old account's friend list stops (on 26.3 telling Mojang it went offline first).
		var oldFriends = session.orbit$remoteFriendListUpdateHandler();
		try {
			//? if >=26.3
			minecraft.getPlayerSocialManager().getPresenceHandler().sendOfflinePresence();
			oldFriends.close();
		} catch (RuntimeException e) {
			OrbitClient.LOGGER.debug("Accounts: the old friend list did not stop cleanly: {}", e.toString());
		}
		//?}
		session.orbit$setUser(user);
		session.orbit$setUserApiService(api);
		//? if >=1.21 {
		//? if >=1.21.9 {
		var sessionService = minecraft.services().sessionService();
		//?} else
		/*var sessionService = minecraft.getMinecraftSessionService();*/
		session.orbit$setProfileFuture(CompletableFuture.supplyAsync(() -> sessionService.fetchProfile(user.getProfileId(), true), net.minecraft.util.Util.nonCriticalIoPool()));
		session.orbit$setUserPropertiesFuture(CompletableFuture.supplyAsync(() -> {
			try {
				return api.fetchProperties();
			} catch (Exception e) {
				return UserApiService.OFFLINE_PROPERTIES;
			}
		}, net.minecraft.util.Util.nonCriticalIoPool()));
		//?} else {
		/*// The profile's properties (the skin): asked again.
		com.mojang.authlib.properties.PropertyMap properties = minecraft.getProfileProperties();
		properties.clear();
		CompletableFuture.runAsync(() -> {
			var filled = minecraft.getMinecraftSessionService().fillProfileProperties(new com.mojang.authlib.GameProfile(user.getProfileId(), user.getName()), false);
			minecraft.execute(() -> properties.putAll(filled.getProperties()));
		}, net.minecraft.util.Util.ioPool());
		*///?}
		session.orbit$setProfileKeyPairManager(ProfileKeyPairManager.create(api, user, minecraft.gameDirectory.toPath()));
		session.orbit$setReportingContext(ReportingContext.create(ReportEnvironment.local(), api));
		//? if >=26.2 {
		//? if >=26.3 {
		var friends = (com.mojang.authlib.services.FriendsService) prepared.friends;
		//?} else
		/*var friends = (com.mojang.authlib.yggdrasil.FriendsService) prepared.friends;*/
		var handler = new net.minecraft.client.gui.screens.social.RemoteFriendListUpdateHandler(friends, minecraft);
		session.orbit$setRemoteFriendListUpdateHandler(handler);
		PlayerSocialManager social = new PlayerSocialManager(minecraft, api, friends, handler);
		session.orbit$setPlayerSocialManager(social);
		if (social.isFriendListEnabled()) {
			handler.start();
		}
		//?} else {
		/*session.orbit$setPlayerSocialManager(new PlayerSocialManager(minecraft, api));
		*///?}
		OrbitClient.LOGGER.info("Accounts: now playing as {} ({})", user.getName(), user.getProfileId());
	}
}
