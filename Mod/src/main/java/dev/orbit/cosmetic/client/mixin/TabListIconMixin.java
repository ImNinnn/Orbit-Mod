package dev.orbit.cosmetic.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Orbit's icon on the bottom right corner of an Orbit player's head in the tab list (as Essential marks its players).
 * The player whose head is drawn is taken from the skin asked for just before it.
 */
@Mixin(PlayerTabOverlay.class)
abstract class TabListIconMixin {
	@Unique
	private static final Identifier ORBIT$ICON = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "textures/font/nameplate_icon.png");

	@Unique
	private @Nullable PlayerInfo orbit$drawn;

	//? if >=26.4 {
	/*@ModifyReceiver(method = "extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/PlayerInfo;getSkin()Lnet/minecraft/world/entity/player/PlayerSkin;"))
	*///?} else if >=26.1 {
	@ModifyReceiver(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/PlayerInfo;getSkin()Lnet/minecraft/world/entity/player/PlayerSkin;"))
	//?} else if >=1.21.9 {
	/*@ModifyReceiver(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/PlayerInfo;getSkin()Lnet/minecraft/world/entity/player/PlayerSkin;"))
	*///?} else if >=1.20.2 {
	/*@ModifyReceiver(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/PlayerInfo;getSkin()Lnet/minecraft/client/resources/PlayerSkin;"))
	*///?} else {
	/*@ModifyReceiver(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/PlayerInfo;getSkinLocation()Lnet/minecraft/resources/Identifier;"))
	*///?}
	private PlayerInfo orbit$headOf(PlayerInfo player) {
		orbit$drawn = player;
		return player;
	}

	//? if >=26.4 {
	/*@WrapOperation(method = "extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/PlayerFaceExtractor;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;IIIZZI)V"))
	*///?} else if >=26.1 {
	@WrapOperation(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/PlayerFaceExtractor;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;IIIZZI)V"))
	//?} else if >=1.21.8 {
	/*@WrapOperation(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/PlayerFaceRenderer;draw(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;IIIZZI)V"))
	*///?} else {
	/*@WrapOperation(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/PlayerFaceRenderer;draw(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;IIIZZ)V"))
	*///?}
	//? if >=1.21.8 {
	private void orbit$icon(GuiGraphicsExtractor graphics, Identifier skin, int x, int y, int size, boolean hat, boolean flip, int color, Operation<Void> original) {
		original.call(graphics, skin, x, y, size, hat, flip, color);
	//?} else {
	/*private void orbit$icon(GuiGraphicsExtractor graphics, Identifier skin, int x, int y, int size, boolean hat, boolean flip, Operation<Void> original) {
		original.call(graphics, skin, x, y, size, hat, flip);
	*///?}
		PlayerInfo player = orbit$drawn;
		orbit$drawn = null;
		OrbitClient orbit = OrbitClient.get();
		if (player != null && orbit != null && orbit.config() != null && orbit.showsIcon(player.getProfile().id())) {
			// 5 pixels square, on the head's bottom right corner, one pixel past its right edge so it hides less of the face.
			OrbitGraphics.of(graphics).texture(ORBIT$ICON, x + size - 4, y + size - 5, 0, 0, 5, 5, 5, 5);
		}
	}
}
