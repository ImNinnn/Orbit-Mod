package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Before 1.21.5 Minecraft takes its panorama pictures by binding a picture of their size and drawing the world into
 * it. Whatever binds the game's main picture again while the world is drawn (Fabulous graphics, post effects, mods
 * such as Create's) then draws there instead, and the pictures stay as blank as they started (white). While Orbit
 * takes the panorama, the game's main picture is the panorama's, so all of them draw into it. Later versions draw
 * into the main picture itself.
 */
@Mixin(Minecraft.class)
abstract class PanoramaShotMixin {
	//? if <1.21.5 {
	/*/^* The picture the panorama is being drawn into, while it is. ^/
	@org.spongepowered.asm.mixin.Unique
	private static com.mojang.blaze3d.pipeline.@org.jspecify.annotations.Nullable RenderTarget orbit$shot;

	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "grabPanoramixScreenshot(Ljava/io/File;II)Lnet/minecraft/network/chat/Component;",
		at = @org.spongepowered.asm.mixin.injection.At("STORE"), ordinal = 0)
	private com.mojang.blaze3d.pipeline.RenderTarget orbit$shotMade(com.mojang.blaze3d.pipeline.RenderTarget target) {
		orbit$shot = dev.orbit.cosmetic.client.gui.MenuPanorama.capturing() ? target : null;
		return target;
	}

	/^* Before the picture is thrown away (Minecraft then binds its main picture again and remakes Fabulous's). ^/
	@org.spongepowered.asm.mixin.injection.Inject(method = "grabPanoramixScreenshot(Ljava/io/File;II)Lnet/minecraft/network/chat/Component;",
		at = @org.spongepowered.asm.mixin.injection.At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;destroyBuffers()V"))
	private void orbit$shotDone(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<?> cir) {
		orbit$shot = null;
	}

	@org.spongepowered.asm.mixin.injection.Inject(method = "getMainRenderTarget()Lcom/mojang/blaze3d/pipeline/RenderTarget;",
		at = @org.spongepowered.asm.mixin.injection.At("HEAD"), cancellable = true)
	private void orbit$intoShot(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<com.mojang.blaze3d.pipeline.RenderTarget> cir) {
		var shot = orbit$shot;
		if (shot != null && dev.orbit.cosmetic.client.gui.MenuPanorama.capturing()) {
			cir.setReturnValue(shot);
		}
	}
	*///?}
}
