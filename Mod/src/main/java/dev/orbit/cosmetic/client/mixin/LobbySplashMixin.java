package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.gui.components.SplashRenderer;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.lobby.Lobby;
import dev.orbit.cosmetic.client.lobby.LobbyMenu;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?}

/** The splash text stays at the corner of the lobby's title. */
@Mixin(SplashRenderer.class)
abstract class LobbySplashMixin {
	//? if >=26.1 {
	@Unique
	private boolean orbit$moved;

	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V", at = @At("HEAD"))
	private void orbit$toTitle(GuiGraphicsExtractor graphics, int width, Font font, float alpha, CallbackInfo ci) {
		orbit$moved = Lobby.orbitTitle();
		if (orbit$moved) {
			int[] shift = LobbyMenu.splashShift();
			OrbitGraphics.of(graphics).push();
			OrbitGraphics.of(graphics).translate(shift[0], shift[1]);
		}
	}

	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V", at = @At("RETURN"))
	private void orbit$back(GuiGraphicsExtractor graphics, int width, Font font, float alpha, CallbackInfo ci) {
		if (orbit$moved) {
			OrbitGraphics.of(graphics).pop();
			orbit$moved = false;
		}
	}
	//?}
}
