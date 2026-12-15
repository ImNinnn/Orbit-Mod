package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.render.PivotPoses;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
//? if <1.21.9 {
/*import dev.orbit.cosmetic.client.gfx.PlayerState;
import dev.orbit.cosmetic.client.render.PlayerFrame;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
*///?} else {
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
//?}
//? if <1.21.2 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import dev.orbit.cosmetic.common.armor.ArmorSlot;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
*///?} else if <1.21.9 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
*///?}

/**
 * Minecraft's armor on players wearing cosmetics: drawn at the cosmetics' Figura armor pivots (see
 * PivotPoses#poseArmor), and before 1.21.2 skipped where a worn cosmetic hides it (PlayerFrame#hiddenEquipment;
 * since then PlayerState#hideArmor empties those pieces in the render state).
 */
@Mixin(HumanoidArmorLayer.class)
public abstract class ArmorLayerMixin {
	//? if <1.21.9 {
	/*// The player whose armor is being drawn now (before 1.21.9 it is drawn at once, posed like the player).
	@Unique
	private static @Nullable PlayerFrame orbit$frame;

	@Inject(method = "setPartVisibility(Lnet/minecraft/client/model/HumanoidModel;Lnet/minecraft/world/entity/EquipmentSlot;)V", at = @At("TAIL"))
	private void orbit$toArmorPivots(HumanoidModel<?> model, EquipmentSlot slot, CallbackInfo ci) {
		PivotPoses.poseArmor(model, slot, orbit$frame);
	}
	*///?} else {
	// From 1.21.9 armor models are posed when drawn: the model is marked with its slot, and posed by HumanoidModelMixin.
	@ModifyReturnValue(method = "getArmorModel(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/client/model/HumanoidModel;",
		at = @At("RETURN"))
	private HumanoidModel<?> orbit$markArmorModel(HumanoidModel<?> model, @Local(argsOnly = true) EquipmentSlot slot) {
		PivotPoses.markArmorModel(model, slot);
		return model;
	}
	//?}

	//? if >=1.21.2 <1.21.9 {
	/*@Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
		at = @At("HEAD"))
	private void orbit$armorStart(PoseStack poseStack, MultiBufferSource buffers, int light, HumanoidRenderState state, float yRot, float xRot, CallbackInfo ci) {
		orbit$frame = state instanceof AvatarRenderState avatar ? PlayerState.of(avatar).frame() : null;
	}
	*///?}

	//? if <1.21.2 {
	/*//? if neoforge {
	/^// NeoForge draws each piece through an overload that also takes the limb angles.
	@Inject(method = "renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;ILnet/minecraft/client/model/HumanoidModel;FFFFFF)V",
		at = @At("HEAD"), cancellable = true)
	private void orbit$hideArmor(PoseStack poseStack, MultiBufferSource buffers, LivingEntity entity, EquipmentSlot slot, int light, HumanoidModel<?> model, float limbSwing,
		float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
		orbit$check(entity, slot, ci);
	}
	^///?} else {
	@Inject(method = "renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;ILnet/minecraft/client/model/HumanoidModel;)V",
		at = @At("HEAD"), cancellable = true)
	private void orbit$hideArmor(PoseStack poseStack, MultiBufferSource buffers, LivingEntity entity, EquipmentSlot slot, int light, HumanoidModel<?> model, CallbackInfo ci) {
		orbit$check(entity, slot, ci);
	}
	//?}

	@Unique
	private static void orbit$check(LivingEntity entity, EquipmentSlot slot, CallbackInfo ci) {
		PlayerState state = entity instanceof AbstractClientPlayer player ? PlayerState.of(player) : null;
		PlayerFrame frame = state == null ? null : state.frame();
		orbit$frame = frame;
		ArmorSlot armor = switch (slot) {
			case HEAD -> ArmorSlot.HEAD;
			case CHEST -> ArmorSlot.CHEST;
			case LEGS -> ArmorSlot.LEGS;
			case FEET -> ArmorSlot.FEET;
			default -> null;
		};
		if (frame != null && armor != null && (frame.hiddenEquipment & armor.bit()) != 0) {
			ci.cancel();
		}
	}
	*///?}
}
