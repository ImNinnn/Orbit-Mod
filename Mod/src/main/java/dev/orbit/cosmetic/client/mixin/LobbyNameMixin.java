package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * The lobby draws the entities of the world left behind while no world is loaded: without a player to see them, they
 * show no names (the game would ask the player's team).
 */
@Mixin(LivingEntityRenderer.class)
abstract class LobbyNameMixin {
	//? if >=26.1 {
	@org.spongepowered.asm.mixin.injection.Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z",
		at = @org.spongepowered.asm.mixin.injection.At("HEAD"), cancellable = true)
	private void orbit$noPlayer(net.minecraft.world.entity.LivingEntity entity, double distance, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
		if (net.minecraft.client.Minecraft.getInstance().player == null) {
			cir.setReturnValue(false);
		}
	}
	//?}
}
