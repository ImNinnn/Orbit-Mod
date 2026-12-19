package dev.orbit.cosmetic.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
//? if >=26.3 <26.4 {
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//?}

/**
 * In 26.3 the game reads every picture back from the graphics card through one shared read framebuffer, and reading a
 * depth picture turns its colour reading off (glReadBuffer NONE) without turning it on again. The game itself never
 * reads depth, but mods do (Distant Horizons): from then on every screenshot, world icon and menu panorama reads no
 * colour, which crashes or gives garbage depending on the driver. Colour reading is turned on again before each colour
 * read. Applied only on 26.3 (see OrbitMixinPlugin).
 */
// (Named, not imported, and Pseudo: the class is only there from 26.3.)
@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
abstract class ReadColorMixin {
	//? if >=26.3 <26.4 {
	@Inject(method = "copyTextureToBuffer(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;JLjava/lang/Runnable;IIIII)V",
		at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/opengl/GlStateManager;_readPixels(IIIIIIJ)V"))
	private void orbit$readColor(com.mojang.renderpearl.api.textures.GpuTexture source, com.mojang.renderpearl.api.buffers.GpuBuffer destination, long offset,
		Runnable callback, int mipLevel, int x, int y, int width, int height, CallbackInfo ci) {
		if (!source.getFormat().hasDepthAspect()) {
			// GL_COLOR_ATTACHMENT0, which the read framebuffer's colour picture is bound to.
			com.mojang.renderpearl.backend.opengl.GlStateManager._glReadBuffer(36064);
		}
	}
	//?}
}
