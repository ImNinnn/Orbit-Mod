package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.video.FrameOverlay;
import dev.orbit.cosmetic.client.video.Recorder;
import dev.orbit.cosmetic.client.zoom.Zoom;
//? if >=1.21.6 {
import net.minecraft.client.gui.render.GuiRenderer;
//? if <26.2
/*import net.minecraft.client.renderer.fog.FogRenderer;*/
import net.minecraft.client.renderer.state.gui.GuiRenderState;
//?}
import net.minecraft.client.renderer.GameRenderer;
//? if >=26.1
import net.minecraft.client.renderer.state.GameRenderState;
import org.spongepowered.asm.mixin.Mixin;
//? if >=1.21.6 {
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
//?}
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Zoom and the menu's panorama shot hide the first-person hand. Recordings take the frame here: the world before the hand, or the whole frame
 * once the GUI is drawn, over which Orbit then draws what only the player sees.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	//? if >=1.21.6 {
	@Shadow
	@Final
	private GuiRenderer guiRenderer;
	//?}
	//? if >=1.21.6 <26.2 {
	/*@Shadow
	@Final
	private FogRenderer fogRenderer;
	*///?}
	//? if >=26.1 {
	@Shadow
	@Final
	private GameRenderState gameRenderState;
	//?} else if >=1.21.6 {
	/*@Shadow
	@Final
	private GuiRenderState guiRenderState;
	*///?}

	@Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
	private void orbit$beforeHand(CallbackInfo ci) {
		Recorder.get().worldDrawn();
		// (Orbit's panorama shot is taken without it too: 26.x draws it there.)
		if (Zoom.isZooming() || dev.orbit.cosmetic.client.gui.MenuPanorama.capturing()) {
			ci.cancel();
		}
	}

	//? if >=26.1 {
	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;endFrame()V"))
	//?} else if >=1.21.6 {
	/*@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;incrementFrameNumber()V"))
	*///?} else {
	/*@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;flush()V", shift = At.Shift.AFTER))
	*///?}
	private void orbit$afterGui(CallbackInfo ci) {
		//? if >=26.1 {
		GuiRenderState state = gameRenderState.guiRenderState;
		//?} else if >=1.21.6
		/*GuiRenderState state = guiRenderState;*/
		//? if >=26.2 {
		FrameOverlay.draw(state, guiRenderer::render);
		//?} else if >=1.21.6 {
		/*FrameOverlay.draw(state, () -> guiRenderer.render(fogRenderer.getBuffer(FogRenderer.FogMode.NONE)));
		*///?} else {
		/*FrameOverlay.draw();
		*///?}
	}
}
