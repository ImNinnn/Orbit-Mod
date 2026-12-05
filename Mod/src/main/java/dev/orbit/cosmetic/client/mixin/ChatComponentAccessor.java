package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The game's chat messages, newest first, and its lines as shown (the chat tabs stand over them). */
@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
	@Accessor("allMessages")
	List<GuiMessage> orbit$messages();

	@Accessor("trimmedMessages")
	List<?> orbit$lines();
}
