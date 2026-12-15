package dev.orbit.cosmetic.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.orbit.cosmetic.client.gfx.PlayerState;
import dev.orbit.cosmetic.client.render.PivotPoses;
import dev.orbit.cosmetic.client.render.PlayerFrame;
import dev.orbit.cosmetic.client.render.Pivots;
import dev.orbit.cosmetic.common.model.FiguraPivot;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
//? if >=1.21.2 {
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
//?} else {
/*import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
*///?}
//? if >=1.21.9 {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
//?} else if >=1.21.2 {
/*import net.minecraft.client.renderer.MultiBufferSource;
*///?}

import java.util.List;

/**
 * Draws held items at the wearer's Figura item pivots (RIGHT_ITEM_PIVOT, LEFT_ITEM_PIVOT; see FiguraPivot) instead
 * of in the hand: the move onto the hand is replaced by the move onto the first pivot, and the item is drawn again at
 * every other one.
 */
@Mixin(ItemInHandLayer.class)
public abstract class ItemInHandLayerMixin {
	/** The pivots of the item being drawn now, or null. */
	@Unique
	private static @Nullable List<Matrix4f> orbit$pivots;

	@Unique
	private static @Nullable List<Matrix4f> orbit$pivots(@Nullable PlayerFrame frame, HumanoidArm arm) {
		return Pivots.of(frame, arm == HumanoidArm.LEFT ? FiguraPivot.LEFT_ITEM : FiguraPivot.RIGHT_ITEM);
	}

	/** Moves onto the first pivot instead of the hand; false when there is none (the hand, as usual). */
	@Unique
	private static boolean orbit$toPivot(@Nullable PlayerFrame frame, HumanoidArm arm, PoseStack poseStack) {
		List<Matrix4f> pivots = orbit$pivots(frame, arm);
		orbit$pivots = pivots;
		if (pivots == null) {
			return false;
		}
		PivotPoses.toHandPivot(poseStack, pivots.get(0), arm == HumanoidArm.LEFT);
		return true;
	}

	/** Draws the item at every other pivot ({@code draw} draws it at the pose stack). */
	@Unique
	private static void orbit$atOtherPivots(PoseStack poseStack, Runnable draw) {
		List<Matrix4f> pivots = orbit$pivots;
		orbit$pivots = null;
		if (pivots == null) {
			return;
		}
		for (int i = 1; i < pivots.size(); i++) {
			poseStack.pushPose();
			PivotPoses.toOtherPivot(poseStack, pivots.get(0), pivots.get(i));
			draw.run();
			poseStack.popPose();
		}
	}

	//? if >=1.21.2 {
	@Unique
	private static @Nullable PlayerFrame orbit$frame(Object state) {
		return state instanceof AvatarRenderState avatar ? PlayerState.of(avatar).frame() : null;
	}
	//?} else {
	/*@Unique
	private static @Nullable PlayerFrame orbit$frame(LivingEntity entity) {
		PlayerState state = entity instanceof AbstractClientPlayer player ? PlayerState.of(player) : null;
		return state == null ? null : state.frame();
	}
	*///?}

	//? if >=1.21.11 {
	@WrapOperation(method = "submitArmWithItem(Lnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
	private void orbit$toItemPivot(ArmedModel model, EntityRenderState state, HumanoidArm arm, PoseStack poseStack, Operation<Void> original) {
		if (!orbit$toPivot(orbit$frame(state), arm, poseStack)) {
			original.call(model, state, arm, poseStack);
		}
	}

	@WrapOperation(method = "submitArmWithItem(Lnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void orbit$atEveryItemPivot(ItemStackRenderState item, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int outline, Operation<Void> original) {
		original.call(item, poseStack, collector, light, overlay, outline);
		orbit$atOtherPivots(poseStack, () -> original.call(item, poseStack, collector, light, overlay, outline));
	}
	//?} else if >=1.21.9 {
	/*@WrapOperation(method = "submitArmWithItem(Lnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
	private void orbit$toItemPivot(ArmedModel model, EntityRenderState state, HumanoidArm arm, PoseStack poseStack, Operation<Void> original) {
		if (!orbit$toPivot(orbit$frame(state), arm, poseStack)) {
			original.call(model, state, arm, poseStack);
		}
	}

	@WrapOperation(method = "submitArmWithItem(Lnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void orbit$atEveryItemPivot(ItemStackRenderState item, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int outline, Operation<Void> original) {
		original.call(item, poseStack, collector, light, overlay, outline);
		orbit$atOtherPivots(poseStack, () -> original.call(item, poseStack, collector, light, overlay, outline));
	}
	*///?} else if >=1.21.2 {
	/*@WrapOperation(method = "renderArmWithItem(Lnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
	private void orbit$toItemPivot(ArmedModel model, HumanoidArm arm, PoseStack poseStack, Operation<Void> original, @Local(argsOnly = true) ArmedEntityRenderState state) {
		if (!orbit$toPivot(orbit$frame(state), arm, poseStack)) {
			original.call(model, arm, poseStack);
		}
	}

	@WrapOperation(method = "renderArmWithItem(Lnet/minecraft/client/renderer/entity/state/ArmedEntityRenderState;Lnet/minecraft/client/renderer/item/ItemStackRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V"))
	private void orbit$atEveryItemPivot(ItemStackRenderState item, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay, Operation<Void> original) {
		original.call(item, poseStack, buffers, light, overlay);
		orbit$atOtherPivots(poseStack, () -> original.call(item, poseStack, buffers, light, overlay));
	}
	*///?} else {
	/*@WrapOperation(method = "renderArmWithItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
	private void orbit$toItemPivot(ArmedModel model, HumanoidArm arm, PoseStack poseStack, Operation<Void> original, @Local(argsOnly = true) LivingEntity entity) {
		if (!orbit$toPivot(orbit$frame(entity), arm, poseStack)) {
			original.call(model, arm, poseStack);
		}
	}

	@WrapOperation(method = "renderArmWithItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
	private void orbit$atEveryItemPivot(ItemInHandRenderer renderer, LivingEntity entity, ItemStack stack, ItemDisplayContext context, boolean left, PoseStack poseStack,
		MultiBufferSource buffers, int light, Operation<Void> original) {
		original.call(renderer, entity, stack, context, left, poseStack, buffers, light);
		orbit$atOtherPivots(poseStack, () -> original.call(renderer, entity, stack, context, left, poseStack, buffers, light));
	}
	*///?}
}
