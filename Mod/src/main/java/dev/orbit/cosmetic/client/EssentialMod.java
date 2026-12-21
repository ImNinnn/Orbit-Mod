package dev.orbit.cosmetic.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Widgets;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Essential, the mod Orbit grew from, when it is installed beside it. Reached through reflection (Essential is not
 * needed to build or run Orbit): its settings, its keys, its part of the Multiplayer screen and its logo, read from
 * Essential's own files so that Orbit ships nothing of Essential's. Anything not found (another version of
 * Essential) is left alone.
 */
public final class EssentialMod {
	public static final boolean LOADED = OrbitPlatform.isModLoaded("essential") || OrbitPlatform.isModLoaded("essential-container");
	/** Essential's blue, for its logo. */
	public static final int BLUE = 0xFF1D6AFF;
	private static final Identifier LOGO = Identifier.fromNamespaceAndPath("essential", "textures/menu/logo.png");
	/** Essential's tabs on the Multiplayer screen, as its setting numbers them. */
	public static final int FAVORITES_TAB = 0;
	public static final int FRIENDS_TAB = 1;
	public static final int DISCOVER_TAB = 2;

	private static @Nullable Object config;
	private static boolean looked;
	private static @Nullable Boolean logo;

	private EssentialMod() {
	}

	/** Whether Essential is running here (installed, and its settings can be reached). */
	public static boolean available() {
		return config() != null;
	}

	private static @Nullable Object config() {
		if (!looked && LOADED) {
			looked = true;
			try {
				config = Class.forName("gg.essential.config.EssentialConfig").getField("INSTANCE").get(null);
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				OrbitClient.LOGGER.info("Essential's settings cannot be reached ({})", e.toString());
			}
		}
		return config;
	}

