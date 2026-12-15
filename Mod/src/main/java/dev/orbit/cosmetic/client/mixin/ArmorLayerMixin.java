package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import org.spongepowered.asm.mixin.Mixin;
//? if <1.21.2 {
/*import com.mojang.blaze3d.vertex.PoseStack;
import dev.orbit.cosmetic.client.gfx.PlayerState;
import dev.orbit.cosmetic.client.render.PlayerFrame;
import dev.orbit.cosmetic.common.armor.ArmorSlot;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
*///?}

/**
 * Before 1.21.2: skips Minecraft's armor pieces a worn cosmetic hides (PlayerFrame#hiddenEquipment). Since then
 * PlayerState#hideArmor empties them in the render state instead, and this mixin does nothing.
 */
@Mixin(HumanoidArmorLayer.class)
public abstract class ArmorLayerMixin {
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

	private static void orbit$check(LivingEntity entity, EquipmentSlot slot, CallbackInfo ci) {
		if (!(entity instanceof AbstractClientPlayer player)) {
			return;
		}
		PlayerState state = PlayerState.of(player);
		PlayerFrame frame = state == null ? null : state.frame();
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
