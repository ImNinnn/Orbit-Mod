package dev.orbit.cosmetic.client.mixin;

import com.mojang.authlib.minecraft.UserApiService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.screens.social.PlayerSocialManager;
//? if >=26.2
import net.minecraft.client.gui.screens.social.RemoteFriendListUpdateHandler;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The parts of Minecraft made from the account it was started with: replaced when the player switches account (see
 * {@link dev.orbit.cosmetic.client.account.SessionSwitch}). Minecraft keeps them final; it never changes them itself.
 */
@Mixin(Minecraft.class)
public interface MinecraftSessionAccessor {
	@Mutable
	@Accessor("user")
	void orbit$setUser(User user);

	@Mutable
	@Accessor("userApiService")
	void orbit$setUserApiService(UserApiService service);

	@Accessor("userApiService")
	UserApiService orbit$userApiService();

	@Mutable
	@Accessor("profileKeyPairManager")
	void orbit$setProfileKeyPairManager(ProfileKeyPairManager manager);

	@Mutable
	@Accessor("playerSocialManager")
	void orbit$setPlayerSocialManager(PlayerSocialManager manager);

	@Accessor("reportingContext")
	void orbit$setReportingContext(ReportingContext context);

	//? if >=1.21 {
	@Mutable
	@Accessor("profileFuture")
	void orbit$setProfileFuture(java.util.concurrent.CompletableFuture<?> future);

	@Mutable
	@Accessor("userPropertiesFuture")
	void orbit$setUserPropertiesFuture(java.util.concurrent.CompletableFuture<?> future);
	//?}

	//? if >=26.2 {
	@Mutable
	@Accessor("remoteFriendListUpdateHandler")
	void orbit$setRemoteFriendListUpdateHandler(RemoteFriendListUpdateHandler handler);

	@Accessor("remoteFriendListUpdateHandler")
	RemoteFriendListUpdateHandler orbit$remoteFriendListUpdateHandler();
	//?}
}
