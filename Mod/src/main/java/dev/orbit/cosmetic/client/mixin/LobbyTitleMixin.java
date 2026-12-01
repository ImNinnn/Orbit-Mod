package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import dev.orbit.cosmetic.client.lobby.Lobby;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
//?}

/** In the lobby, Minecraft's version stands over the Quit button instead of behind it. */
@Mixin(TitleScreen.class)
abstract class LobbyTitleMixin {
	//? if >=26.1 {
	@ModifyArg(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"), index = 2)
	private int orbit$versionX(int x) {
		return Lobby.showsMenu() ? 10 : x;
	}

	@ModifyArg(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"), index = 3)
	private int orbit$versionY(int y) {
		return Lobby.showsMenu() ? y - 34 : y;
	}
	//?}
}
