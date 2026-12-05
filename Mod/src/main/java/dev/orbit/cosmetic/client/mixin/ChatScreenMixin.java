package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.chat.EmojiInput;
import dev.orbit.cosmetic.client.input.OrbitKey;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.screens.ChatScreen;
//? if >=1.21.9
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tab while emojis are offered writes the first one, before Minecraft completes names with it; Enter sends to the
 * conversation the chat's tabs show (see ChatTabs).
 */
@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
	//? if >=1.21.9 {
	@Inject(method = "keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z", at = @At("HEAD"), cancellable = true)
	private void orbit$tab(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
		orbit$complete(new OrbitKey(event), cir);
	}
	//?} else {
	/*@Inject(method = "keyPressed(III)Z", at = @At("HEAD"), cancellable = true)
	private void orbit$tab(int key, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
		orbit$complete(new OrbitKey(key, scanCode, modifiers), cir);
	}
	*///?}

	@Unique
	private void orbit$complete(OrbitKey key, CallbackInfoReturnable<Boolean> cir) {
		if (key.key() == InputConstants.KEY_TAB && !key.hasShiftDown() && !key.hasControlDown() && EmojiInput.tab((ChatScreen) (Object) this)) {
			cir.setReturnValue(true);
		} else if ((key.key() == InputConstants.KEY_RETURN || key.key() == InputConstants.KEY_NUMPADENTER)
			&& dev.orbit.cosmetic.client.chat.ChatTabs.enter((ChatScreen) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}
