package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.hud.HudComponent;
import dev.orbit.cosmetic.client.hud.VanillaHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The game's scoreboard and status effects in Orbit's look, while the HUD has their components (see VanillaHud): drawn
 * in place of the game's own. 26.3 moved the HUD's drawing out of Gui into Hud.
 */
//? if >=26.3 {
@Mixin(net.minecraft.client.gui.Hud.class)
//?} else
/*@Mixin(net.minecraft.client.gui.Gui.class)*/
abstract class HudRestyleMixin {
	@Inject(method = "displayScoreboardSidebar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/world/scores/Objective;)V", at = @At("HEAD"), cancellable = true)
	private void orbit$scoreboard(GuiGraphicsExtractor graphics, Objective objective, CallbackInfo ci) {
		HudComponent component = VanillaHud.scoreboard();
		if (component != null) {
			var window = Minecraft.getInstance().getWindow();
			VanillaHud.drawScoreboard(OrbitGraphics.of(graphics), objective, component, window.getGuiScaledWidth(), window.getGuiScaledHeight());
			ci.cancel();
		} else {
			// The game's own: where it is, for components docked against it.
			var window = Minecraft.getInstance().getWindow();
			VanillaHud.gameScoreboard(objective, window.getGuiScaledWidth(), window.getGuiScaledHeight());
		}
	}

	//? if >=26.4 {
	/*@Inject(method = "extractEffects(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
	private void orbit$effects(GuiGraphicsExtractor graphics, CallbackInfo ci) {
	*///?} else if >=26.1 {
	@Inject(method = "extractEffects(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V", at = @At("HEAD"), cancellable = true)
	private void orbit$effects(GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker tick, CallbackInfo ci) {
	//?} else if >=1.21 {
	/*@Inject(method = "renderEffects(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V", at = @At("HEAD"), cancellable = true)
	private void orbit$effects(GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker tick, CallbackInfo ci) {
	*///?} else {
	/*@Inject(method = "renderEffects(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
	private void orbit$effects(GuiGraphicsExtractor graphics, CallbackInfo ci) {
	*///?}
		HudComponent component = VanillaHud.effects();
		if (component != null) {
			VanillaHud.drawEffects(OrbitGraphics.of(graphics), component, Minecraft.getInstance().getWindow().getGuiScaledWidth());
			ci.cancel();
		}
	}
}
