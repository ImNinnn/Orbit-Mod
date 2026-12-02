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
 * menus switch, one grows out of the other.
 */
@Mixin(Screen.class)
abstract class LobbyScreenMixin {
	//? if >=26.1 {
	@Shadow
	public int width;
	@Shadow
	public int height;

	@Inject(method = "extractPanorama(Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V", at = @At("HEAD"), cancellable = true)
	private void orbit$lobby(GuiGraphicsExtractor graphics, float partialTick, CallbackInfo ci) {
		if (Lobby.on() && Lobby.switching() < 0) {
			Lobby.drawBackground(OrbitGraphics.of(graphics), width, height, partialTick);
			ci.cancel();
		}
	}

	/** While the menus switch, the lobby grows out of the middle of the panorama (or shrinks back into it). */
	@Inject(method = "extractPanorama(Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V", at = @At("RETURN"))
	private void orbit$switching(GuiGraphicsExtractor graphics, float partialTick, CallbackInfo ci) {
		float covered = Lobby.switching();
		int w = Math.round(width * covered);
		int h = Math.round(height * covered);
		if (w < 2 || h < 2) {
			return;
		}
		int x0 = (width - w) / 2;
		int y0 = (height - h) / 2;
		OrbitGraphics orbit = OrbitGraphics.of(graphics);
		orbit.enableScissor(x0, y0, x0 + w, y0 + h);
		Lobby.drawBackground(orbit, width, height, partialTick);
		orbit.disableScissor();
		if (covered < 1) {
			int edge = 0x80FFFFFF;
			orbit.fill(x0, y0, x0 + w, y0 + 1, edge);
			orbit.fill(x0, y0 + h - 1, x0 + w, y0 + h, edge);
			orbit.fill(x0, y0 + 1, x0 + 1, y0 + h - 1, edge);
			orbit.fill(x0 + w - 1, y0 + 1, x0 + w, y0 + h - 1, edge);
		}
	}
	//?}
}
