package dev.orbit.cosmetic.client.mixin;

import com.mojang.realmsclient.gui.screens.RealmsNotificationsScreen;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.lobby.Lobby;
import dev.orbit.cosmetic.client.lobby.LobbyMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?}

/** The Realms icons (news, invites, trials) are drawn where Minecraft has its Realms button: in the lobby it is elsewhere. */
@Mixin(RealmsNotificationsScreen.class)
abstract class LobbyRealmsMixin {
	//? if >=26.1 {
	@Unique
	private boolean orbit$moved;

	@Inject(method = "extractIcons(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"))
	private void orbit$toButton(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		Screen screen = (Screen) (Object) this;
		int[] shift = Lobby.showsMenu() ? LobbyMenu.realmsShift(screen.width, screen.height) : null;
		orbit$moved = shift != null;
		if (shift != null) {
			OrbitGraphics.of(graphics).push();
			OrbitGraphics.of(graphics).translate(shift[0], shift[1]);
		}
	}

	@Inject(method = "extractIcons(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite"))
	private void orbit$counted(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (orbit$moved) {
			LobbyMenu.realmsIcon();
		}
	}

	@Inject(method = "extractIcons(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("RETURN"))
	private void orbit$back(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (orbit$moved) {
			OrbitGraphics.of(graphics).pop();
			orbit$moved = false;
		}
	}
	//?}
}
