package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.lobby.Lobby;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Before a world is left (or lost), the lobby keeps what is around the player, and the menu's panorama is taken there. */
@Mixin(Minecraft.class)
abstract class LobbyMinecraftMixin {
	//? if >=1.21.11 {
	@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At("HEAD"))
	private void orbit$leaving(Screen screen, boolean keepResourcePacks, boolean stopSound, CallbackInfo ci) {
	//?} else if >=1.21 {
	/*@Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("HEAD"))
	private void orbit$leaving(Screen screen, boolean keepResourcePacks, CallbackInfo ci) {
	*///?} else {
	/*@Inject(method = "clearLevel(Lnet/minecraft/client/gui/screens/Screen;)V", at = @At("HEAD"))
	private void orbit$leaving(Screen screen, CallbackInfo ci) {
	*///?}
		Lobby.leaving();
	}

	/** A crash: the game leaves the world on its way out, but the lobby keeps the place it had (see Lobby.leaving). */
	@Inject(method = "emergencySave()V", at = @At("HEAD"))
	private void orbit$crashing(CallbackInfo ci) {
		Lobby.crashing();
	}

	//? if >=1.21.5 {
	/**
	 * Orbit's panorama pictures are smaller than Minecraft's (drawn 4096 pixels wide and shrunk four times, made for its
	 * own menu art): drawn twice their size and shrunk twice.
	 */
	@org.spongepowered.asm.mixin.injection.ModifyConstant(method = "grabPanoramixScreenshot(Ljava/io/File;)Lnet/minecraft/network/chat/Component;",
		constant = @org.spongepowered.asm.mixin.injection.Constant(intValue = 4096))
	private int orbit$panoramaSize(int size) {
		return dev.orbit.cosmetic.client.gui.MenuPanorama.capturing() ? dev.orbit.cosmetic.client.gui.MenuPanorama.SIZE * 2 : size;
	}

	@org.spongepowered.asm.mixin.injection.ModifyArg(method = "grabPanoramixScreenshot(Ljava/io/File;)Lnet/minecraft/network/chat/Component;",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Screenshot;grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V"), index = 3)
	private int orbit$panoramaShrink(int downscale) {
		return dev.orbit.cosmetic.client.gui.MenuPanorama.capturing() ? 2 : downscale;
	}
	//?}

	//? if >=26.1 {
	/** While a weather mod runs in the lobby, the game's camera "follows" someone there (the mod asks how fast it moves). */
	@Inject(method = "getCameraEntity()Lnet/minecraft/world/entity/Entity;", at = @At("HEAD"), cancellable = true)
	private void orbit$lobbyCamera(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.world.entity.Entity> cir) {
		var standIn = Lobby.cameraStandIn();
		if (standIn != null) {
			cir.setReturnValue(standIn);
		}
	}
	//?}
}
