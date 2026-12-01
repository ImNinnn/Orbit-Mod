package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.chat.ChatLines;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hears what the player sends, to know their own messages when they come back in the chat. */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	@Inject(method = "sendChat(Ljava/lang/String;)V", at = @At("HEAD"))
	private void orbit$sent(String message, CallbackInfo ci) {
		ChatLines.sent(message);
	}

	@Inject(method = "sendCommand(Ljava/lang/String;)V", at = @At("HEAD"))
	private void orbit$sentCommand(String command, CallbackInfo ci) {
		ChatLines.sentCommand(command);
	}
}
