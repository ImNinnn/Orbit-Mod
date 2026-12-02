package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.gui.components.LogoRenderer;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.lobby.Lobby;
import dev.orbit.cosmetic.client.lobby.LobbyMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?}

/** Orbit's title in place of Minecraft's, when it is chosen. */
@Mixin(LogoRenderer.class)
abstract class LobbyLogoMixin {
	//? if >=26.1 {
	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IFI)V", at = @At("HEAD"), cancellable = true)
	private void orbit$logo(GuiGraphicsExtractor graphics, int width, float alpha, int y, CallbackInfo ci) {
		if (Lobby.orbitTitle()) {
			LobbyMenu.logo(OrbitGraphics.of(graphics), width, y);
			ci.cancel();
		}
	}
	//?}
}
