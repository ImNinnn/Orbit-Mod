package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.orbit.cosmetic.client.OrbitKeys;
import dev.orbit.cosmetic.client.host.Hosting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reads the address e4mc announces when a world goes online, to invite friends with it; shows the whole chat, as when
 * typing, while the chat peek key is held; and shows emojis, chat bubbles and the chat style.
 */
@Mixin(ChatComponent.class)
abstract class ChatComponentMixin {
	//? if >=26.1 {
	@Inject(method = "addClientSystemMessage", at = @At("HEAD"))
	private void orbit$clientLine(Component message, CallbackInfo ci) {
		Hosting.chatLine(message);
	}

	@Inject(method = "addServerSystemMessage", at = @At("HEAD"))
	private void orbit$serverLine(Component message, CallbackInfo ci) {
		Hosting.chatLine(message);
	}

	@ModifyVariable(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
		at = @At("HEAD"), argsOnly = true)
	private ChatComponent.DisplayMode orbit$peek(ChatComponent.DisplayMode mode) {
		return mode == ChatComponent.DisplayMode.BACKGROUND && OrbitKeys.peekingChat() ? ChatComponent.DisplayMode.FOREGROUND : mode;
	}
	//?} else {
	/*// System messages (the game's own and the server's) all arrive here before 26.1.
	@Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"))
	private void orbit$systemLine(Component message, CallbackInfo ci) {
		Hosting.chatLine(message);
	}
	*///?}

	//? if >=26.1 {
	//?} else if >=1.21.11 {
	/*// The first flag is "focused" (the chat screen passes true): every line, with its background.
	@ModifyVariable(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIIZZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private boolean orbit$peek(boolean focused) {
		return focused || OrbitKeys.peekingChat();
	}
	*///?} else if >=1.20.2 {
	/*// The flag is "focused" (the chat screen passes true): every line, with its background.
	@ModifyVariable(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private boolean orbit$peek(boolean focused) {
		return focused || OrbitKeys.peekingChat();
	}
	*///?} else {
	/*// Before 1.20.2 the chat asks itself whether it is focused (the chat screen is open).
	@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;III)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;isChatFocused()Z"))
	private boolean orbit$peek(boolean focused) {
		return focused || OrbitKeys.peekingChat();
	}
	*///?}

	// ---------------------------------------------------------------- emojis, chat bubbles, the chat style

