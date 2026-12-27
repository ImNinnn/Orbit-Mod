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

	/**
	 * The settings before the player changes them: what the reset buttons put back. Made fresh when asked, as some
	 * depend on the game (the grid style on whether the lobby can show).
	 */
	private static ClientConfig defaults() {
		return new ClientConfig();
	}

	private static dev.orbit.cosmetic.client.OrbitData.Settings dataDefaults() {
		return new dev.orbit.cosmetic.client.OrbitData.Settings();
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
				// What only some builds have, first.
				dev.orbit.cosmetic.client.Extras.settings(page);
				page.action("tutorial", () -> Component.translatable("orbit_cosmetic.settings.tutorial.open"), () -> Compat.setScreen(new TutorialScreen(page.screen())));
				page.action("hud", () -> Component.translatable("orbit_cosmetic.settings.hud.open"),
					() -> dev.orbit.cosmetic.client.hud.HudEditorScreen.open(page.screen()));
				page.action("quick_menu", () -> Component.translatable("orbit_cosmetic.settings.quick_menu.open"), () -> Compat.setScreen(new QuickMenuEditScreen(page.screen())));
				page.toggle("render", () -> config.renderCosmetics, v -> config.renderCosmetics = v).resetsTo(defaults().renderCosmetics);
				page.toggle("others", () -> config.showOtherPlayers, v -> config.showOtherPlayers = v).resetsTo(defaults().showOtherPlayers);
				page.toggle("first_person", () -> config.showInFirstPerson, v -> config.showInFirstPerson = v).resetsTo(defaults().showInFirstPerson);
				page.toggle("animations", () -> config.playAnimations, v -> config.playAnimations = v).resetsTo(defaults().playAnimations);
				page.toggle("smooth_animations", () -> config.smoothAnimations, v -> config.smoothAnimations = v).resetsTo(defaults().smoothAnimations);
				page.toggle("notifications", () -> config.showNotifications, v -> config.showNotifications = v).resetsTo(defaults().showNotifications);
			page.toggle("screenshot_notifications", () -> config.screenshotNotifications, v -> config.screenshotNotifications = v).resetsTo(defaults().screenshotNotifications);
			page.toggle("friend_online", () -> config.friendOnlineNotifications, v -> config.friendOnlineNotifications = v).resetsTo(defaults().friendOnlineNotifications);
			page.toggle("discord", () -> dev.orbit.cosmetic.client.OrbitData.settings().discordPresence, v -> {
				dev.orbit.cosmetic.client.OrbitData.settings().discordPresence = v;
				dev.orbit.cosmetic.client.OrbitData.settings().save();
			}).resetsTo(dataDefaults().discordPresence);
			if (dev.orbit.cosmetic.client.browser.Chromium.SUPPORTED) {
				page.choice("link_browser", ClientConfig.LinkBrowser.values(), () -> config.linkBrowser, v -> config.linkBrowser = v).resetsTo(defaults().linkBrowser);
				page.choice("search_engine", dev.orbit.cosmetic.common.browser.SearchEngine.values(), () -> config.searchEngine, v -> config.searchEngine = v)
					.resetsTo(defaults().searchEngine);
			}
			// While on a server: whether Discord and friends may see it (any server's is also on Minecraft's Edit Server screen).
			var server = net.minecraft.client.Minecraft.getInstance().getCurrentServer();
			if (server != null && dev.orbit.cosmetic.client.ServerPrivacy.matters()) {
				page.choice("server_privacy", dev.orbit.cosmetic.client.ServerPrivacy.Choice.values(), () -> dev.orbit.cosmetic.client.ServerPrivacy.choice(server.ip),
					v -> dev.orbit.cosmetic.client.ServerPrivacy.choose(server.ip, v)).resetsTo(dev.orbit.cosmetic.client.ServerPrivacy.Choice.AUTOMATIC);
			}
			})
			.category("appearance", page -> {
				ClientConfig config = config();
				page.toggle("emojis", () -> config.emojis, v -> config.emojis = v).resetsTo(defaults().emojis);
				page.toggle("chat_bubbles", () -> config.chatBubbles, v -> config.chatBubbles = v).resetsTo(defaults().chatBubbles);
				page.toggle("world_map", dev.orbit.cosmetic.client.map.WorldMap::enabled, v -> config.worldMap = v).resetsTo(!dev.orbit.cosmetic.client.map.WorldMap.otherMapMod());
				page.choice("map_style", dev.orbit.cosmetic.common.map.MapStyle.values(), () -> config.mapStyle, v -> config.mapStyle = v).resetsTo(defaults().mapStyle);
				page.toggle("map_light", () -> config.mapLight, v -> config.mapLight = v).resetsTo(defaults().mapLight);
				if (dev.orbit.cosmetic.client.map.FarMap.LOADED) {
					page.toggle("map_far", () -> config.mapFar, v -> config.mapFar = v).resetsTo(defaults().mapFar);
				}
				page.slider("map_entity_range", 16, dev.orbit.cosmetic.client.config.ClientConfig.MAP_ENTITY_RANGE_MOST, 8, () -> config.mapEntityRange, v -> config.mapEntityRange = (int) Math.round(v),
					v -> dev.orbit.cosmetic.client.map.WorldMapScreen.range((int) Math.round(v)).getString()).resetsTo((double) defaults().mapEntityRange);
				page.toggle("map_players", () -> config.mapPlayers, v -> config.mapPlayers = v).resetsTo(defaults().mapPlayers);
				page.toggle("map_mobs", () -> config.mapMobs, v -> config.mapMobs = v).resetsTo(defaults().mapMobs);
				page.toggle("map_items", () -> config.mapItems, v -> config.mapItems = v).resetsTo(defaults().mapItems);
				page.toggle("map_others", () -> config.mapOthers, v -> config.mapOthers = v).resetsTo(defaults().mapOthers);
				page.toggle("waypoints_in_world", () -> config.waypointsInWorld, v -> config.waypointsInWorld = v).resetsTo(defaults().waypointsInWorld);
				page.toggle("death_waypoint", () -> config.deathWaypoint, v -> config.deathWaypoint = v).resetsTo(defaults().deathWaypoint);
				page.toggle("menu_player", () -> config.menuPlayer, v -> config.menuPlayer = v).resetsTo(defaults().menuPlayer);
				page.toggle("custom_panorama", () -> config.customPanorama, v -> config.customPanorama = v).resetsTo(defaults().customPanorama);
				page.toggle("keybind_keyboard", () -> config.keybindKeyboard, v -> config.keybindKeyboard = v).resetsTo(defaults().keybindKeyboard);
				page.toggle("grid_background", () -> config.gridBackground, v -> config.gridBackground = v).resetsTo(defaults().gridBackground);
				page.toggle("menu_animations", () -> config.menuAnimations, v -> config.menuAnimations = v).resetsTo(defaults().menuAnimations);
				if (dev.orbit.cosmetic.client.lobby.Lobby.available()) {
					page.choice("lobby", ClientConfig.LobbyMode.values(), () -> config.lobby, v -> config.lobby = v).resetsTo(defaults().lobby);
					page.toggle("save_lobby_world", () -> config.saveLobbyWorld, v -> config.saveLobbyWorld = v).resetsTo(defaults().saveLobbyWorld);
				}
				page.choice("menu_title", ClientConfig.TitleStyle.values(), () -> config.title, v -> config.title = v).resetsTo(defaults().title);
				page.choice("grid_style", dev.orbit.settings.ui.GridStyle.values(), () -> config.gridStyle, v -> config.gridStyle = v).resetsTo(defaults().gridStyle);
				page.toggle("vanilla_buttons", () -> config.vanillaButtons, v -> config.vanillaButtons = v).resetsTo(defaults().vanillaButtons);
				page.toggle("icons", () -> config.showNameplateIcons, v -> config.showNameplateIcons = v).resetsTo(defaults().showNameplateIcons);
				page.toggle("tab_heads_over_icons", () -> config.tabHeadsOverIcons, v -> config.tabHeadsOverIcons = v).resetsTo(defaults().tabHeadsOverIcons);
				page.toggle("own_nameplate", () -> config.showOwnNameplate, v -> config.showOwnNameplate = v).resetsTo(defaults().showOwnNameplate);
				page.choice("attach", ClientConfig.AttachMode.values(), () -> config.attachMode, v -> config.attachMode = v).resetsTo(defaults().attachMode);
			})
			.category("emotes", page -> {
				ClientConfig config = config();
				page.toggle("other_emotes", () -> config.showOtherEmotes, v -> config.showOtherEmotes = v).resetsTo(defaults().showOtherEmotes);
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
				}, v -> config.recordFps = rates[(int) v], v -> rates[(int) v] + " FPS").resetsTo(java.util.Arrays.binarySearch(rates, defaults().recordFps));
				page.choice("record_quality", ClientConfig.RecordQuality.values(), () -> config.recordQuality, v -> config.recordQuality = v).resetsTo(defaults().recordQuality);
				page.choice("record_resolution", ClientConfig.RecordResolution.values(), () -> config.recordResolution, v -> config.recordResolution = v).resetsTo(defaults().recordResolution);
				page.toggle("record_sound", () -> config.recordSound, v -> config.recordSound = v).resetsTo(defaults().recordSound);
				page.action("record_sources", () -> Component.translatable("orbit_cosmetic.settings.record_sources.open", config.recordSources.size()),
					() -> Compat.setScreen(new SoundSourcesScreen(page.screen())));
				page.toggle("record_hide_hud", () -> config.recordHideHud, v -> config.recordHideHud = v).resetsTo(defaults().recordHideHud);
				page.toggle("record_indicator", () -> config.recordIndicator, v -> config.recordIndicator = v).resetsTo(defaults().recordIndicator);
				page.heading(Component.translatable("orbit_cosmetic.settings.replay.how", net.minecraft.client.Minecraft.getInstance().options.keyScreenshot.getTranslatedKeyMessage()));
				page.toggle("instant_replay", () -> config.instantReplay, v -> {
					if (v) {
						// Asks for ffmpeg first when there is none.
						dev.orbit.cosmetic.client.video.VideoTools.need(() -> {
						});
					}
					config.instantReplay = v;
			}).resetsTo(defaults().instantReplay);
			page.slider("replay_seconds", 10, 120, 5, () -> config.replaySeconds, v -> config.replaySeconds = (int) v, v -> dev.orbit.cosmetic.common.video.VideoInfo.clock((long) v * 1000)).resetsTo(defaults().replaySeconds);
			page.slider("record_minutes", 0, 60, 1, () -> config.recordMinutes, v -> config.recordMinutes = (int) v,
				v -> v < 1 ? Component.translatable("orbit_cosmetic.settings.record_minutes.none").getString() : (int) v + " min").resetsTo(defaults().recordMinutes);
			page.toggle("record_graphics_card", () -> config.recordGraphicsCard, v -> config.recordGraphicsCard = v).resetsTo(defaults().recordGraphicsCard);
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
				page.toggle("backend", () -> config.useBackend, v -> config.useBackend = v).resetsTo(defaults().useBackend);
				page.toggle("downloads", () -> config.downloadFromServers, v -> config.downloadFromServers = v).resetsTo(defaults().downloadFromServers);
				page.toggle("share_statistics", () -> config.shareStatistics, v -> {
					config.shareStatistics = v;
					OrbitClient.get().social().shareStats();
			}).resetsTo(defaults().shareStatistics);
			page.toggle("share_activity", () -> config.shareActivity, v -> {
				config.shareActivity = v;
				OrbitClient.get().social().activitySettingChanged();
			}).resetsTo(defaults().shareActivity);
			// Content: the mod list friends, your party and players joining your world see, and CurseForge.
			page.toggle("share_mod_list", () -> config.shareModList, v -> {
				config.shareModList = v;
				dev.orbit.cosmetic.client.content.ModLists.share();
			}).resetsTo(defaults().shareModList);
			page.toggle("share_map", () -> config.shareMap, v -> config.shareMap = v).resetsTo(defaults().shareMap);
			page.toggle("share_waypoints", () -> config.shareWaypoints, v -> config.shareWaypoints = v).resetsTo(defaults().shareWaypoints);
			page.action("curseforge_key", () -> Component.translatable(config.curseForgeKey.isBlank() ? "orbit_cosmetic.settings.curseforge_key.cloud"
				: "orbit_cosmetic.settings.curseforge_key.own"), () -> Compat.setScreen(new CurseForgeKeyScreen(page.screen())));
			// Orbit Cloud is connected from launch (friends, messages); servers only add sharing what you wear.
			page.heading(Component.translatable(OrbitClient.get().social().isLoaded() ? "orbit_cosmetic.settings.cloud.connected" : "orbit_cosmetic.settings.cloud.idle"));
			})
			.category("performance", page -> {
				ClientConfig config = config();
				page.slider("render_distance", 8, 256, 8, () -> config.renderDistance, v -> config.renderDistance = (int) v, v -> (int) v + " blocks").resetsTo(defaults().renderDistance);
				page.slider("animation_distance", 4, 256, 4, () -> config.animationDistance, v -> config.animationDistance = (int) v, v -> (int) v + " blocks").resetsTo(defaults().animationDistance);
				page.slider("max_faces", 500, ModelLimits.HARD.maxQuads(), 500, () -> config.maxFacesPerPlayer, v -> config.maxFacesPerPlayer = (int) v, v -> String.valueOf((int) v)).resetsTo(defaults().maxFacesPerPlayer);
			})
			.category("advanced", page -> {
				ClientConfig config = config();
				// How much the cache takes, worked out in the background.
				measureCache();
				page.slider("cache_size", 16, 1024, 16, () -> config.maxCacheMegabytes, v -> config.maxCacheMegabytes = (int) v, v -> (int) v + " MiB").resetsTo(defaults().maxCacheMegabytes);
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
			}).resetsTo(dataDefaults().autoServerParty);
			// Hidden at the very bottom, as promised.
			page.heading(Component.translatable("orbit_cosmetic.settings.just_for_fun"));
			page.toggle("joke_coins", () -> dev.orbit.cosmetic.client.OrbitData.settings().jokeCoins, v -> {
				dev.orbit.cosmetic.client.OrbitData.settings().jokeCoins = v;
				dev.orbit.cosmetic.client.OrbitData.settings().save();
			}).resetsTo(dataDefaults().jokeCoins);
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
