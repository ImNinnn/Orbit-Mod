package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.gfx.PlayerState;
import dev.orbit.cosmetic.client.render.PivotPoses;
import dev.orbit.cosmetic.client.render.PlayerFrame;
import dev.orbit.cosmetic.client.render.Pivots;
import dev.orbit.cosmetic.common.model.FiguraPivot;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.object.equipment.ElytraModel;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=1.21.2 {
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
//?} else {
/*import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
*///?}

import java.util.List;

/** Hangs a player's elytra wings from the Figura elytra pivots of what they wear (see PivotPoses#poseWing). */
@Mixin(ElytraModel.class)
public abstract class ElytraModelMixin {
	@Shadow
	@Final
	private ModelPart rightWing;

	@Shadow
	@Final
	private ModelPart leftWing;

	@Unique
	private void orbit$toWingPivots(@Nullable PlayerFrame frame) {
		PivotPoses.poseWing(rightWing, orbit$first(Pivots.of(frame, FiguraPivot.RIGHT_ELYTRA)));
		PivotPoses.poseWing(leftWing, orbit$first(Pivots.of(frame, FiguraPivot.LEFT_ELYTRA)));
	}

	@Unique
	private static @Nullable Matrix4f orbit$first(@Nullable List<Matrix4f> pivots) {
		return pivots == null ? null : pivots.get(0);
	}

	//? if >=1.21.2 {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void orbit$wingPivots(HumanoidRenderState state, CallbackInfo ci) {
		if (state instanceof AvatarRenderState avatar) {
			orbit$toWingPivots(PlayerState.of(avatar).frame());
		}
	}
	//?} else {
	/*@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
	private void orbit$wingPivots(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
		PlayerState state = entity instanceof AbstractClientPlayer player ? PlayerState.of(player) : null;
		if (state != null) {
			orbit$toWingPivots(state.frame());
		}
	}
	*///?}
}
