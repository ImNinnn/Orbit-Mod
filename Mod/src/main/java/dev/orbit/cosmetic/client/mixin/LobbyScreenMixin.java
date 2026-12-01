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

/** The lobby's scene in place of the panorama: behind the main menu and every screen over it (blurred there). */
@Mixin(Screen.class)
abstract class LobbyScreenMixin {
	//? if >=26.1 {
	@Shadow
	public int width;
	@Shadow
	public int height;

	@Inject(method = "extractPanorama(Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V", at = @At("HEAD"), cancellable = true)
	private void orbit$lobby(GuiGraphicsExtractor graphics, float partialTick, CallbackInfo ci) {
		if (Lobby.on()) {
			Lobby.drawBackground(OrbitGraphics.of(graphics), width, height, partialTick);
			ci.cancel();
		}
	}
	//?}
}
