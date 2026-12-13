package dev.orbit.cosmetic.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The menu's panorama pictures are level: the view's tilt when hurt is where camera mods (Camera Overhaul) add their
 * roll, so while Orbit takes the panorama that tilt is undone once the game and every mod have added theirs.
 */
@Mixin(value = GameRenderer.class, priority = 2000)
abstract class PanoramaTiltMixin {
	//? if >=26.1 {
	@Inject(method = "bobHurt(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("RETURN"))
	private void orbit$level(net.minecraft.client.renderer.state.level.CameraRenderState camera, PoseStack poseStack, CallbackInfo ci) {
	//?} else {
	/*@Inject(method = "bobHurt(Lcom/mojang/blaze3d/vertex/PoseStack;F)V", at = @At("RETURN"))
	private void orbit$level(PoseStack poseStack, float partialTick, CallbackInfo ci) {
	*///?}
		if (dev.orbit.cosmetic.client.gui.MenuPanorama.capturing()) {
			poseStack.setIdentity();
		}
	}
}