	/** One of Essential's settings, or null when it has no such setting. */
	private static @Nullable Object setting(String getter) {
		Object settings = config();
		if (settings == null) {
			return null;
		}
		try {
			return settings.getClass().getMethod(getter).invoke(settings);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** Changes one of Essential's settings (it saves them itself); false when it has no such setting. */
	private static boolean setting(String setter, Class<?> type, Object value) {
		Object settings = config();
		if (settings == null) {
			return false;
		}
		try {
			settings.getClass().getMethod(setter, type).invoke(settings, value);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			OrbitClient.LOGGER.info("Essential's setting {} could not be changed ({})", setter, e.toString());
			return false;
		}
	}

	// ---------------------------------------------------------------- its logo

	/**
	 * Draws Essential's logo (7 pixels square, from Essential's own files) at x, y in {@code color}; false when Essential
	 * has no such picture.
	 */
	public static boolean drawLogo(OrbitGraphics graphics, int x, int y, int color) {
		if (logo == null) {
			logo = LOADED && Minecraft.getInstance().getResourceManager().getResource(LOGO).isPresent();
		}
		if (!logo) {
			return false;
		}
		graphics.texture(LOGO, x, y, 0, 0, 7, 7, 7, 7, color);
		return true;
	}

	// ---------------------------------------------------------------- which came first

	/**
	 * At the first menu of a game: works out which of the two mods came first in this game folder, and has the later
	 * one give way, once (so the player can set things back): its keys are unbound and its screenshot preview turned
	 * off. Orbit's Discord status, which names both, takes the place of Essential's.
	 */
	public static void settle() {
		ClientConfig settings = OrbitClient.get().config();
		if (!available()) {
			if (settings.essentialFirst.isEmpty()) {
				// Orbit is here, Essential is not (yet).
				settings.essentialFirst = "orbit";
				settings.save();
			}
			return;
		}
		if (settings.essentialSettled) {
			return;
		}
		if (settings.essentialFirst.isEmpty()) {
			settings.essentialFirst = cameFirst();
		}
		settings.essentialSettled = true;
		Minecraft minecraft = Minecraft.getInstance();
		if (settings.essentialFirst.equals("orbit")) {
			unbind(essentialKeys());
			setting("setEssentialScreenshots", boolean.class, false);
		} else {
			List<KeyMapping> own = new ArrayList<>();
			for (KeyMapping mapping : minecraft.options.keyMappings) {
				if (mapping.getName().startsWith("key." + OrbitClient.MOD_ID + ".")) {
					own.add(mapping);
				}
			}
			unbind(own);
			settings.screenshotNotifications = false;
		}
		if (OrbitData.settings().discordPresence) {
			setting("setDiscordRichPresence", boolean.class, false);
		}
		settings.save();
		minecraft.options.save();
		OrbitClient.LOGGER.info("Essential is installed too; {} came first, so the other's keys and screenshot preview were turned off",
			settings.essentialFirst);
	}

	/**
	 * Which came first, for a game folder that already had both when Orbit first saw them: the one whose folder
	 * ("Orbit", "essential") was made first.
	 */
	private static String cameFirst() {
		Path game = Minecraft.getInstance().gameDirectory.toPath();
		FileTime orbit = made(game.resolve("Orbit"));
		FileTime essential = made(game.resolve("essential"));
		if (orbit == null || essential == null) {
			return orbit == null ? "essential" : "orbit";
		}
		return orbit.compareTo(essential) < 0 ? "orbit" : "essential";
	}

	private static @Nullable FileTime made(Path folder) {
		try {
			return Files.isDirectory(folder) ? Files.readAttributes(folder, BasicFileAttributes.class).creationTime() : null;
		} catch (java.io.IOException | RuntimeException e) {
			return null;
		}
	}

	/** Essential's keys (its own list of them). */
	private static List<KeyMapping> essentialKeys() {
		List<KeyMapping> keys = new ArrayList<>();
		try {
			Class<?> type = Class.forName("gg.essential.key.EssentialKeybinding");
			Field mapping = type.getField("keyBinding");
			for (Object bind : (List<?>) type.getField("ALL_BINDS").get(null)) {
				if (mapping.get(bind) instanceof KeyMapping key) {
					keys.add(key);
				}
			}
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			OrbitClient.LOGGER.info("Essential's keys cannot be reached ({})", e.toString());
		}
		return keys;
	}

	private static void unbind(List<KeyMapping> keys) {
		for (KeyMapping key : keys) {
			key.setKey(InputConstants.UNKNOWN);
		}
		KeyMapping.resetMapping();
	}

	// ---------------------------------------------------------------- the Multiplayer screen

	/** Essential's tab on the Multiplayer screen (its setting), or -1. */
	public static int multiplayerTab() {
		return setting("getCurrentMultiplayerTab") instanceof Integer tab ? tab : -1;
	}

	/** Sets the tab Essential shows when the Multiplayer screen is made next. */
	public static void multiplayerTab(int tab) {
		setting("setCurrentMultiplayerTab", int.class, tab);
	}

	/**
	 * Switches the Multiplayer screen to one of Essential's lists through Essential itself (which saves the setting and
	 * rebuilds the screen).
	 */
	public static void switchTab(Screen screen, int tab) {
		Object gui = multiplayer(screen);
		if (gui == null) {
			return;
		}
		try {
			gui.getClass().getMethod("switchTab", int.class).invoke(gui, tab);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (Not in this version of Essential: the setting alone is the next best thing.)
			multiplayerTab(tab);
		}
	}

	/** Essential's part of a Multiplayer screen (its tabs and lists), or null. */
	private static @Nullable Object multiplayer(Screen screen) {
		if (!available()) {
			return null;
		}
		try {
			return screen.getClass().getMethod("essential$getEssentialGui").invoke(screen);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** Hides Essential's tab buttons on a Multiplayer screen (Orbit's tabs lead to its lists); false without them. */
	public static boolean hideTabs(Screen screen) {
		Object gui = multiplayer(screen);
		if (gui == null) {
			return false;
		}
		boolean hidden = false;
		for (String name : new String[] {"favouritesTabButton", "friendsTabButton", "discoverTabButton"}) {
			try {
				Field field = gui.getClass().getDeclaredField(name);
				field.setAccessible(true);
				if (field.get(gui) instanceof AbstractWidget button) {
					Widgets.setVisible(button, false);
					button.active = false;
					hidden = true;
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				// (Not in this version of Essential.)
			}
		}
		return hidden;
	}

	/** The servers and worlds Essential friends are on (as Essential's Friends tab lists them), or none. */
	public static List<ServerData> friendsServers() {
		if (!available()) {
			return List.of();
		}
		try {
			Class<?> type = Class.forName("gg.essential.gui.multiplayer.EssentialMultiplayerGui");
			Object gui = type.getMethod("getInstance").invoke(null);
			if (gui == null) {
				return List.of();
			}
			Field field = type.getDeclaredField("essentialServerList");
			field.setAccessible(true);
			Object list = field.get(gui);
			if (list == null) {
				return List.of();
			}
			Method servers = list.getClass().getMethod("getFriendsServers");
			List<ServerData> found = new ArrayList<>();
			for (Object server : (Collection<?>) servers.invoke(list)) {
				if (server instanceof ServerData data) {
					found.add(data);
				}
			}
			return found;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			return List.of();
		}
	}
}
