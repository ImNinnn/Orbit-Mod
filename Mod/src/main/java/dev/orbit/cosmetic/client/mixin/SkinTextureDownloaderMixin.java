package dev.orbit.cosmetic.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
//? if >=26.4 {
/*import com.mojang.blaze3d.platform.NativeImage;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import net.minecraft.core.ClientAsset;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
*///?}

/**
 * Since 26.4 a downloaded skin's pixels are gone once it is on the graphics card; Orbit's skin masks are made from
 * them, so a copy is kept as the game registers the skin. Applied only from 26.4 (see OrbitMixinPlugin): earlier
 * textures keep their pixels.
 */
// (Named, not imported: the class is not there before 1.21.2.)
@Mixin(targets = "net.minecraft.client.renderer.texture.SkinTextureDownloader")
abstract class SkinTextureDownloaderMixin {
	//? if >=26.4 {
	/*@Inject(method = "registerTextureInManager", at = @At("HEAD"))
	private void orbit$keepPixels(ClientAsset.Texture texture, NativeImage contents, CallbackInfoReturnable<CompletableFuture<ClientAsset.Texture>> cir) {
		OrbitTextures.downloaded(texture.texturePath(), contents);
	}
	*///?}
}
