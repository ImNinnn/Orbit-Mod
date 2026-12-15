package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/**
 * The tabs of a cosmetic's settings: Animations, Velocity (movement physics), Particles, Armor and Player (which of
 * the player's parts it hides, and the player's size), then Edit file.
 */
final class SettingsTabs {
	/** Space the tabs take at the top of the screen. */
	static final int HEIGHT = 26;
	/** Tab numbers screens pass to {@link #buttons}. */
	static final int ANIMATIONS = 0;
	static final int VELOCITY = 1;
	static final int PARTICLES = 2;
	static final int ARMOR = 3;
	static final int PLAYER = 4;
	private static final String[] KEYS = {"animations", "velocity", "particles", "armor", "player"};

	private SettingsTabs() {
	}

	/**
	 * The tab buttons, centred at the top; {@code selected} is the open one. Switching tabs keeps {@code parent} as
	 * where Done and Escape lead.
	 */
	static List<FlatButton> buttons(int screenWidth, int selected, Screen parent, LocalCosmetic cosmetic) {
		String[] keys = KEYS;
		List<BiFunction<Screen, LocalCosmetic, Screen>> screens = List.of(AnimationSettingsScreen::new, PhysicsScreen::new,
			(p, c) -> new ParticlesScreen(p, ParticleTarget.of(c), c, null), ArmorScreen::new, PlayerPartsScreen::new);
		int open = selected;
		int width = Math.min(86, (screenWidth - 20 - 136 - 4 * (keys.length - 1)) / keys.length);
		int left = (screenWidth - (width * keys.length + 4 * (keys.length - 1))) / 2;
		List<FlatButton> buttons = new ArrayList<>();
		for (int i = 0; i < keys.length; i++) {
			int tab = i;
			FlatButton button = new FlatButton(left + i * (width + 4), 4, width, 18, Component.translatable("orbit_cosmetic.tabs." + keys[i]), null,
				FlatButton.Style.GHOST, b -> {
					if (tab != open) {
						Compat.setScreen(screens.get(tab).apply(parent, cosmetic));
					}
				});
			button.setSelected(i == open);
			buttons.add(button);
		}
		// The settings file itself, in the config editor (everything above is saved in it).
		if (!cosmetic.isFeatured() && java.nio.file.Files.isRegularFile(cosmetic.settingsPath())) {
			FlatButton file = new FlatButton(screenWidth - 64, 4, 60, 18, Component.translatable("orbit_cosmetic.tabs.file"), null, FlatButton.Style.GHOST,
				b -> Compat.setScreen(ConfigFileScreen.forOrbitFile(Compat.screen(), cosmetic.displayName(), cosmetic.settingsPath(),
					() -> dev.orbit.cosmetic.client.OrbitClient.get().library().reloadSettingsNow(cosmetic))));
			file.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("orbit_cosmetic.tabs.file.tooltip")));
			buttons.add(file);
		}
		return buttons;
	}
}
