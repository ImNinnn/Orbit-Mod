package dev.orbit.cosmetic.client;

import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.browser.Browser;
import dev.orbit.cosmetic.client.browser.Chromium;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.QuickMenuScreen;
import dev.orbit.cosmetic.client.gui.ScreenshotsScreen;
import dev.orbit.cosmetic.client.host.HostScreen;
import dev.orbit.cosmetic.client.library.EmoteLibrary;
import dev.orbit.cosmetic.common.library.OrbitState;
import dev.orbit.cosmetic.client.social.SocialScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Orbit's other keys (Controls, under Orbit): the browser (right Alt), Host (H), Social (J), Screenshots (I), chat peek (Z: the whole chat
 * while held), waypoints (N, and U and Y to place one where the crosshair points), and, not bound until the player binds them, the quick menu, showing or hiding every cosmetic, and
 * one key per emote wheel slot. The wardrobe (B), emote wheel (R) and zoom (C) keys are registered with the rest
 * of Orbit.
 */
public final class OrbitKeys {
	/** The in-game browser, where there is one for this Minecraft version. */
	private static @Nullable KeyMapping browser;
	private static KeyMapping host;
	private static KeyMapping social;
	private static KeyMapping screenshots;
	private static KeyMapping chatPeek;
	private static KeyMapping quickMenu;
	private static KeyMapping toggleCosmetics;
	private static KeyMapping hud;
	private static KeyMapping hudProfile;
	private static KeyMapping waypoints;
	private static KeyMapping newWaypoint;
	private static KeyMapping placeWaypoint;
	private static KeyMapping placeTemporaryWaypoint;
	/** The media component's play/pause, next and previous (unset: keyboards' own media keys already work). */
	private static KeyMapping mediaPlayPause;
	private static KeyMapping mediaNext;
	private static KeyMapping mediaPrevious;
	private static final KeyMapping[] EMOTE_SLOTS = new KeyMapping[OrbitState.WHEEL_SLOTS];

	private OrbitKeys() {
	}

	static void register() {
		if (Chromium.SUPPORTED) {
			browser = key("browser", InputConstants.KEY_RALT);
		}
		host = key("host", InputConstants.KEY_H);
		social = key("social", InputConstants.KEY_J);
		screenshots = key("screenshots", InputConstants.KEY_I);
		chatPeek = key("chat_peek", InputConstants.KEY_Z);
		quickMenu = key("quick_menu", InputConstants.UNKNOWN.getValue());
		toggleCosmetics = key("toggle_cosmetics", InputConstants.UNKNOWN.getValue());
		hud = key("hud", InputConstants.UNKNOWN.getValue());
		hudProfile = key("hud_profile", InputConstants.UNKNOWN.getValue());
		waypoints = key("waypoints", InputConstants.KEY_N);
		newWaypoint = key("new_waypoint", InputConstants.UNKNOWN.getValue());
		placeWaypoint = key("place_waypoint", InputConstants.KEY_U);
		placeTemporaryWaypoint = key("place_temporary_waypoint", InputConstants.KEY_Y);
		mediaPlayPause = key("media_play_pause", InputConstants.UNKNOWN.getValue());
		mediaNext = key("media_next", InputConstants.UNKNOWN.getValue());
		mediaPrevious = key("media_previous", InputConstants.UNKNOWN.getValue());
		for (int slot = 0; slot < EMOTE_SLOTS.length; slot++) {
			EMOTE_SLOTS[slot] = OrbitPlatform.key("emote_slot_" + (slot + 1), InputConstants.UNKNOWN.getValue());
		}
	}

	private static KeyMapping key(String name, int key) {
		return OrbitPlatform.key(name, key);
	}

	/** Opens the world map (the waypoints while the map is off). */
	public static KeyMapping waypointsKey() {
		return waypoints;
	}

	public static @Nullable KeyMapping browserKey() {
		return browser;
	}

	public static KeyMapping quickMenuKey() {
		return quickMenu;
	}

	/** The chat peek key is held in the game (not while a screen is open). */
	public static boolean peekingChat() {
		return chatPeek != null && chatPeek.isDown() && Compat.screen() == null;
	}

