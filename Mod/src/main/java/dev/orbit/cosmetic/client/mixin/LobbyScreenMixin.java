package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.lobby.Lobby;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?}

/**
 * The lobby's scene in place of the panorama: behind the main menu and every screen over it (blurred there). When the
 * menus switch, the scene comes over the panorama (or goes): see Lobby#switching.
 */
@Mixin(Screen.class)
abstract class LobbyScreenMixin {
	//? if >=26.1 {
	@Shadow
	public int width;
	@Shadow
	public int height;

	//? if >=26.4 {
	/*@Inject(method = "extractPanorama(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
	private void orbit$lobby(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		float partialTick = graphics.partialTicks();
	*///?} else {
	@Inject(method = "extractPanorama(Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V", at = @At("HEAD"), cancellable = true)
	private void orbit$lobby(GuiGraphicsExtractor graphics, float partialTick, CallbackInfo ci) {
	//?}
		if (Lobby.on() && Lobby.switching() < 0) {
			Lobby.drawBackground(OrbitGraphics.of(graphics), width, height, partialTick);
			ci.cancel();
		}
	}

	/**
	 * While the menus switch, the lobby over the panorama: its sky fades in over it (or out), its blocks come in a wave
	 * (or go).
	 */
	//? if >=26.4 {
	/*@Inject(method = "extractPanorama(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("RETURN"))
	private void orbit$switching(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		float partialTick = graphics.partialTicks();
	*///?} else {
	@Inject(method = "extractPanorama(Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V", at = @At("RETURN"))
	private void orbit$switching(GuiGraphicsExtractor graphics, float partialTick, CallbackInfo ci) {
	//?}
		float shown = Lobby.switching();
		if (shown > 0) {
			Lobby.drawBackground(OrbitGraphics.of(graphics), width, height, partialTick, shown);
		}
	}
	//?}
}
