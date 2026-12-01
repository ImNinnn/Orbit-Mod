package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import dev.orbit.cosmetic.client.lobby.Lobby;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?}

/** Before a world is left (or lost), the lobby keeps what is around the player. */
@Mixin(Minecraft.class)
abstract class LobbyMinecraftMixin {
	//? if >=26.1 {
	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("HEAD"))
	private void orbit$leaving(Screen screen, boolean keepResourcePacks, boolean stopSound, CallbackInfo ci) {
		Lobby.leaving();
	}
	//?}
}
