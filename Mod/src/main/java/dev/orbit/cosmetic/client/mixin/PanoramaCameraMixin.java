package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The menu's panorama pictures face exactly where the game turns the player for each of them: camera mods (Camera
 * Overhaul and the like) turn and tilt the camera after the game aims it, and a panorama turning 90 degrees at a time
 * looks to them like a fast turn, so the pictures came out tilted and did not meet. While Orbit takes the panorama,
 * the camera is aimed again after them (a late priority, so this runs after theirs).
 */
@Mixin(value = Camera.class, priority = 2000)
abstract class PanoramaCameraMixin {
	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	//? if >=26.1 {
	@Inject(method = "alignWithEntity(F)V", at = @At("RETURN"))
	//?} else if >=1.21.11 {
	/*@Inject(method = "setup(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;ZZF)V", at = @At("RETURN"))
	*///?} else
	/*@Inject(method = "setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V", at = @At("RETURN"))*/
	private void orbit$panoramaFacing(CallbackInfo ci) {
		// The game turns the player for each picture.
		var player = net.minecraft.client.Minecraft.getInstance().player;
		if (dev.orbit.cosmetic.client.gui.MenuPanorama.capturing() && player != null) {
			setRotation(player.getYRot(), player.getXRot());
		}
	}
}
