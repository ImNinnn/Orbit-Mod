package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;

/**
 * Essential's buttons or Orbit's on the main and pause menus, one set at a time. Both mods put a player, a wardrobe
 * and social buttons there: the square switch shows one or the other. Essential's are hidden with its own setting
 * (its menu layout set to Off, as in its settings), and the layout the player had is given back when they are shown
 * again. Essential is reached through reflection: without it (or when it changed), nothing of this shows.
 */
public final class EssentialMenu {
	private static final boolean LOADED = OrbitPlatform.isModLoaded("essential") || OrbitPlatform.isModLoaded("essential-container");
	/** Essential's settings object, and its menu layout's getter and setter; null until found (or when not found). */
	private static @Nullable Object config;
	private static @Nullable Method getLayout;
	private static @Nullable Method setLayout;
	private static @Nullable Class<?> layouts;
	private static boolean looked;
	/** Essential's layout was brought in line with Orbit's setting in this game. */
	private static boolean synced;

	private EssentialMenu() {
	}

	/** Whether the switch is offered: Essential is there, and its menu layout can be set. */
	public static boolean available() {
		return LOADED && find();
	}

	/** Whether Essential's buttons are shown (Orbit's hidden). */
	public static boolean showing() {
		return available() && OrbitClient.get().config().essentialMenu;
	}

	private static boolean find() {
		if (looked) {
			return setLayout != null;
		}
		looked = true;
		try {
			Class<?> type = Class.forName("gg.essential.config.EssentialConfig");
			layouts = Class.forName("gg.essential.config.EssentialConfig$EssentialMenuLayout");
			Object instance = type.getField("INSTANCE").get(null);
			Method get = type.getMethod("getEssentialMenuLayout");
			Method set = type.getMethod("setEssentialMenuLayout", layouts);
			config = instance;
			getLayout = get;
			setLayout = set;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			OrbitClient.LOGGER.info("Essential's menu layout cannot be reached, so its buttons and Orbit's both show ({})", e.toString());
		}
		return setLayout != null;
	}

	private static @Nullable String layout() {
		try {
			Object value = getLayout.invoke(config);
			return value == null ? null : ((Enum<?>) value).name();
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void layout(String name) {
		try {
			setLayout.invoke(config, Enum.valueOf((Class) layouts, name));
		} catch (ReflectiveOperationException | RuntimeException e) {
			OrbitClient.LOGGER.warn("Essential's menu layout could not be set to {}", name, e);
		}
	}

	/**
	 * Brings Essential's layout in line with whose buttons show: Off for Orbit's, the player's own for Essential's.
	 * Whether it changed (the menu is then made again, for Essential to see it).
	 */
	private static boolean apply() {
		ClientConfig settings = OrbitClient.get().config();
		String now = layout();
		if (now == null) {
			return false;
		}
		if (settings.essentialMenu) {
			if (now.equals("OFF")) {
				layout(settings.essentialLayout.equals("OFF") ? "FULL" : settings.essentialLayout);
				return true;
			}
			return false;
		}
		if (!now.equals("OFF")) {
			// Kept to give back.
			settings.essentialLayout = now;
			settings.save();
			layout("OFF");
			return true;
		}
		return false;
	}

	/** A main or pause menu opens: the first in this game sets Essential's layout to match (made again if it changed). */
	static void opened(Screen screen) {
		if (synced || !available()) {
			return;
		}
		synced = true;
		if (apply()) {
			net.minecraft.client.Minecraft.getInstance().execute(() -> {
				if (Compat.screen() == screen) {
					Compat.setScreen(screen);
				}
			});
		}
	}

	/** The switch: the other mod's buttons, at once. */
	static void toggle(Screen screen) {
		ClientConfig settings = OrbitClient.get().config();
		settings.essentialMenu = !settings.essentialMenu;
		settings.save();
		apply();
		// Made again: Essential builds its menu as a screen opens, and Orbit adds its buttons then.
		Compat.setScreen(screen);
	}
}