	//? if >=26.1 {
	@ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
		at = @At("HEAD"), argsOnly = true)
	//?} else
	/*@ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V", at = @At("HEAD"), argsOnly = true)*/
	private Component orbit$arrived(Component message) {
		Component shown = dev.orbit.cosmetic.client.chat.EmojiText.display(message);
		dev.orbit.cosmetic.client.chat.ChatBubbles.arrived(shown);
		return shown;
	}

	//? if >=26.1 {
	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
		at = @At("HEAD"), cancellable = true)
	private void orbit$style(GuiGraphicsExtractor graphics, net.minecraft.client.gui.Font font, int ticks, int mouseX, int mouseY, ChatComponent.DisplayMode mode, boolean insertions,
		CallbackInfo ci) {
		// Where the game says that chatting is restricted, its own chat stays.
		if (mode.showRestrictedPrompt) {
			return;
		}
	//?} else if >=1.21.11 {
	/*@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIIZZ)V", at = @At("HEAD"), cancellable = true)
	private void orbit$style(GuiGraphicsExtractor graphics, net.minecraft.client.gui.Font font, int ticks, int mouseX, int mouseY, boolean focused, boolean insertions, CallbackInfo ci) {
	*///?} else if >=1.20.2 {
	/*@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIZ)V", at = @At("HEAD"), cancellable = true)
	private void orbit$style(GuiGraphicsExtractor graphics, int ticks, int mouseX, int mouseY, boolean focused, CallbackInfo ci) {
	*///?} else {
	/*@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;III)V", at = @At("HEAD"), cancellable = true)
	private void orbit$style(GuiGraphicsExtractor graphics, int ticks, int mouseX, int mouseY, CallbackInfo ci) {
	*///?}
		if (dev.orbit.cosmetic.client.chat.ChatStyle.active() && !orbit$hiddenByOptions()) {
			dev.orbit.cosmetic.client.chat.ChatStyle.draw(dev.orbit.cosmetic.client.gfx.OrbitGraphics.of(graphics), (ChatComponent) (Object) this, ticks, mouseX, mouseY);
			ci.cancel();
		}
	}

	/** Chat turned off in the game's options: the game shows none then. */
	@org.spongepowered.asm.mixin.Unique
	private static boolean orbit$hiddenByOptions() {
		//? if >=26.1 {
		return false;
		//?} else
		/*return Minecraft.getInstance().options.chatVisibility().get() == net.minecraft.world.entity.player.ChatVisiblity.HIDDEN;*/
	}

	//? if >=1.21.11 {
	//? if >=26.1 {
	@Inject(method = "captureClickableText(Lnet/minecraft/client/gui/ActiveTextCollector;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V", at = @At("HEAD"), cancellable = true)
	private void orbit$clickable(net.minecraft.client.gui.ActiveTextCollector collector, int height, int ticks, ChatComponent.DisplayMode mode, CallbackInfo ci) {
		if (mode.showRestrictedPrompt) {
			return;
		}
	//?} else {
	/*@Inject(method = "captureClickableText(Lnet/minecraft/client/gui/ActiveTextCollector;IIZ)V", at = @At("HEAD"), cancellable = true)
	private void orbit$clickable(net.minecraft.client.gui.ActiveTextCollector collector, int height, int ticks, boolean focused, CallbackInfo ci) {
	*///?}
		if (dev.orbit.cosmetic.client.chat.ChatStyle.active()) {
			var parameters = collector.defaultParameters();
			dev.orbit.cosmetic.client.chat.ChatStyle.lines((text, x, y, scale) -> collector.accept(net.minecraft.client.gui.TextAlignment.LEFT, 0, 0,
				parameters.withPose(new org.joml.Matrix3x2f(parameters.pose()).translate(x, y).scale(scale, scale)), text));
			ci.cancel();
		}
	}
	//?} else {
	/*@Inject(method = "getClickedComponentStyleAt(DD)Lnet/minecraft/network/chat/Style;", at = @At("HEAD"), cancellable = true)
	private void orbit$clickable(double x, double y, CallbackInfoReturnable<net.minecraft.network.chat.Style> cir) {
		if (dev.orbit.cosmetic.client.chat.ChatStyle.active()) {
			cir.setReturnValue(dev.orbit.cosmetic.client.chat.ChatStyle.styleAt(x, y));
		}
	}

	@Inject(method = "getMessageTagAt(DD)Lnet/minecraft/client/GuiMessageTag;", at = @At("HEAD"), cancellable = true)
	private void orbit$noTag(double x, double y, CallbackInfoReturnable<net.minecraft.client.GuiMessageTag> cir) {
		if (dev.orbit.cosmetic.client.chat.ChatStyle.active()) {
			cir.setReturnValue(null);
		}
	}
	*///?}

	@Inject(method = "scrollChat(I)V", at = @At("HEAD"), cancellable = true)
	private void orbit$scroll(int lines, CallbackInfo ci) {
		if (dev.orbit.cosmetic.client.chat.ChatStyle.active()) {
			dev.orbit.cosmetic.client.chat.ChatStyle.scroll(lines);
			ci.cancel();
		}
	}

	@Inject(method = "resetChatScroll()V", at = @At("HEAD"))
	private void orbit$resetScroll(CallbackInfo ci) {
		dev.orbit.cosmetic.client.chat.ChatStyle.resetScroll();
	}

	/**
	 * As many lines as when typing. (Not by claiming the chat is focused: the HUD does not draw the chat at all
	 * while it is, since the chat screen draws it then.)
	 */
	@Inject(method = "getHeight()I", at = @At("HEAD"), cancellable = true)
	private void orbit$peekHeight(CallbackInfoReturnable<Integer> cir) {
		if (OrbitKeys.peekingChat()) {
			cir.setReturnValue(ChatComponent.getHeight(Minecraft.getInstance().options.chatHeightFocused().get()));
		}
	}
}
