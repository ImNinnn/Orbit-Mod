package dev.orbit.cosmetic.client;

import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.EditorScreen;
import dev.orbit.cosmetic.client.gui.OrbitMenuScreen;
import dev.orbit.cosmetic.client.gui.OrbitSettingsScreen;
import dev.orbit.cosmetic.client.gui.ScreenshotEditScreen;
import dev.orbit.cosmetic.client.gui.ScreenshotViewScreen;
import dev.orbit.cosmetic.client.gui.ScreenshotsScreen;
import dev.orbit.cosmetic.client.host.Hosting;
import dev.orbit.cosmetic.client.social.SocialScreen;
import dev.orbit.cosmetic.common.discord.DiscordPipe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Discord Rich Presence: what the player does (on a server, in singleplayer, hosting, in the menus), then the game
 * ("Minecraft Fabric 1.21.10"), under
 * the Discord application's name ("Orbit Mod - 1.0.0" when pointing at the icon), shown on their Discord profile
 * while the Discord app runs on this computer. Discord always titles it with the application's name: a name sent
 * from here is ignored. Talks to Discord's local
 * socket (named pipe on Windows) directly; nothing leaves the computer except through Discord. Turned off with
 * Discord status in the settings.
 */
public final class DiscordPresence {
	/** Orbit's Discord application. */
	static final String APP_ID = "1564248359328547007";
	private static final String IMAGE = "https://orbitcosmetics.dev/assets/img/icon-180.png";
	/**
	 * With Essential installed: the Discord application named "Orbit & Essential Mod", and
	 * its picture, Essential's logo then Orbit's.
	 */
	static final String ESSENTIAL_APP_ID = "1584392374027690047";
	private static final String ESSENTIAL_IMAGE = "https://orbitcosmetics.dev/assets/img/icon-essential.png?v=2";
	private static final long RETRY_MS = 15_000;

	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "Orbit Discord");
		thread.setDaemon(true);
		return thread;
	});
	private static final long STARTED = System.currentTimeMillis() / 1000;

	/** Only touched by the worker thread. */
	private static DiscordPipe pipe;
	private static volatile long nextAttempt;
	/** What was last sent (game thread), or null for nothing shown. */
	private static String shown;
	private static int ticks;

	private DiscordPresence() {
	}

	static void tick(Minecraft minecraft) {
		if (++ticks % 20 != 0) {
			return;
		}
		String state = OrbitData.settings().discordPresence ? state(minecraft) : null;
		if (Objects.equals(state, shown)) {
			// Unchanged; try again now and then while Discord is not there.
			if (state == null || System.currentTimeMillis() < nextAttempt) {
				return;
			}
		}
		shown = state;
		String details = (EssentialMod.LOADED ? "Orbit & Essential Mod - " : "Orbit Mod - ") + dev.orbit.cosmetic.client.platform.OrbitPlatform.version();
		String game = Component.translatable("orbit_cosmetic.discord.game", gameLine()).getString();
		WORKER.execute(() -> send(details, state, game));
	}

	private static int modCount = -1;

	/**
	 * The game with its mod count, "Fabric 26.3 - 80 mods" (the mods in the mods folder, which do not change while the
	 * game runs): Discord's second line ("Minecraft ...") and what friends see in Orbit.
	 */
	public static String gameLine() {
		if (modCount < 0) {
			modCount = OrbitPlatform.loadedMods().size();
		}
		return OrbitPlatform.gameName() + " - " + modCount + (modCount == 1 ? " mod" : " mods");
	}

	/** What the player does, as shown under the game. */
	private static String state(Minecraft minecraft) {
		String[] activity = activity(minecraft);
		return activity[1].isEmpty() ? Component.translatable("orbit_cosmetic.discord." + activity[0]).getString()
			: Component.translatable("orbit_cosmetic.discord." + activity[0], activity[1]).getString();
	}

	/**
	 * What the player does, as a key ("server", "menu"...) and its argument (a server's address, or that it is
	 * private: {@link ServerPrivacy}; else empty): shown on Discord, and to their friends in Orbit (under their name instead of "Online").
	 */
	public static String[] activity(Minecraft minecraft) {
		Screen screen = Compat.screen();
		if (screen instanceof SocialScreen || screen != null && screen.getClass().getPackageName().endsWith(".social")) {
			return new String[] {"chatting", ""};
		}
		if (screen instanceof OrbitMenuScreen || screen instanceof EditorScreen) {
			return new String[] {"cosmetics", ""};
		}
		if (screen instanceof OrbitSettingsScreen || screen != null && screen.getClass().getPackageName().equals("net.minecraft.client.gui.screens.options")) {
			return new String[] {"settings", ""};
		}
		if (screen instanceof ScreenshotsScreen || screen instanceof ScreenshotViewScreen || screen instanceof ScreenshotEditScreen) {
			return new String[] {"screenshots", ""};
		}
		if (screen != null && screen.getClass().getPackageName().endsWith(".client.hud")) {
			return new String[] {"hud", ""};
		}
		if (screen instanceof dev.orbit.cosmetic.client.gui.ContentScreen || screen instanceof dev.orbit.cosmetic.client.gui.ContentVersionsScreen
			|| screen instanceof dev.orbit.cosmetic.client.gui.ModCompareScreen) {
			return new String[] {"content", ""};
		}
		if (minecraft.level == null) {
			return new String[] {"menu", ""};
		}
		if (Hosting.isHosting()) {
			return new String[] {"hosting", ""};
		}
		if (minecraft.getSingleplayerServer() != null) {
			return new String[] {"singleplayer", ""};
		}
		ServerData server = minecraft.getCurrentServer();
		// (In the address's place: Orbit Cloud and friends with an older Orbit then say it right as well.)
		return new String[] {"server", server != null && ServerPrivacy.isPublic(server.ip) ? server.ip : "a private server"};
	}

	// ---------------------------------------------------------------- the worker thread

	private static void send(String details, String state, String game) {
		try {
			if (pipe == null) {
				if (state == null || System.currentTimeMillis() < nextAttempt) {
					return;
				}
				nextAttempt = System.currentTimeMillis() + RETRY_MS;
				pipe = DiscordPipe.open();
				if (pipe == null) {
					return;
				}
				pipe.handshake(EssentialMod.LOADED && !ESSENTIAL_APP_ID.isEmpty() ? ESSENTIAL_APP_ID : APP_ID);
			}
			JsonObject args = new JsonObject();
			args.addProperty("pid", ProcessHandle.current().pid());
			if (state != null) {
				JsonObject activity = new JsonObject();
				// What the player does, then the game it is in.
				activity.addProperty("details", state);
				activity.addProperty("state", game);
				JsonObject timestamps = new JsonObject();
				timestamps.addProperty("start", STARTED);
				activity.add("timestamps", timestamps);
				JsonObject assets = new JsonObject();
				assets.addProperty("large_image", EssentialMod.LOADED ? ESSENTIAL_IMAGE : IMAGE);
				assets.addProperty("large_text", details);
				activity.add("assets", assets);
				args.add("activity", activity);
			}
			JsonObject command = new JsonObject();
			command.addProperty("cmd", "SET_ACTIVITY");
			command.add("args", args);
			command.addProperty("nonce", UUID.randomUUID().toString());
			pipe.write(DiscordPipe.FRAME, command);
			pipe.read();
		} catch (IOException | RuntimeException e) {
			OrbitClient.LOGGER.debug("Discord status: {}", e.getMessage());
			close();
		}
	}

	private static void close() {
		if (pipe != null) {
			try {
				pipe.close();
			} catch (IOException ignored) {
				// gone already
			}
			pipe = null;
		}
	}
}
