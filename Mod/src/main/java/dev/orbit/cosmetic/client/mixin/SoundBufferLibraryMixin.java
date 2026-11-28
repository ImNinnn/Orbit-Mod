package dev.orbit.cosmetic.client.mixin;

import com.mojang.blaze3d.audio.SoundBuffer;
import dev.orbit.cosmetic.client.video.GameSound;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/** Remembers which file each loaded sound came from, for recordings. */
@Mixin(SoundBufferLibrary.class)
abstract class SoundBufferLibraryMixin {
	@Inject(method = "getCompleteBuffer", at = @At("RETURN"), cancellable = true)
	private void orbit$remember(Identifier location, CallbackInfoReturnable<CompletableFuture<SoundBuffer>> cir) {
		// Noted before the game hears of the sound (and plays it).
		cir.setReturnValue(cir.getReturnValue().thenApply(buffer -> {
			GameSound.loaded(buffer, location);
			return buffer;
		}));
	}
}