	static void tick(Minecraft minecraft) {
		OrbitClient orbit = OrbitClient.get();
		boolean free = Compat.screen() == null;
		while (mediaPlayPause.consumeClick()) {
			dev.orbit.cosmetic.client.media.SystemMedia.control(dev.orbit.cosmetic.client.media.SystemMedia.Action.PLAY_PAUSE);
		}
		while (mediaNext.consumeClick()) {
			dev.orbit.cosmetic.client.media.SystemMedia.control(dev.orbit.cosmetic.client.media.SystemMedia.Action.NEXT);
		}
		while (mediaPrevious.consumeClick()) {
			dev.orbit.cosmetic.client.media.SystemMedia.control(dev.orbit.cosmetic.client.media.SystemMedia.Action.PREVIOUS);
		}
		while (browser != null && browser.consumeClick()) {
			if (free) {
				Browser.open(null);
			}
		}
		while (host.consumeClick()) {
			if (free) {
				HostScreen.open(null);
			}
		}
		while (social.consumeClick()) {
			// With Shift: the newest social popup's button, without freeing the mouse.
			boolean shift = Compat.keyDown(InputConstants.KEY_LSHIFT) || Compat.keyDown(InputConstants.KEY_RSHIFT);
			if (shift && dev.orbit.cosmetic.client.social.SocialPopups.pressNewest()) {
				continue;
			}
			if (free) {
				Compat.setScreen(new SocialScreen(null));
			}
		}
		while (hud.consumeClick()) {
			if (free) {
				dev.orbit.cosmetic.client.hud.HudEditorScreen.open(null);
			}
		}
		while (hudProfile.consumeClick()) {
			if (free) {
				var profile = dev.orbit.cosmetic.client.hud.HudLayout.next();
				dev.orbit.cosmetic.client.hud.HudLayout.switchTo(profile);
				Notifications.info(net.minecraft.network.chat.Component.translatable("orbit_cosmetic.notify.hud_profile", profile.name),
					net.minecraft.network.chat.Component.empty());
			}
		}
		while (waypoints.consumeClick()) {
			if (free && minecraft.player != null) {
				Compat.setScreen(dev.orbit.cosmetic.client.map.WorldMap.enabled() ? new dev.orbit.cosmetic.client.map.WorldMapScreen(null)
					: new dev.orbit.cosmetic.client.waypoint.WaypointsScreen(null));
			}
		}
		while (newWaypoint.consumeClick()) {
			if (free && minecraft.player != null) {
				Compat.setScreen(new dev.orbit.cosmetic.client.waypoint.WaypointEditScreen(null, dev.orbit.cosmetic.client.waypoint.Waypoints.create(), true));
			}
		}
		while (placeWaypoint.consumeClick()) {
			if (free) {
				dev.orbit.cosmetic.client.waypoint.Waypoints.place(false);
			}
		}
		while (placeTemporaryWaypoint.consumeClick()) {
			if (free) {
				dev.orbit.cosmetic.client.waypoint.Waypoints.place(true);
			}
		}
		while (screenshots.consumeClick()) {
			if (free) {
				Compat.setScreen(new ScreenshotsScreen(null));
			}
		}
		while (quickMenu.consumeClick()) {
			if (free && minecraft.player != null) {
				// Like the emote wheel: open while the key is held.
				Compat.setScreen(new QuickMenuScreen());
			}
		}
		while (toggleCosmetics.consumeClick()) {
			orbit.config().renderCosmetics = !orbit.config().renderCosmetics;
			orbit.config().save();
			Notifications.info(Component.translatable(orbit.config().renderCosmetics ? "orbit_cosmetic.notify.cosmetics_shown" : "orbit_cosmetic.notify.cosmetics_hidden"),
				Component.empty());
		}
		for (int slot = 0; slot < EMOTE_SLOTS.length; slot++) {
			while (EMOTE_SLOTS[slot].consumeClick()) {
				EmoteLibrary.LocalEmote emote = orbit.emotes().slot(orbit.emotes().selectedWheel(), slot);
				if (free && emote != null && minecraft.player != null) {
					orbit.emoteController().play(emote);
				}
			}
		}
	}
}
