package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.browser.Links;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.net.URI;

/** Every link the game opens goes here first: it may open in the in-game browser instead (the player's choice). */
//? if >=26.3 {
@Mixin(com.mojang.blaze3d.Blaze3D.class)
//?} else {
/*@Mixin(net.minecraft.util.Util.OS.class)
*///?}
abstract class LinkMixin {
	@Inject(method = "openUri(Ljava/net/URI;)V", at = @At("HEAD"), cancellable = true)
	//? if >=26.3 {
	private static void orbit$chooseBrowser(URI uri, CallbackInfo ci) {
	//?} else {
	/*private void orbit$chooseBrowser(URI uri, CallbackInfo ci) {
	*///?}
		if (Links.take(uri)) {
			ci.cancel();
		}
	}
}
