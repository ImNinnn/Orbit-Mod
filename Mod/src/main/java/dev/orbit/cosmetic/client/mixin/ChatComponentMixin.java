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
 * typing, while the chat peek key is held; and shows emojis, chat bubbles and the chat's tabs (see ChatTabs).
 */
@Mixin(ChatComponent.class)
abstract class ChatComponentMixin {
	//? if >=26.1 {
	@Inject(method = "addClientSystemMessage", at = @At("HEAD"))
	private void orbit$clientLine(Component message, CallbackInfo ci) {
		Hosting.chatLine(message);
		dev.orbit.cosmetic.client.map.MapRules.heard(message);
	}

	@Inject(method = "addServerSystemMessage", at = @At("HEAD"))
	private void orbit$serverLine(Component message, CallbackInfo ci) {
		Hosting.chatLine(message);
		dev.orbit.cosmetic.client.map.MapRules.heard(message);
	}

	// (Since 26.4 the chat is not told where the mouse is: one int, the ticks, instead of three.)
	//? if >=26.4 {
	/*@ModifyVariable(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;ILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
		at = @At("HEAD"), argsOnly = true)
	*///?} else {
	@ModifyVariable(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
		at = @At("HEAD"), argsOnly = true)
	//?}
	private ChatComponent.DisplayMode orbit$peek(ChatComponent.DisplayMode mode) {
		return mode == ChatComponent.DisplayMode.BACKGROUND && OrbitKeys.peekingChat() ? ChatComponent.DisplayMode.FOREGROUND : mode;
	}
	//?} else {
	/*// System messages (the game's own and the server's) all arrive here before 26.1.
	@Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"))
	private void orbit$systemLine(Component message, CallbackInfo ci) {
		Hosting.chatLine(message);
		dev.orbit.cosmetic.client.map.MapRules.heard(message);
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

	// ---------------------------------------------------------------- emojis, chat bubbles, the chat's tabs

	//? if >=26.1 {
	@ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
		at = @At("HEAD"), argsOnly = true)
	//?} else
	/*@ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V", at = @At("HEAD"), argsOnly = true)*/
	private Component orbit$arrived(Component message) {
		Component shown = dev.orbit.cosmetic.client.chat.EmojiText.display(message);
		dev.orbit.cosmetic.client.chat.ChatBubbles.arrived(shown);
		dev.orbit.cosmetic.client.chat.ChatTabs.serverMessage();
		return shown;
	}

	//? if >=26.4 {
	/*@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;ILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
		at = @At("HEAD"), cancellable = true)
	private void orbit$style(GuiGraphicsExtractor graphics, net.minecraft.client.gui.Font font, int ticks, ChatComponent.DisplayMode mode, boolean insertions, CallbackInfo ci) {
		int mouseX = graphics.mouseX();
		int mouseY = graphics.mouseY();
		// Where the game says that chatting is restricted, its own chat stays.
		if (mode.restrictedPrompt != null) {
			return;
		}
	*///?} else if >=26.1 {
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
		// The tabs over the chat; Orbit's conversations in its place.
		if (!orbit$hiddenByOptions() && dev.orbit.cosmetic.client.chat.ChatTabs.draw(dev.orbit.settings.gfx.OrbitGraphics.of(graphics), (ChatComponent) (Object) this, mouseX, mouseY)) {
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
		//? if >=26.4 {
		/*if (mode.restrictedPrompt != null) {
		*///?} else {
		if (mode.showRestrictedPrompt) {
		//?}
			return;
		}
	//?} else {
	/*@Inject(method = "captureClickableText(Lnet/minecraft/client/gui/ActiveTextCollector;IIZ)V", at = @At("HEAD"), cancellable = true)
	private void orbit$clickable(net.minecraft.client.gui.ActiveTextCollector collector, int height, int ticks, boolean focused, CallbackInfo ci) {
	*///?}
		// Nothing of the game's chat to click while Orbit's conversations are in its place.
		if (dev.orbit.cosmetic.client.chat.ChatTabs.replacesGame()) {
			ci.cancel();
		}
	}
	//?} else {
	/*@Inject(method = "getClickedComponentStyleAt(DD)Lnet/minecraft/network/chat/Style;", at = @At("HEAD"), cancellable = true)
	private void orbit$clickable(double x, double y, CallbackInfoReturnable<net.minecraft.network.chat.Style> cir) {
		if (dev.orbit.cosmetic.client.chat.ChatTabs.replacesGame()) {
			cir.setReturnValue(null);
		}
	}

	@Inject(method = "getMessageTagAt(DD)Lnet/minecraft/client/GuiMessageTag;", at = @At("HEAD"), cancellable = true)
	private void orbit$noTag(double x, double y, CallbackInfoReturnable<net.minecraft.client.GuiMessageTag> cir) {
		if (dev.orbit.cosmetic.client.chat.ChatTabs.replacesGame()) {
			cir.setReturnValue(null);
		}
	}
	*///?}

	/** Orbit's conversations scroll themselves (see ChatTabs): the game's chat stays where it was. */
	@Inject(method = "scrollChat(I)V", at = @At("HEAD"), cancellable = true)
	private void orbit$scroll(int lines, CallbackInfo ci) {
		if (dev.orbit.cosmetic.client.chat.ChatTabs.replacesGame()) {
			ci.cancel();
		}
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
