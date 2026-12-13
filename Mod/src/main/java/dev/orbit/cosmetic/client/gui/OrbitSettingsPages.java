package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.model.ModelLimits;
import dev.orbit.settings.api.ModSettings;
import dev.orbit.settings.api.OrbitSettings;
import dev.orbit.settings.api.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/**
 * Orbit's own settings, described through the Orbit Settings API (the library draws them, as it does other mods'):
 * one category per sidebar entry, each filled every time it is shown.
 */
public final class OrbitSettingsPages {
	/** How much the cache takes, in bytes (negative while not known). */
	private static volatile long cacheBytes = -1;

	private OrbitSettingsPages() {
	}

	private static ClientConfig config() {
		return OrbitClient.get().config();
	}

	/** Orbit's settings, registered once (first in the list of mods). */
	public static ModSettings mod() {
		ModSettings mod = OrbitSettings.mod(OrbitClient.MOD_ID);
		if (mod.categories().isEmpty()) {
			register(mod);
		}
		return mod;
	}

	private static void register(ModSettings mod) {
		mod.name(Component.literal("Orbit"))
			.style(Style.ORBIT)
			.translations("orbit_cosmetic.settings")
			// Orbit's Discord server, source code and website, from the top right corner (Minecraft asks before opening a link).
			.link("discord", Component.translatable("orbit_cosmetic.settings.link.discord"), "https://discord.gg/FSBPvc9zqY")
			.link("github", Component.translatable("orbit_cosmetic.settings.link.github"), "https://github.com/ImNinnn/Orbit-Mod")
			.link("web", Component.translatable("orbit_cosmetic.settings.link.web"), "https://orbitcosmetics.dev/")
			.footer(() -> Component.translatable("orbit_cosmetic.settings.version", OrbitPlatform.version()))
			.onSave(() -> {
				config().normalize();
				config().save();
			})
			.category("general", page -> {
				ClientConfig config = config();
				if (dev.orbit.cosmetic.client.Updates.available() != null) {
					// A newer Orbit is out: first, where it is seen.
					page.action("update_now", () -> Component.translatable("orbit_cosmetic.settings.update_now.button", dev.orbit.cosmetic.client.Updates.available()),
						() -> Compat.setScreen(new UpdatePromptScreen(page.screen())));
				}
				page.action("setup", () -> Component.translatable("orbit_cosmetic.settings.setup.open"), () -> Compat.setScreen(new SetupScreen(page.screen())));
				page.action("tutorial", () -> Component.translatable("orbit_cosmetic.settings.tutorial.open"), () -> Compat.setScreen(new TutorialScreen(page.screen())));
				page.action("hud", () -> Component.translatable("orbit_cosmetic.settings.hud.open"),
					() -> dev.orbit.cosmetic.client.hud.HudEditorScreen.open(page.screen()));
				page.action("quick_menu", () -> Component.translatable("orbit_cosmetic.settings.quick_menu.open"), () -> Compat.setScreen(new QuickMenuEditScreen(page.screen())));
				page.toggle("render", () -> config.renderCosmetics, v -> config.renderCosmetics = v);
				page.toggle("others", () -> config.showOtherPlayers, v -> config.showOtherPlayers = v);
				page.toggle("first_person", () -> config.showInFirstPerson, v -> config.showInFirstPerson = v);
				page.toggle("animations", () -> config.playAnimations, v -> config.playAnimations = v);
				page.toggle("smooth_animations", () -> config.smoothAnimations, v -> config.smoothAnimations = v);
				page.toggle("notifications", () -> config.showNotifications, v -> config.showNotifications = v);
				page.toggle("updates", () -> dev.orbit.cosmetic.client.OrbitData.settings().checkUpdates, v -> {
					dev.orbit.cosmetic.client.OrbitData.settings().checkUpdates = v;
					dev.orbit.cosmetic.client.OrbitData.settings().save();
			});
			page.toggle("screenshot_notifications", () -> config.screenshotNotifications, v -> config.screenshotNotifications = v);
			page.toggle("friend_online", () -> config.friendOnlineNotifications, v -> config.friendOnlineNotifications = v);
			page.toggle("discord", () -> dev.orbit.cosmetic.client.OrbitData.settings().discordPresence, v -> {
				dev.orbit.cosmetic.client.OrbitData.settings().discordPresence = v;
				dev.orbit.cosmetic.client.OrbitData.settings().save();
			});
			})
			.category("appearance", page -> {
				ClientConfig config = config();
				page.toggle("emojis", () -> config.emojis, v -> config.emojis = v);
				page.toggle("chat_bubbles", () -> config.chatBubbles, v -> config.chatBubbles = v);
				page.toggle("waypoints_in_world", () -> config.waypointsInWorld, v -> config.waypointsInWorld = v);
				page.toggle("menu_player", () -> config.menuPlayer, v -> config.menuPlayer = v);
				page.toggle("custom_panorama", () -> config.customPanorama, v -> config.customPanorama = v);
				page.toggle("grid_background", () -> config.gridBackground, v -> config.gridBackground = v);
				page.toggle("menu_animations", () -> config.menuAnimations, v -> config.menuAnimations = v);
				if (dev.orbit.cosmetic.client.lobby.Lobby.available()) {
					page.choice("lobby", ClientConfig.LobbyMode.values(), () -> config.lobby, v -> config.lobby = v);
					page.toggle("save_lobby_world", () -> config.saveLobbyWorld, v -> config.saveLobbyWorld = v);
				}
				page.choice("menu_title", ClientConfig.TitleStyle.values(), () -> config.title, v -> config.title = v);
				page.choice("grid_style", dev.orbit.settings.ui.GridStyle.values(), () -> config.gridStyle, v -> config.gridStyle = v);
				page.toggle("vanilla_buttons", () -> config.vanillaButtons, v -> config.vanillaButtons = v);
				page.toggle("icons", () -> config.showNameplateIcons, v -> config.showNameplateIcons = v);
				page.toggle("own_nameplate", () -> config.showOwnNameplate, v -> config.showOwnNameplate = v);
				page.choice("attach", ClientConfig.AttachMode.values(), () -> config.attachMode, v -> config.attachMode = v);
			})
			.category("emotes", page -> {
				ClientConfig config = config();
				page.toggle("other_emotes", () -> config.showOtherEmotes, v -> config.showOtherEmotes = v);
				page.action("emote_wheels", () -> Component.translatable("orbit_cosmetic.settings.emote_wheels.open"),
					() -> Compat.setScreen(OrbitMenuScreen.emotes(page.screen())));
				page.heading(Component.translatable("orbit_cosmetic.settings.emote_key", OrbitClient.get().emoteWheelKey().getTranslatedKeyMessage()));
			})
			.category("recording", page -> {
				ClientConfig config = config();
				page.heading(Component.translatable("orbit_cosmetic.settings.record.how", net.minecraft.client.Minecraft.getInstance().options.keyScreenshot.getTranslatedKeyMessage()));
				int[] rates = {15, 24, 30, 48, 60, 90, 120};
				page.slider("record_fps", 0, rates.length - 1, 1, () -> {
					int nearest = 0;
					for (int i = 0; i < rates.length; i++) {
						nearest = Math.abs(rates[i] - config.recordFps) < Math.abs(rates[nearest] - config.recordFps) ? i : nearest;
					}
					return nearest;
				}, v -> config.recordFps = rates[(int) v], v -> rates[(int) v] + " FPS");
				page.choice("record_quality", ClientConfig.RecordQuality.values(), () -> config.recordQuality, v -> config.recordQuality = v);
				page.choice("record_resolution", ClientConfig.RecordResolution.values(), () -> config.recordResolution, v -> config.recordResolution = v);
				page.toggle("record_sound", () -> config.recordSound, v -> config.recordSound = v);
				page.action("record_sources", () -> Component.translatable("orbit_cosmetic.settings.record_sources.open", config.recordSources.size()),
					() -> Compat.setScreen(new SoundSourcesScreen(page.screen())));
				page.toggle("record_hide_hud", () -> config.recordHideHud, v -> config.recordHideHud = v);
				page.toggle("record_indicator", () -> config.recordIndicator, v -> config.recordIndicator = v);
				page.heading(Component.translatable("orbit_cosmetic.settings.replay.how", net.minecraft.client.Minecraft.getInstance().options.keyScreenshot.getTranslatedKeyMessage()));
				page.toggle("instant_replay", () -> config.instantReplay, v -> {
					if (v) {
						// Asks for ffmpeg first when there is none.
						dev.orbit.cosmetic.client.video.VideoTools.need(() -> {
						});
					}
					config.instantReplay = v;
			});
			page.slider("replay_seconds", 10, 120, 5, () -> config.replaySeconds, v -> config.replaySeconds = (int) v, v -> dev.orbit.cosmetic.common.video.VideoInfo.clock((long) v * 1000));
			page.slider("record_minutes", 0, 60, 1, () -> config.recordMinutes, v -> config.recordMinutes = (int) v,
				v -> v < 1 ? Component.translatable("orbit_cosmetic.settings.record_minutes.none").getString() : (int) v + " min");
			page.toggle("record_graphics_card", () -> config.recordGraphicsCard, v -> config.recordGraphicsCard = v);
			page.action("record_folder", () -> Component.translatable("orbit_cosmetic.settings.folder.open"), () -> {
				dev.orbit.cosmetic.client.video.Recorder.folder().toFile().mkdirs();
				Compat.openPath(dev.orbit.cosmetic.client.video.Recorder.folder());
			});
			page.action("ffmpeg", () -> {
				double downloading = dev.orbit.cosmetic.client.video.VideoTools.downloading();
				var ffmpeg = dev.orbit.cosmetic.client.video.VideoTools.ffmpeg();
				return downloading >= 0 ? Component.literal((int) (downloading * 100) + " %")
					: Component.translatable("orbit_cosmetic.settings.ffmpeg." + (ffmpeg == null ? "get" : ffmpeg.isOwn() ? "remove" : "installed"));
			}, () -> {
				var ffmpeg = dev.orbit.cosmetic.client.video.VideoTools.ffmpeg();
				if (ffmpeg == null) {
					dev.orbit.cosmetic.client.video.VideoTools.need(() -> {
					});
				} else if (ffmpeg.isOwn() && !dev.orbit.cosmetic.client.video.Recorder.get().usesFfmpeg()) {
					dev.orbit.cosmetic.client.video.VideoTools.removeOwn();
				}
			});
			})
			.category("cloud", page -> {
				ClientConfig config = config();
				page.toggle("backend", () -> config.useBackend, v -> config.useBackend = v);
				page.toggle("downloads", () -> config.downloadFromServers, v -> config.downloadFromServers = v);
				page.toggle("share_statistics", () -> config.shareStatistics, v -> {
					config.shareStatistics = v;
					OrbitClient.get().social().shareStats();
			});
			page.toggle("share_activity", () -> config.shareActivity, v -> {
				config.shareActivity = v;
				OrbitClient.get().social().activitySettingChanged();
			});
			// Content: the mod list friends, your party and players joining your world see, and CurseForge.
			page.toggle("share_mod_list", () -> config.shareModList, v -> {
				config.shareModList = v;
				dev.orbit.cosmetic.client.content.ModLists.share();
			});
			page.action("curseforge_key", () -> Component.translatable(config.curseForgeKey.isBlank() ? "orbit_cosmetic.settings.curseforge_key.cloud"
				: "orbit_cosmetic.settings.curseforge_key.own"), () -> Compat.setScreen(new CurseForgeKeyScreen(page.screen())));
			// Orbit Cloud is connected from launch (friends, messages); servers only add sharing what you wear.
			page.heading(Component.translatable(OrbitClient.get().social().isLoaded() ? "orbit_cosmetic.settings.cloud.connected" : "orbit_cosmetic.settings.cloud.idle"));
			})
			.category("performance", page -> {
				ClientConfig config = config();
				page.slider("render_distance", 8, 256, 8, () -> config.renderDistance, v -> config.renderDistance = (int) v, v -> (int) v + " blocks");
				page.slider("animation_distance", 4, 256, 4, () -> config.animationDistance, v -> config.animationDistance = (int) v, v -> (int) v + " blocks");
				page.slider("max_faces", 500, ModelLimits.HARD.maxQuads(), 500, () -> config.maxFacesPerPlayer, v -> config.maxFacesPerPlayer = (int) v, v -> String.valueOf((int) v));
			})
			.category("advanced", page -> {
				ClientConfig config = config();
				// How much the cache takes, worked out in the background.
				measureCache();
				page.slider("cache_size", 16, 1024, 16, () -> config.maxCacheMegabytes, v -> config.maxCacheMegabytes = (int) v, v -> (int) v + " MiB");
				page.action("clear_cache", () -> cacheBytes < 0 ? Component.translatable("orbit_cosmetic.settings.clear_cache.button")
					: Component.translatable("orbit_cosmetic.settings.cache_usage", cacheBytes / 1024), OrbitSettingsPages::clearCache);
				page.action("folder", () -> Component.translatable("orbit_cosmetic.settings.folder.open"), () -> Compat.openPath(OrbitClient.get().paths().root()));
				// Risky: party commands sent without a click (servers may take it for a macro).
				page.heading(Component.translatable("orbit_cosmetic.settings.risky").withStyle(net.minecraft.ChatFormatting.RED));
				page.toggle("auto_server_party", () -> dev.orbit.cosmetic.client.OrbitData.settings().autoServerParty, v -> {
					if (!v) {
						dev.orbit.cosmetic.client.OrbitData.settings().autoServerParty = false;
						dev.orbit.cosmetic.client.OrbitData.settings().save();
						return;
					}
					Compat.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(yes -> {
						if (yes) {
							dev.orbit.cosmetic.client.OrbitData.settings().autoServerParty = true;
							dev.orbit.cosmetic.client.OrbitData.settings().save();
						}
						Compat.setScreen(page.screen());
					}, Component.translatable("orbit_cosmetic.settings.auto_server_party.confirm.title").withStyle(net.minecraft.ChatFormatting.RED),
						Component.translatable("orbit_cosmetic.settings.auto_server_party.confirm.text")));
			});
			// Hidden at the very bottom, as promised.
			page.heading(Component.translatable("orbit_cosmetic.settings.just_for_fun"));
			page.toggle("joke_coins", () -> dev.orbit.cosmetic.client.OrbitData.settings().jokeCoins, v -> {
				dev.orbit.cosmetic.client.OrbitData.settings().jokeCoins = v;
				dev.orbit.cosmetic.client.OrbitData.settings().save();
			});
			});
	}

	private static void measureCache() {
		Util.ioPool().execute(() -> cacheBytes = OrbitClient.get().cache().sizeBytes());
	}

	private static void clearCache() {
		cacheBytes = -1;
		Util.ioPool().execute(() -> {
			int removed = OrbitClient.get().cache().clear();
			net.minecraft.client.Minecraft.getInstance().execute(() -> {
				cacheBytes = 0;
				dev.orbit.cosmetic.client.Notifications.info(Component.translatable("orbit_cosmetic.settings.cache_cleared", removed), null);
			});
		});
	}
}
