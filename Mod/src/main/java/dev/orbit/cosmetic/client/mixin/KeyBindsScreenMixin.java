package dev.orbit.cosmetic.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.gui.keyboard.KeyBindScreen;
import dev.orbit.cosmetic.client.gui.keyboard.KeyboardLayout;
import dev.orbit.cosmetic.client.gui.keyboard.KeyboardWidget;
import dev.orbit.cosmetic.client.gui.keyboard.KeyBindings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21 {
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
//?} else {
/*import net.minecraft.client.gui.screens.controls.KeyBindsList;
import net.minecraft.client.gui.screens.controls.KeyBindsScreen;
*///?}
//? if >=1.21.9
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Minecraft's Key Binds screen with a keyboard in its upper half; its own list keeps the lower half. */
@Mixin(KeyBindsScreen.class)
abstract class KeyBindsScreenMixin extends Screen {
	@Shadow
	public @Nullable KeyMapping selectedKey;
	@Shadow
	private KeyBindsList keyBindsList;
	@Unique
	private @Nullable KeyboardWidget orbit$keyboard;
	@Unique
	private @Nullable Button orbit$letters;
	@Unique
	private @Nullable Button orbit$size;

	private KeyBindsScreenMixin(Component title) {
		super(title);
	}

	//? if >=1.21 {
	@Inject(method = "repositionElements", at = @At("TAIL"))
	//?} else
	/*@Inject(method = "init", at = @At("TAIL"))*/
	private void orbit$addKeyboard(CallbackInfo ci) {
		// (Mods that replace this screen build on it, with a list of their own: those are left as they are.)
		if ((Object) this.getClass() != KeyBindsScreen.class || !OrbitClient.get().config().keybindKeyboard) {
			return;
		}
		// Back from a key's menu, or the window was resized: the widgets are still there, unless the screen was emptied.
		if (orbit$keyboard == null || !children().contains(orbit$keyboard)) {
			orbit$keyboard = addRenderableWidget(new KeyboardWidget(orbit$layout(), () -> selectedKey, this::orbit$pressed));
			orbit$letters = addRenderableWidget(Button.builder(Component.empty(), button -> {
				ClientConfig config = OrbitClient.get().config();
				config.keyboardAzerty = !orbit$azerty();
				orbit$changed(config);
			}).size(60, 20).tooltip(Tooltip.create(Component.translatable("orbit_cosmetic.keyboard.letters"))).build());
			orbit$size = addRenderableWidget(Button.builder(Component.empty(), button -> {
				ClientConfig config = OrbitClient.get().config();
				config.keyboardSize = config.keyboardSize.next();
				orbit$changed(config);
			}).size(60, 20).tooltip(Tooltip.create(Component.translatable("orbit_cosmetic.keyboard.size"))).build());
		}
		orbit$place();
		keyBindsList.refreshEntries();
		//? if >=26.4
		/*((KeyBindsScreen) (Object) this).updateResetAllButton();*/
	}

	@Unique
	private void orbit$place() {
		// On both sides of the title, where they stay whatever the keyboard's size.
		orbit$letters.setPosition(width / 2 - 150, 6);
		orbit$size.setPosition(width / 2 + 90, 6);
		orbit$letters.setMessage(Component.literal(orbit$azerty() ? "AZERTY" : "QWERTY"));
		orbit$size.setMessage(Component.literal(OrbitClient.get().config().keyboardSize.label));
		int middle = height / 2;
		orbit$keyboard.place(8, 32, width - 16, middle - 4 - 32);
		//? if >=1.21 {
		keyBindsList.updateSizeAndPosition(width, height - ((KeyBindsScreen) (Object) this).layout.getFooterHeight() - middle, middle);
		//?} else
		/*keyBindsList.updateSize(width + 45, height, middle, height - 32);*/
	}

	@Unique
	private static boolean orbit$azerty() {
		Boolean chosen = OrbitClient.get().config().keyboardAzerty;
		return chosen != null ? chosen : KeyboardLayout.computerIsAzerty();
	}

	@Unique
	private static KeyboardLayout orbit$layout() {
		return new KeyboardLayout(OrbitClient.get().config().keyboardSize, orbit$azerty());
	}

	@Unique
	private void orbit$changed(ClientConfig config) {
		config.save();
		orbit$keyboard.layout(orbit$layout());
		orbit$place();
	}

	/** A key was clicked: it goes to the binding that waits for one, else its menu opens. */
	@Unique
	private void orbit$pressed(KeyboardLayout.Key key) {
		if (selectedKey == null) {
			Compat.setScreen(new KeyBindScreen(this, key.input()));
			return;
		}
		KeyBindings.bind(selectedKey, key.input());
		selectedKey = null;
		keyBindsList.resetMappingAndUpdateButtons();
		//? if >=26.4
		/*((KeyBindsScreen) (Object) this).updateResetAllButton();*/
	}

	/** While a binding waits for a key, Minecraft gives it the mouse button of any click: not of one on the keyboard. */
	//? if >=1.21.9 {
	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void orbit$clickKeyboard(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
		double x = event.x();
		double y = event.y();
		int button = event.button();
	//?} else {
	/*@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void orbit$clickKeyboard(double x, double y, int button, CallbackInfoReturnable<Boolean> cir) {
	*///?}
		if (selectedKey == null || button != InputConstants.MOUSE_BUTTON_LEFT || orbit$keyboard == null || !children().contains(orbit$keyboard)) {
			return;
		}
		KeyboardLayout.Key key = orbit$keyboard.keyAt(x, y);
		if (key != null) {
			if (key.input() != null) {
				KeyBindings.clickSound();
				orbit$pressed(key);
			}
			cir.setReturnValue(true);
		}
	}
}
