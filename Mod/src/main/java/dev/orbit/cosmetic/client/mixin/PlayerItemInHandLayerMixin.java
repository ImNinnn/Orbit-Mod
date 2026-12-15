package dev.orbit.cosmetic.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.orbit.cosmetic.client.gfx.PlayerState;
import dev.orbit.cosmetic.client.render.PivotPoses;
import dev.orbit.cosmetic.client.render.PlayerFrame;
import dev.orbit.cosmetic.client.render.Pivots;
import dev.orbit.cosmetic.common.model.FiguraPivot;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=1.21.2 {
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
//?} else {
/*import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
*///?}
//? if >=1.21.9 {
import net.minecraft.client.renderer.SubmitNodeCollector;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
*///?}

import java.util.List;

/**
 * Draws a spyglass held to the eye at the wearer's Figura spyglass pivots (RIGHT_SPYGLASS_PIVOT,
 * LEFT_SPYGLASS_PIVOT; see FiguraPivot) instead of at the eye: at each, turned and scaled as Minecraft does from
 * the head.
 */
@Mixin(PlayerItemInHandLayer.class)
public abstract class PlayerItemInHandLayerMixin {
	/** The spyglass pivots of the one being drawn now, or null. */
	@Unique
	private static @Nullable List<Matrix4f> orbit$eyePivots;

	@Unique
	private static void orbit$start(@Nullable PlayerFrame frame, HumanoidArm arm, PoseStack poseStack) {
		orbit$eyePivots = Pivots.of(frame, arm == HumanoidArm.LEFT ? FiguraPivot.LEFT_SPYGLASS : FiguraPivot.RIGHT_SPYGLASS);
		if (orbit$eyePivots != null) {
			PivotPoses.rememberEye(poseStack);
		}
	}

	/** Draws at every pivot ({@code draw} draws at the pose stack); false when there is none (Minecraft draws it). */
	@Unique
	private static boolean orbit$atPivots(PoseStack poseStack, Runnable draw) {
		List<Matrix4f> pivots = orbit$eyePivots;
		orbit$eyePivots = null;
		if (pivots == null) {
			return false;
		}
		for (Matrix4f pivot : pivots) {
			poseStack.pushPose();
			PivotPoses.toEyePivot(poseStack, pivot);
			draw.run();
			poseStack.popPose();
		}
		return true;
	}

	//? if >=1.21.9 {
	@Inject(method = "renderItemHeldToEye(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
		at = @At("HEAD"))
	private void orbit$eyeStart(AvatarRenderState state, HumanoidArm arm, PoseStack poseStack, SubmitNodeCollector collector, int light, CallbackInfo ci) {
		orbit$start(PlayerState.of(state).frame(), arm, poseStack);
	}

	@WrapOperation(method = "renderItemHeldToEye(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void orbit$atEyePivots(ItemStackRenderState item, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int outline, Operation<Void> original) {
		if (!orbit$atPivots(poseStack, () -> original.call(item, poseStack, collector, light, overlay, outline))) {
			original.call(item, poseStack, collector, light, overlay, outline);
		}
	}
	//?} else if >=1.21.2 {
	/*// The spyglass method has no state here: the arm method before it keeps the player's frame.
	@Unique
	private static @Nullable PlayerFrame orbit$frame;

	@Inject(method = "renderArmWithItem(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At("HEAD"))
	private void orbit$armStart(AvatarRenderState state, ItemStackRenderState item, HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffers, int light, CallbackInfo ci) {
		orbit$frame = PlayerState.of(state).frame();
	}

	@Inject(method = "renderItemHeldToEye(Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At("HEAD"))
	private void orbit$eyeStart(ItemStackRenderState item, HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffers, int light, CallbackInfo ci) {
		orbit$start(orbit$frame, arm, poseStack);
	}

	@WrapOperation(method = "renderItemHeldToEye(Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V"))
	private void orbit$atEyePivots(ItemStackRenderState item, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay, Operation<Void> original) {
		if (!orbit$atPivots(poseStack, () -> original.call(item, poseStack, buffers, light, overlay))) {
			original.call(item, poseStack, buffers, light, overlay);
		}
	}
	*///?} else {
	/*@Inject(method = "renderArmWithSpyglass(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At("HEAD"))
	private void orbit$eyeStart(LivingEntity entity, ItemStack stack, HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffers, int light, CallbackInfo ci) {
		PlayerState state = entity instanceof AbstractClientPlayer player ? PlayerState.of(player) : null;
		orbit$start(state == null ? null : state.frame(), arm, poseStack);
	}

	@WrapOperation(method = "renderArmWithSpyglass(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
	private void orbit$atEyePivots(ItemInHandRenderer renderer, LivingEntity entity, ItemStack stack, ItemDisplayContext context, boolean left, PoseStack poseStack,
		MultiBufferSource buffers, int light, Operation<Void> original) {
		if (!orbit$atPivots(poseStack, () -> original.call(renderer, entity, stack, context, left, poseStack, buffers, light))) {
			original.call(renderer, entity, stack, context, left, poseStack, buffers, light);
		}
	}
	*///?}
}
