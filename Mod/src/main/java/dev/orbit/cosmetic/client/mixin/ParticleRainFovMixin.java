package dev.orbit.cosmetic.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
//? if >=26.1 {
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//?}

/**
 * Particle Rain (when installed) sizes some particles by the player's field of view, which needs the player: in the
 * lobby (see LobbyStage) there is none, so the setting alone is used. Nothing happens without the mod, or if it changes.
 */
@Pseudo
@Mixin(targets = "pigcart.particlerain.VersionUtil", remap = false)
abstract class ParticleRainFovMixin {
	//? if >=26.1 {
	@Inject(method = "getFOV()F", at = @At("HEAD"), cancellable = true, require = 0)
	private static void orbit$noPlayer(CallbackInfoReturnable<Float> cir) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			cir.setReturnValue((float) (int) minecraft.options.fov().get());
		}
	}
	//?}
}
