package dev.orbit.cosmetic.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.net.OrbitCloud;
import dev.orbit.cosmetic.common.model.ModelLimits;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Local preferences, saved as {@code config/orbit_cosmetic.json}. */
public final class ClientConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public enum AttachMode {
		/** Follow the parts of the model actually being rendered (vanilla, or EMF/Fresh Animations). */
		ANIMATED_MODEL,
		/** Always follow a private vanilla player model, ignoring model replacement mods. */
		VANILLA
	}

	public boolean renderCosmetics = true;
	public boolean showOtherPlayers = true;
	public boolean showInFirstPerson = true;
	public boolean playAnimations = true;
	public boolean showNameplateIcons = true;
	/** In the tab list, players' heads are drawn over Orbit's and Essential's icons (which then only show where they stick out). */
	public boolean tabHeadsOverIcons = false;
	/** Show your own nameplate in third-person view. */
	public boolean showOwnNameplate = false;
	public boolean downloadFromServers = true;
	/** Share cosmetics and emotes with other Orbit players through Orbit Cloud (on every multiplayer server). */
	public boolean useBackend = true;
	/** The player's own CurseForge API key for the Content menu (empty: CurseForge through Orbit Cloud). */
	public String curseForgeKey = "";
	/** Whether the mods installed are shown to friends, party members and players joining a world one hosts. */
	public boolean shareModList = true;
	/** Friends see what the player does (the server they play on, a menu...) and the game they play it in. */
	public boolean shareActivity = true;
	/** Emojis: names typed (":sob:") become them, and chats show them. */
	public boolean emojis = true;
	/** What players write in the game's chat shows over their heads. */
	public boolean chatBubbles = false;
	public boolean waypointsInWorld = true;
	/** The world map: records where one goes, N opens it. Null: on, unless another map mod is installed. */
	public @org.jspecify.annotations.Nullable Boolean worldMap;
	public dev.orbit.cosmetic.common.map.MapStyle mapStyle = dev.orbit.cosmetic.common.map.MapStyle.ACCURATE;
	/** Under a roof the map shows the cave (the map screen's button switches it). */
	public boolean mapCaves = true;
	/** The maps go dark at night and in caves, where no light is. */
	public boolean mapLight = true;
	/** Where one has not been, the maps show what Distant Horizons knows (only with that mod). */
	public boolean mapFar = true;
	/** The world map shows entities, and which ones the maps show. */
	public boolean mapEntities = true;
	/** Entities farther away than this many blocks are not on the maps; the most is no limit. */
	public static final int MAP_ENTITY_RANGE_MOST = 256;
	public int mapEntityRange = 64;
	public boolean mapPlayers = true;
	public boolean mapMobs = true;
	public boolean mapItems = true;
	public boolean mapOthers = true;
	/** The map shows the waypoints (its button hides them). */
	public boolean mapWaypoints = true;
	/** The player's party sees their waypoints (each can be kept to oneself as well). */
	public boolean shareWaypoints = true;
	/** The party sees where this player is, and gets the parts of their map it does not have. */
	public boolean shareMap = true;
	/** Dying leaves a temporary waypoint there. */
	public boolean deathWaypoint = false;
	/** Compared mod lists as one list with who has each mod (or side by side, a column per player). */
	public boolean modCompareCombined = false;
	/** Cosmetics on players further away than this many blocks are not rendered. */
	public int renderDistance = 64;
	/** Animations of players further away than this many blocks are frozen. */
	public int animationDistance = 32;
	/** Performance limit: faces per player before further cosmetics on that player are skipped. */
	public int maxFacesPerPlayer = 8192;
	public int maxCacheMegabytes = 128;
	public AttachMode attachMode = AttachMode.ANIMATED_MODEL;
	/** Chained animations fade into each other instead of jumping (see AnimationPlayer#setSmoothing). */
	public boolean smoothAnimations = true;
	/** New screenshots show as a picture in the corner (with Edit, Favorite, Copy, Send) instead of a chat line. */
	public boolean screenshotNotifications = true;
	/** Recordings (the screenshot key held): frames a second, quality, and the picture's height at most. */
	public int recordFps = 60;
	public RecordQuality recordQuality = RecordQuality.HIGH;
	public RecordResolution recordResolution = RecordResolution.NATIVE;
	/** The game's sound is recorded. */
	public boolean recordSound = true;
	/** How loud the game is in recordings, 0 to 2. */
	public float recordGameVolume = 1;
	/** Microphones and programs recorded too. */
	public java.util.List<dev.orbit.cosmetic.common.audio.AudioSource> recordSources = new java.util.ArrayList<>();
	/** The game is always encoded in a world, and the last seconds of it can be saved. */
	public boolean instantReplay = false;
	public int replaySeconds = 60;
	/** Only the world is recorded: no HUD, hand or menus. */
	public boolean recordHideHud = false;
	/** A recording stops by itself after this many minutes (0: never). */
	public int recordMinutes = 10;
	/** Videos are encoded by the graphics card where it can. */
	public boolean recordGraphicsCard = true;
	/** A red dot and the time are shown while recording (not in the video). */
	public boolean recordIndicator = true;
	/** How loud videos play in Orbit, 0 to 1. */
	public float videoVolume = 0.8F;
	/** On-screen notifications (loading cosmetics, connections, bans, uploads). */
	public boolean showNotifications = true;
	/** Show the emotes other Orbit players play. */
	public boolean showOtherEmotes = true;
	/** The title and pause screens show your player, wearing your cosmetics and now and then playing an emote. */
	public boolean menuPlayer = true;
	/** "<friend> is online" notifications. */
	public boolean friendOnlineNotifications = true;
	/** Friends can see your statistics page (time played, screenshots, wardrobe); off removes it from Orbit Cloud. */
	public boolean shareStatistics = true;
	/** The newer version whose prompt the player turned off ("Don't show this again"); a later one asks again. */
	/** Orbit's screens on a grid; off shows Minecraft's own menu background. */
	public boolean gridBackground = true;
	/** Orbit's screens open and switch with a little movement, and their lists scroll smoothly. */
	public boolean menuAnimations = true;

	/** How the grid looks: moving where the lobby is (26.1 and later), still elsewhere. */
	public dev.orbit.settings.ui.GridStyle gridStyle = dev.orbit.cosmetic.client.lobby.Lobby.available() ? dev.orbit.settings.ui.GridStyle.MOVING : dev.orbit.settings.ui.GridStyle.STILL;

	/** When the main menu is the lobby: the world last left behind the player and their party. */
	public enum LobbyMode {
		NEVER,
		/** While in a party. */
		PARTY,
		ALWAYS
	}

	public LobbyMode lobby = LobbyMode.PARTY;
	/** The world left is saved for the lobby even while Minecraft's menu is used (so the lobby has it when turned on). */
	public boolean saveLobbyWorld = true;

	/** Minecraft's main menu shows a panorama taken where the player last left a world (instead of its own). */
	public boolean customPanorama = true;

	/** Minecraft's Key Binds screen shows a keyboard over its list. */
	public boolean keybindKeyboard = true;
	public dev.orbit.cosmetic.client.gui.keyboard.KeyboardLayout.Size keyboardSize = dev.orbit.cosmetic.client.gui.keyboard.KeyboardLayout.Size.FULL;
	/** Whether that keyboard is AZERTY, or null until chosen: then as the computer's own. */
	public @org.jspecify.annotations.Nullable Boolean keyboardAzerty;

	/** The title of the main menu (either menu). */
	public enum TitleStyle {
		MINECRAFT,
		ORBIT
	}

	public TitleStyle title = TitleStyle.MINECRAFT;
	/** Orbit's buttons drawn with Minecraft's button texture. */
	public boolean vanillaButtons = false;
	/** With Essential: its buttons are on the main and pause menus instead of Orbit's (the square switch toggles). */
	public boolean essentialMenu = false;
	/** With Essential: its own menu layout ("FULL", "MINIMAL"), given back when its buttons are shown again. */
	public String essentialLayout = "FULL";
	/**
	 * With Essential: which of the two mods came first in this game folder ("orbit" or "essential", empty until known).
	 * The one that came later gives way: its keys are unbound and its screenshot preview turned off, once.
	 */
	public String essentialFirst = "";
	/** The later mod's keys and screenshot preview were turned off (done once, so the player can set them again). */
	public boolean essentialSettled = false;

	/** Where links open: the player's own browser, the in-game one, or asked each time. */
	public enum LinkBrowser {
		SYSTEM,
		ASK,
		IN_GAME
	}

	/** How good recordings look: the encoder's quality level (lower is better, and larger). */
	public enum RecordQuality {
		LOW(32), MEDIUM(28), HIGH(24), VERY_HIGH(19);

		public final int level;

		RecordQuality(int level) {
			this.level = level;
		}
	}

	/** A recording's height at most (0: as the window is). */
	public enum RecordResolution {
		NATIVE(0), P1440(1440), P1080(1080), P720(720), P480(480);

		public final int height;

		RecordResolution(int height) {
			this.height = height;
		}
	}

	/** The in-game browser (with MCEF installed): where links open, where its address bar searches, its start page. */
	public LinkBrowser linkBrowser = LinkBrowser.SYSTEM;
	public dev.orbit.cosmetic.common.browser.SearchEngine searchEngine = dev.orbit.cosmetic.common.browser.SearchEngine.DUCKDUCKGO;
	/** How loud pages are, 0 to 1 (under Minecraft's master volume). */
	public float browserVolume = 1;
	public java.util.List<dev.orbit.cosmetic.common.browser.Bookmark> bookmarks = new java.util.ArrayList<>(java.util.List.of(
		new dev.orbit.cosmetic.common.browser.Bookmark("YouTube", "https://www.youtube.com/"),
		new dev.orbit.cosmetic.common.browser.Bookmark("Minecraft Wiki", "https://minecraft.wiki/"),
		new dev.orbit.cosmetic.common.browser.Bookmark("Modrinth", "https://modrinth.com/")));

	private transient Path file;

	public static ClientConfig load(Path file) {
		ClientConfig config = new ClientConfig();
		if (Files.exists(file)) {
			try {
				ClientConfig loaded = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), ClientConfig.class);
				if (loaded != null) {
					config = loaded;
				}
			} catch (IOException | JsonParseException e) {
				OrbitClient.LOGGER.warn("Could not read {}, using defaults", file, e);
			}
		}
		config.file = file;
		config.normalize();
		config.save();
		return config;
	}

	public void normalize() {
		renderDistance = clamp(renderDistance, 8, 512);
		animationDistance = clamp(animationDistance, 4, renderDistance);
		maxFacesPerPlayer = clamp(maxFacesPerPlayer, 100, ModelLimits.HARD.maxQuads() * 4);
		maxCacheMegabytes = clamp(maxCacheMegabytes, 8, 4096);
		recordFps = clamp(recordFps, 10, 144);
		recordMinutes = clamp(recordMinutes, 0, 120);
		replaySeconds = clamp(replaySeconds, 10, 120);
		recordGameVolume = Math.max(0, Math.min(2, recordGameVolume));
		recordSources = recordSources == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(recordSources);
		recordSources.removeIf(source -> source == null || source.kind == null || source.id == null || source.name == null);
		recordSources.forEach(source -> source.volume = Math.max(0, Math.min(2, source.volume)));
		videoVolume = Math.max(0, Math.min(1, videoVolume));
		browserVolume = Math.max(0, Math.min(1, browserVolume));
		linkBrowser = linkBrowser == null ? LinkBrowser.SYSTEM : linkBrowser;
		searchEngine = searchEngine == null ? dev.orbit.cosmetic.common.browser.SearchEngine.DUCKDUCKGO : searchEngine;
		bookmarks = bookmarks == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(bookmarks);
		bookmarks.removeIf(bookmark -> bookmark == null || bookmark.title == null || bookmark.url == null
			|| !dev.orbit.cosmetic.common.browser.WebAddress.isWeb(bookmark.url));
		if (recordQuality == null) {
			recordQuality = RecordQuality.HIGH;
		}
		if (recordResolution == null) {
			recordResolution = RecordResolution.NATIVE;
		}
		if (attachMode == null) {
			attachMode = AttachMode.ANIMATED_MODEL;
		}
	}

	/** Orbit Cloud may be used: the current terms were accepted (kept in gg.orbit.mod, for every instance). */
	public boolean hasAcceptedTerms() {
		return dev.orbit.cosmetic.client.OrbitData.settings().hasAcceptedTerms();
	}

	/** Orbit Cloud may be contacted at all: it is on, and its terms were accepted. */
	public boolean cloudAllowed() {
		return useBackend && hasAcceptedTerms();
	}

	public void save() {
		if (file == null) {
			return;
		}
		try {
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temp, GSON.toJson(this), StandardCharsets.UTF_8);
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Could not save {}", file, e);
		}
	}

	/** Limits for models this client loads, locally or from servers. */
	public ModelLimits modelLimits() {
		return ModelLimits.DEFAULT;
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}
}
