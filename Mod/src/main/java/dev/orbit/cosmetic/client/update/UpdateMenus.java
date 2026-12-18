package dev.orbit.cosmetic.client.update;

import dev.orbit.cosmetic.client.Extras;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.settings.api.Page;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The self-updater in the game's menus (the "orbit_cosmetic:extra" entrypoint of the build from orbitcosmetics.dev):
 * the prompt on the title screen, the arrow next to Settings, the Update row and the update check switch in the
 * settings.
 */
public final class UpdateMenus implements Extras.Extra {
	@Override
	public void start() {
		UpdatePromptScreen.register();
	}

	@Override
	public @Nullable Component button() {
		String version = Updates.available();
		return version == null ? null : Component.translatable("orbit_cosmetic.update.button", version);
	}

	@Override
	public void open(@Nullable Screen parent) {
		Compat.setScreen(new UpdatePromptScreen(parent));
	}

	@Override
	public void settings(Page page) {
		if (Updates.available() != null) {
			// A newer Orbit is out: first, where it is seen.
			page.action("update_now", () -> Component.translatable("orbit_cosmetic.settings.update_now.button", Updates.available()),
				() -> Compat.setScreen(new UpdatePromptScreen(page.screen())));
		}
		page.toggle("updates", () -> UpdateSettings.read().check, v -> {
			UpdateSettings settings = UpdateSettings.read();
			settings.check = v;
			settings.save();
		}).resetsTo(true);
	}

	@Override
	public void released() {
		Updates.checkNow();
	}
}
