package dev.orbit.cosmetic.client.gui.ui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.settings.ui.OrbitPanelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** One of Orbit's own screens: the settings library's panel screen, with Orbit at hand. */
public abstract class OrbitScreen extends OrbitPanelScreen {
	protected OrbitScreen(Component title, @Nullable Screen parent) {
		super(title, parent);
	}

	protected static OrbitClient orbit() {
		return OrbitClient.get();
	}
}
