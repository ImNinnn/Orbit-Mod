package dev.orbit.settings.impl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** The few game calls the library makes that changed between Minecraft versions. */
public final class UiCompat {
	private UiCompat() {
	}

	public static @Nullable Screen screen() {
		//? if >=26.2 {
		return Minecraft.getInstance().gui.screen();
		//?} else
		/*return Minecraft.getInstance().screen;*/
	}

	public static void setScreen(@Nullable Screen screen) {
		//? if >=26.2 {
		Minecraft.getInstance().gui.setScreen(screen);
		//?} else
		/*Minecraft.getInstance().setScreen(screen);*/
	}
}
