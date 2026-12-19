package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * The projection the world is drawn with this frame, as the game hands it over: field of view, view bobbing, the hurt
 * shake, the nausea warp and whatever mods add to them. The HUD places waypoints and chat bubbles with it, so they stay
 * on what they mark (see WorldView).
 */
@Mixin(GameRenderer.class)
abstract class ViewProjectionMixin {
	//? if >=26.3 {
	@ModifyArg(method = "renderLevel()V", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
	//?} else if >=26.1 {
	/*@ModifyArg(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"))
	*///?} else if >=1.21.8 {
	/*@ModifyArg(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/PerspectiveProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"))
	*///?} else if >=1.21 {
	/*@ModifyArg(method = "renderLevel(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/GameRenderer;resetProjectionMatrix(Lorg/joml/Matrix4f;)V"))
	*///?} else {
	/*@ModifyArg(method = "renderLevel(FJLcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/GameRenderer;resetProjectionMatrix(Lorg/joml/Matrix4f;)V"))
	*///?}
	private Matrix4f orbit$worldProjection(Matrix4f projection) {
		dev.orbit.cosmetic.client.chat.WorldView.projection(projection);
		return projection;
	}
}
