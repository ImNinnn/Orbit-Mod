package dev.orbit.cosmetic.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.orbit.cosmetic.client.camera.UnlockedCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Unlock camera: the camera takes its own direction instead of the player's (see {@link UnlockedCamera}). */
@Mixin(Camera.class)
abstract class UnlockedCameraMixin {
	//? if >=26.1 {
	@WrapOperation(method = "alignWithEntity(F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
	//?} else if >=1.21.11 {
	/*@WrapOperation(method = "setup(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;ZZF)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
	*///?} else {
	/*@WrapOperation(method = "setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
	*///?}
	private float orbit$unlockedYRot(Entity entity, float partialTicks, Operation<Float> original) {
		return entity == net.minecraft.client.Minecraft.getInstance().player && UnlockedCamera.unlocked() ? UnlockedCamera.yRot() : original.call(entity, partialTicks);
	}

	//? if >=26.1 {
	@WrapOperation(method = "alignWithEntity(F)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
	//?} else if >=1.21.11 {
	/*@WrapOperation(method = "setup(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;ZZF)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
	*///?} else {
	/*@WrapOperation(method = "setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
	*///?}
	private float orbit$unlockedXRot(Entity entity, float partialTicks, Operation<Float> original) {
		return entity == net.minecraft.client.Minecraft.getInstance().player && UnlockedCamera.unlocked() ? UnlockedCamera.xRot() : original.call(entity, partialTicks);
	}
}
