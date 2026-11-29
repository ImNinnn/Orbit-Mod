package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.zoom.Zoom;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom: the field of view divided by the zoom level. */
//? if >=26.1 {
@Mixin(Camera.class)
abstract class CameraMixin {
	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void orbit$zoom(float partialTicks, CallbackInfoReturnable<Float> cir) {
		cir.setReturnValue(orbit$zoomed(cir.getReturnValueF(), true));
	}
//?} else if >=1.21.2 {
/*// Before 26.1 the game renderer works the field of view out.
@Mixin(net.minecraft.client.renderer.GameRenderer.class)
abstract class CameraMixin {
	@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
	private void orbit$zoom(Camera camera, float partialTicks, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
		cir.setReturnValue(orbit$zoomed(cir.getReturnValueF(), useFovSetting));
	}
*///?} else {
/*// Before 1.21.2 the field of view is a double.
@Mixin(net.minecraft.client.renderer.GameRenderer.class)
abstract class CameraMixin {
	@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
	private void orbit$zoom(Camera camera, float partialTicks, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
		cir.setReturnValue((double) orbit$zoomed((float) cir.getReturnValueD(), useFovSetting));
	}
*///?}

	@org.spongepowered.asm.mixin.Unique
	private static float orbit$zoomed(float fov, boolean world) {
		Zoom.update();
		float zoomed = Zoom.apply(fov);
		if (world) {
			// (The hand has a view of its own.)
			Zoom.lastFov = zoomed;
		}
		return zoomed;
	}
}
