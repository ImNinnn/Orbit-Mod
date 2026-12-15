package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.model.HumanoidModel;
import org.spongepowered.asm.mixin.Mixin;
//? if >=1.21.9 {
import dev.orbit.cosmetic.client.gfx.PlayerState;
import dev.orbit.cosmetic.client.render.PivotPoses;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?}

/**
 * From 1.21.9: armor models are posed when drawn, from the player's render state, so they are moved onto the
 * wearer's Figura armor pivots then (see ArmorLayerMixin, PivotPoses#poseArmor). Before, ArmorLayerMixin does it.
 */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
	//? if >=1.21.9 {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void orbit$toArmorPivots(HumanoidRenderState state, CallbackInfo ci) {
		if (!(state instanceof AvatarRenderState avatar)) {
			return;
		}
		HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
		EquipmentSlot slot = PivotPoses.armorSlotOf(model);
		if (slot != null) {
			PivotPoses.poseArmor(model, slot, PlayerState.of(avatar).frame());
		}
	}
	//?}
}
