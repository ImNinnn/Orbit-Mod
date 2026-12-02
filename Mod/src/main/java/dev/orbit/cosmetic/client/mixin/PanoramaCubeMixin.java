package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.gui.MenuPanorama;
import net.minecraft.client.renderer.CubeMap;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The main menu's panorama shows the pictures Orbit took (see MenuPanorama): while it draws, its texture names point at
 * Orbit's, and they go back right after (so a resource reload still finds Minecraft's).
 */
@Mixin(CubeMap.class)
abstract class PanoramaCubeMixin {
	//? if >=1.21.5 {
	@Shadow
	@Final
	@org.spongepowered.asm.mixin.Mutable
	private Identifier location;
	@Unique
	private Identifier orbit$vanilla;

	//? if >=26.1 {
	@Inject(method = "render(FF)V", at = @At("HEAD"))
	//?} else
	/*@Inject(method = "render(Lnet/minecraft/client/Minecraft;FF)V", at = @At("HEAD"))*/
	private void orbit$own(CallbackInfo ci) {
		Identifier own = MenuPanorama.cube(location);
		if (own != null) {
			orbit$vanilla = location;
			location = own;
		}
	}

	//? if >=26.1 {
	@Inject(method = "render(FF)V", at = @At("RETURN"))
	//?} else
	/*@Inject(method = "render(Lnet/minecraft/client/Minecraft;FF)V", at = @At("RETURN"))*/
	private void orbit$back(CallbackInfo ci) {
		if (orbit$vanilla != null) {
			location = orbit$vanilla;
			orbit$vanilla = null;
		}
	}
	//?} else {
	/*@Shadow
	@Final
	private Identifier[] images;
	@Unique
	private Identifier[] orbit$vanilla;

	@Inject(method = "render(Lnet/minecraft/client/Minecraft;FFF)V", at = @At("HEAD"))
	private void orbit$own(CallbackInfo ci) {
		if (MenuPanorama.side(images[0], 0) != null) {
			orbit$vanilla = images.clone();
			for (int i = 0; i < images.length; i++) {
				images[i] = MenuPanorama.side(orbit$vanilla[i], i);
			}
		}
	}

	@Inject(method = "render(Lnet/minecraft/client/Minecraft;FFF)V", at = @At("RETURN"))
	private void orbit$back(CallbackInfo ci) {
		if (orbit$vanilla != null) {
			System.arraycopy(orbit$vanilla, 0, images, 0, images.length);
			orbit$vanilla = null;
		}
	}
	*///?}
}
