package dev.orbit.settings.impl;

/**
 * The Config button in Forge's and NeoForge's mod lists for mods with settings here, unless the mod gives its own.
 * (On Fabric, Mod Menu asks for them: {@link SettingsModMenu}.)
 */
public final class ModListButtons {
	private ModListButtons() {
	}

	/** A mod registered its settings. */
	public static void offer(String modId) {
		//? if forge || neoforge {
		/*net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		// Mods register while the loader builds them on several threads: the button is added on the main thread,
		// after the mod's own setup, so the mod's own button is seen first.
		if (minecraft != null) {
			minecraft.execute(() -> add(modId));
		} else {
			add(modId);
		}
		*///?}
	}

	//? if forge {
	/*private static void add(String modId) {
		net.minecraftforge.fml.ModList.get().getModContainerById(modId).ifPresent(container -> {
			if (container.getCustomExtension(net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory.class).isEmpty()) {
				container.registerExtensionPoint(net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory.class,
					() -> new net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> dev.orbit.settings.api.OrbitSettings.screen(modId, parent)));
			}
		});
	}
	*///?} else if neoforge {
	/*private static void add(String modId) {
		net.neoforged.fml.ModList.get().getModContainerById(modId).ifPresent(container -> {
			if (container.getCustomExtension(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class).isEmpty()) {
				container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
					(net.neoforged.neoforge.client.gui.IConfigScreenFactory) (mod, parent) -> dev.orbit.settings.api.OrbitSettings.screen(modId, parent));
			}
		});
	}
	*///?}
}
