package dev.orbit.cosmetic.client.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * The lobby draws the entities of the world left behind while no world is loaded, so there is no player for the game to
 * ask whether an entity is hidden from them: it is hidden when it is invisible.
 */
@Mixin(Entity.class)
abstract class LobbyEntityMixin {
	//? if >=26.1 {
	@org.spongepowered.asm.mixin.Shadow
	public abstract boolean isInvisible();

	@org.spongepowered.asm.mixin.injection.Inject(method = "isInvisibleTo(Lnet/minecraft/world/entity/player/Player;)Z",
		at = @org.spongepowered.asm.mixin.injection.At("HEAD"), cancellable = true)
	private void orbit$noPlayer(net.minecraft.world.entity.player.Player player, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
		if (player == null) {
			cir.setReturnValue(isInvisible());
		}
	}
	//?}
}
