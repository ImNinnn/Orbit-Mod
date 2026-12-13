package dev.orbit.cosmetic.client.gui;

import dev.orbit.settings.ui.SettingsScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Orbit's settings screen: the Orbit Settings API's screen with Orbit's settings (see {@link OrbitSettingsPages}). */
public final class OrbitSettingsScreen extends SettingsScreen {
	public OrbitSettingsScreen(@Nullable Screen parent) {
		super(OrbitSettingsPages.mod(), parent);
	}
}
