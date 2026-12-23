package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.OrbitData;
import dev.orbit.cosmetic.client.ServerPrivacy;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
//? if >=1.21.9 {
import net.minecraft.client.gui.screens.ManageServerScreen;
//?} else
/*import net.minecraft.client.gui.screens.EditServerScreen;*/
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft's screen to add or edit a server also asks whether the Discord status may name it. */
//? if >=1.21.9 {
@Mixin(ManageServerScreen.class)
//?} else
/*@Mixin(EditServerScreen.class)*/
abstract class EditServerPrivacyMixin extends Screen {
	@Shadow
	@Final
	private ServerData serverData;
	@Shadow
	private EditBox ipEdit;
	/** Kept when the window changes size; saved with the rest of the screen. */
	@Unique
	private ServerPrivacy.@Nullable Choice orbit$choice;

	private EditServerPrivacyMixin(Component title) {
		super(title);
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void orbit$addChoice(CallbackInfo ci) {
		if (!OrbitData.settings().discordPresence) {
			return;
		}
		if (orbit$choice == null) {
			orbit$choice = ServerPrivacy.choice(serverData.ip);
		}
		// Between the resource pack button and Done, in the gap Minecraft leaves there.
		addRenderableWidget(Button.builder(orbit$label(), button -> {
			orbit$choice = orbit$choice.next();
			button.setMessage(orbit$label());
		}).bounds(width / 2 - 100, height / 4 + 94, 200, 18).tooltip(Tooltip.create(Component.translatable("orbit_cosmetic.settings.discord_server.tooltip"))).build());
	}

	@Unique
	private Component orbit$label() {
		return Component.translatable("orbit_cosmetic.servers.discord", orbit$choice.label());
	}

	@Inject(method = "onAdd", at = @At("HEAD"))
	private void orbit$saveChoice(CallbackInfo ci) {
		if (orbit$choice != null) {
			ServerPrivacy.choose(ipEdit.getValue(), orbit$choice);
		}
	}
}
