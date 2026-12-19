package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.zoom.Zoom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While zooming, the scroll wheel zooms instead of changing the selected hotbar slot; with the camera unlocked, the
 * mouse turns the camera instead of the player. Every mouse button pressed is
 * noted for the keystrokes HUD component (Minecraft only keeps the left, middle and right ones).
 */
@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	//? if >=1.21.9 {
	@Inject(method = "onButton", at = @At("HEAD"))
	private void orbit$buttons(long handle, net.minecraft.client.input.MouseButtonInfo info, int action, CallbackInfo ci) {
		if (handle == Minecraft.getInstance().getWindow().handle()) {
			dev.orbit.cosmetic.client.hud.HudInput.mouseButton(info.button(), action != com.mojang.blaze3d.platform.InputConstants.RELEASE);
		}
	}
	//?} else {
	/*@Inject(method = "onPress(JIII)V", at = @At("HEAD"))
	private void orbit$buttons(long handle, int button, int action, int modifiers, CallbackInfo ci) {
		if (handle == Minecraft.getInstance().getWindow().getWindow()) {
			boolean down = action != com.mojang.blaze3d.platform.InputConstants.RELEASE;
			dev.orbit.cosmetic.client.hud.HudInput.mouseButton(button, down);
			if (down) {
				// Screens before 1.21.9 are not told about double clicks: Orbit's work it out from here.
				dev.orbit.settings.input.OrbitClick.pressed(button);
			}
		}
	}
	*///?}

	/** Unlock camera: the mouse turns the camera instead of the player. */
	//? if >=1.20.5 {
	@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "turnPlayer(D)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	//?} else {
	/*@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "turnPlayer()V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	*///?}
	private void orbit$unlockedCamera(net.minecraft.client.player.LocalPlayer player, double dx, double dy,
		com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
		if (dev.orbit.cosmetic.client.camera.UnlockedCamera.unlocked()) {
			dev.orbit.cosmetic.client.camera.UnlockedCamera.turn(dx, dy);
		} else {
			original.call(player, dx, dy);
		}
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void orbit$scrollZoom(long handle, double xoffset, double yoffset, CallbackInfo ci) {
		if (handle == Compat.windowHandle() && Compat.screen() == null && Zoom.scroll(yoffset)) {
			ci.cancel();
		}
	}
}
