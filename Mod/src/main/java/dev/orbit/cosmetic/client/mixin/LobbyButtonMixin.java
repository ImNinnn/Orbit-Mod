package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.gui.components.AbstractButton;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.lobby.Lobby;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?}

/** Minecraft's buttons in the lobby look like Orbit's, with or without the Orbit look pack. */
@Mixin(AbstractButton.class)
abstract class LobbyButtonMixin {
	//? if >=26.1 {
	@Inject(method = "extractDefaultSprite(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
	private void orbit$look(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (Lobby.showsMenu()) {
			AbstractButton button = (AbstractButton) (Object) this;
			Theme.raisedButton(OrbitGraphics.of(graphics), button.getX(), button.getY(), button.getWidth(), button.getHeight(), button.active, button.isHoveredOrFocused());
			ci.cancel();
		}
	}
	//?}
}
