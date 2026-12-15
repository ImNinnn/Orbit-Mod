package dev.orbit.cosmetic.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.orbit.cosmetic.client.render.PlayerFrame;
import dev.orbit.cosmetic.common.armor.ArmorSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=1.21.2 {
import dev.orbit.cosmetic.client.gfx.PlayerState;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
//?} else {
/*import dev.orbit.cosmetic.client.gfx.PlayerState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.world.entity.LivingEntity;
*///?}
//? if >=1.21.9 {
import net.minecraft.client.renderer.SubmitNodeCollector;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
*///?}

/** Skips Minecraft's elytra on players whose cosmetics hide it (PlayerFrame#hiddenEquipment). */
//? if >=1.21.2 {
@Mixin(WingsLayer.class)
//?} else
/*@Mixin(ElytraLayer.class)*/
public abstract class WingsLayerMixin {
	//? if >=1.21.9 {
	@Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
		at = @At("HEAD"), cancellable = true)
	private void orbit$hideElytra(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidRenderState state, float yRot, float xRot, CallbackInfo ci) {
		if (state instanceof AvatarRenderState avatar && orbit$hidden(PlayerState.of(avatar).frame())) {
			ci.cancel();
		}
	}
	//?} else if >=1.21.2 {
	/*@Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
		at = @At("HEAD"), cancellable = true)
	private void orbit$hideElytra(PoseStack poseStack, MultiBufferSource buffers, int light, HumanoidRenderState state, float yRot, float xRot, CallbackInfo ci) {
		if (state instanceof AvatarRenderState avatar && orbit$hidden(PlayerState.of(avatar).frame())) {
			ci.cancel();
		}
	}
	*///?} else {
	/*@Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
		at = @At("HEAD"), cancellable = true)
	private void orbit$hideElytra(PoseStack poseStack, MultiBufferSource buffers, int light, LivingEntity entity, float limbSwing, float limbSwingAmount, float partialTick,
		float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
		PlayerState state = entity instanceof AbstractClientPlayer player ? PlayerState.of(player) : null;
		if (state != null && orbit$hidden(state.frame())) {
			ci.cancel();
		}
	}
	*///?}

	private static boolean orbit$hidden(PlayerFrame frame) {
		return frame != null && (frame.hiddenEquipment & ArmorSlot.ELYTRA.bit()) != 0;
	}
}
