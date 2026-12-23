package dev.orbit.cosmetic.client.mixin;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.OrbitSettingsScreen;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21 {
import net.minecraft.client.gui.screens.options.OptionsScreen;
//?} else
/*import net.minecraft.client.gui.screens.OptionsScreen;*/
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A square button to Orbit's settings in Minecraft's Options screen, on the left of Telemetry Data. */
@Mixin(OptionsScreen.class)
abstract class OptionsScreenMixin extends Screen {
	/** The button's side, and the gap between it and Telemetry Data. */
	@Unique
	private static final int ORBIT$SQUARE = 20;
	@Unique
	private static final int ORBIT$GAP = 4;
	@Unique
	private @Nullable AbstractWidget orbit$settings;
	@Unique
	private @Nullable AbstractWidget orbit$telemetry;
	/** Telemetry Data's own width, given back before Minecraft lays the screen out again. */
	@Unique
	private int orbit$telemetryWidth;

	private OptionsScreenMixin(Component title) {
		super(title);
	}

	//? if >=1.21 {
	@Inject(method = "repositionElements", at = @At("HEAD"))
	private void orbit$restoreWidth(CallbackInfo ci) {
		if (orbit$telemetry != null) {
			orbit$telemetry.setWidth(orbit$telemetryWidth);
		}
	}

	@Inject(method = "repositionElements", at = @At("TAIL"))
	//?} else
	/*@Inject(method = "init", at = @At("TAIL"))*/
	private void orbit$addSettings(CallbackInfo ci) {
		if (orbit$settings == null || !children().contains(orbit$settings)) {
			orbit$settings = orbit$telemetry = null;
			String telemetry = Component.translatable("options.telemetry").getString();
			for (var child : children()) {
				if (child instanceof AbstractWidget widget && widget.getMessage().getString().equals(telemetry)) {
					orbit$telemetry = widget;
					orbit$telemetryWidth = widget.getWidth();
				}
			}
			if (orbit$telemetry == null) {
				return;
			}
			orbit$settings = addRenderableWidget(FlatButton.icon(0, 0, ORBIT$SQUARE, "orbit", Component.translatable("orbit_cosmetic.options.settings"),
				FlatButton.Style.SECONDARY, button -> Compat.setScreen(new OrbitSettingsScreen(this))).iconColor(Theme.RED));
		}
		int x = orbit$telemetry.getX() - ORBIT$SQUARE - ORBIT$GAP;
		if (x < 2) {
			// No room beside the buttons (a small window): Telemetry Data makes some.
			x = orbit$telemetry.getX();
			orbit$telemetry.setX(x + ORBIT$SQUARE + ORBIT$GAP);
			orbit$telemetry.setWidth(orbit$telemetryWidth - ORBIT$SQUARE - ORBIT$GAP);
		}
		orbit$settings.setX(x);
		orbit$settings.setY(orbit$telemetry.getY());
	}
}
