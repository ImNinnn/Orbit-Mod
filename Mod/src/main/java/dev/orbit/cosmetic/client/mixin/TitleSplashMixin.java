package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.OrbitTitle;
import dev.orbit.cosmetic.client.lobby.Lobby;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.SplashRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The splash text stays at the corner of Orbit's title (either main menu). */
@Mixin(SplashRenderer.class)
abstract class TitleSplashMixin {
	@Unique
	private boolean orbit$moved;

	//? if >=26.1 {
	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V", at = @At("HEAD"))
	private void orbit$toTitle(GuiGraphicsExtractor graphics, int width, Font font, float alpha, CallbackInfo ci) {
	//?} else if >=1.21.2 {
	/*@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V", at = @At("HEAD"))
	private void orbit$toTitle(GuiGraphicsExtractor graphics, int width, Font font, float alpha, CallbackInfo ci) {
	*///?} else {
	/*@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;I)V", at = @At("HEAD"))
	private void orbit$toTitle(GuiGraphicsExtractor graphics, int width, Font font, int color, CallbackInfo ci) {
	*///?}
		orbit$moved = Lobby.orbitTitle();
		if (orbit$moved) {
			int[] shift = OrbitTitle.splashShift();
			OrbitGraphics.of(graphics).push();
			OrbitGraphics.of(graphics).translate(shift[0], shift[1]);
		}
	}

	//? if >=26.1 {
	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V", at = @At("RETURN"))
	private void orbit$back(GuiGraphicsExtractor graphics, int width, Font font, float alpha, CallbackInfo ci) {
	//?} else if >=1.21.2 {
	/*@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;F)V", at = @At("RETURN"))
	private void orbit$back(GuiGraphicsExtractor graphics, int width, Font font, float alpha, CallbackInfo ci) {
	*///?} else {
	/*@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/client/gui/Font;I)V", at = @At("RETURN"))
	private void orbit$back(GuiGraphicsExtractor graphics, int width, Font font, int color, CallbackInfo ci) {
	*///?}
		if (orbit$moved) {
			OrbitGraphics.of(graphics).pop();
			orbit$moved = false;
		}
	}
}
