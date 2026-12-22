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

	/** A mod's version as its loader knows it, or null when no such mod is there. */
	public static @Nullable String modVersion(String modId) {
		//? if forge {
		/*return net.minecraftforge.fml.ModList.get().getModContainerById(modId).map(mod -> mod.getModInfo().getVersion().toString()).orElse(null);
		*///?} else if neoforge {
		/*return net.neoforged.fml.ModList.get().getModContainerById(modId).map(mod -> mod.getModInfo().getVersion().toString()).orElse(null);
		*///?} else {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(modId).map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse(null);
		//?}
	}
}
