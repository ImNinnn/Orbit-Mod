package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.client.input.OrbitClick;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.common.model.ModelLimits;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** Orbit's settings, by category: each setting is a row with its name, what it does, and its control. */
public final class OrbitSettingsScreen extends OrbitScreen {
	private static final int HEADER = 22;
	private static final int ROW_GAP = 4;

	enum Category {
		GENERAL,
		APPEARANCE,
		EMOTES,
		RECORDING,
		CLOUD,
		PERFORMANCE,
		ADVANCED;

		Component label() {
			return Component.translatable("orbit_cosmetic.settings.category." + name().toLowerCase(Locale.ROOT));
		}
	}

	/** One setting. Rows draw themselves and handle their own clicks. */
	private abstract static class Row {
		final Component title;
		final @Nullable Component description;

		Row(Component title, @Nullable Component description) {
			this.title = title;
			this.description = description;
		}

		int height(OrbitSettingsScreen screen, int width) {
			int lines = description == null ? 0 : Math.min(3, screen.font.split(description, width - controlWidth() - 24).size());
			return Math.max(24, 12 + 10 + lines * 9);
		}

		int controlWidth() {
			return 30;
		}

		void draw(OrbitSettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			Theme.panel(graphics, x, y, width, height, Theme.PANEL);
			graphics.text(screen.font, title.copy().withStyle(ChatFormatting.BOLD), x + 8, y + 7, Theme.TEXT, false);
			if (description != null) {
				int lineY = y + 18;
				for (FormattedCharSequence line : screen.font.split(description, width - controlWidth() - 24)) {
					if (lineY > y + height - 9) {
						break;
					}
					graphics.text(screen.font, line, x + 8, lineY, Theme.MUTED, false);
					lineY += 9;
				}
			}
		}

		void click(OrbitSettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
		}

		void drag(double mouseX, int x, int width) {
		}
	}

	/** A section heading inside a category. */
	private static final class Heading extends Row {
		Heading(Component title) {
			super(title, null);
		}

		@Override
		int height(OrbitSettingsScreen screen, int width) {
			return 16;
		}

		@Override
		void draw(OrbitSettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			Theme.separator(graphics, screen.font, x, y + 9, width, title);
		}
	}

	private static final class Toggle extends Row {
		private final BooleanSupplier value;
		private final Consumer<Boolean> setter;

		Toggle(String key, BooleanSupplier value, Consumer<Boolean> setter) {
			super(Component.translatable("orbit_cosmetic.settings." + key), Component.translatable("orbit_cosmetic.settings." + key + ".tooltip"));
			this.value = value;
			this.setter = setter;
		}

		@Override
		void draw(OrbitSettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			boolean on = value.getAsBoolean();
			int sx = x + width - 30;
			int sy = y + (height - 10) / 2;
			Theme.toggleSwitch(graphics, sx, sy, on);
		}

		@Override
		void click(OrbitSettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			setter.accept(!value.getAsBoolean());
			save();
		}
	}

	private static final class Slider extends Row {
		private final double min;
		private final double max;
		private final double step;
		private final DoubleSupplier value;
		private final DoubleConsumer setter;
		private final DoubleFunction<String> format;

		Slider(String key, double min, double max, double step, DoubleSupplier value, DoubleConsumer setter, DoubleFunction<String> format) {
			super(Component.translatable("orbit_cosmetic.settings." + key), Component.translatable("orbit_cosmetic.settings." + key + ".tooltip"));
			this.min = min;
			this.max = max;
			this.step = step;
			this.value = value;
			this.setter = setter;
			this.format = format;
		}

		@Override
		int controlWidth() {
			return 96;
		}

		@Override
		void draw(OrbitSettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			int sx = x + width - 96;
			int sy = y + height / 2 + 2;
			double fraction = (value.getAsDouble() - min) / (max - min);
			graphics.fill(sx, sy, sx + 86, sy + 2, Theme.PANEL_2);
			graphics.fill(sx, sy, sx + (int) (86 * fraction), sy + 2, Theme.BLUE);
			int knob = sx + (int) (86 * fraction);
			graphics.fill(knob - 2, sy - 3, knob + 3, sy + 5, Theme.TEXT);
			String text = format.apply(value.getAsDouble());
			graphics.text(screen.font, text, sx + 86 - screen.font.width(text), sy - 13, Theme.MUTED, false);
		}

		@Override
		void click(OrbitSettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			drag(mouseX, x, width);
		}

		@Override
		void drag(double mouseX, int x, int width) {
			int sx = x + width - 96;
			double fraction = Clamp.clamp((mouseX - sx) / 86.0, 0, 1);
			double raw = min + fraction * (max - min);
			setter.accept(Clamp.clamp(Math.round(raw / step) * step, min, max));
			save();
		}
	}

	/** A row with a button on the right. */
	private static final class Action extends Row {
		private final Supplier<Component> label;
		private final Runnable action;

		Action(String key, Supplier<Component> label, Runnable action) {
			super(Component.translatable("orbit_cosmetic.settings." + key), Component.translatable("orbit_cosmetic.settings." + key + ".tooltip"));
			this.label = label;
			this.action = action;
		}

		@Override
		int controlWidth() {
			return 90;
		}

		@Override
		void draw(OrbitSettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			int bx = x + width - 90;
			int by = y + (height - 16) / 2;
			boolean hovered = Theme.inside(mouseX, mouseY, bx, by, 82, 16);
			graphics.fill(bx, by, bx + 82, by + 16, hovered ? Theme.PANEL_HOVER : Theme.PANEL_2);
			graphics.outline(bx, by, 82, 16, Theme.BORDER);
			graphics.centeredText(screen.font, Theme.clip(screen.font, label.get(), 76), bx + 41, by + 4, Theme.TEXT);
		}

		@Override
		void click(OrbitSettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			if (Theme.inside(mouseX, mouseY, x + width - 90, y + (height - 16) / 2, 82, 16)) {
				action.run();
			}
		}
	}

	/** A choice between named values, cycled by clicking. */
	private static final class Choice<E extends Enum<E>> extends Row {
		private final E[] values;
		private final Supplier<E> value;
		private final Consumer<E> setter;
		private final String key;

		Choice(String key, E[] values, Supplier<E> value, Consumer<E> setter) {
			super(Component.translatable("orbit_cosmetic.settings." + key), Component.translatable("orbit_cosmetic.settings." + key + ".tooltip"));
			this.key = key;
			this.values = values;
			this.value = value;
			this.setter = setter;
		}

		@Override
		int controlWidth() {
			return 90;
		}

		@Override
		void draw(OrbitSettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			int bx = x + width - 90;
			int by = y + (height - 16) / 2;
			graphics.fill(bx, by, bx + 82, by + 16, Theme.PANEL_2);
			graphics.outline(bx, by, 82, 16, Theme.BORDER);
			Component label = Component.translatable("orbit_cosmetic.settings." + key + "." + value.get().name().toLowerCase(Locale.ROOT));
			graphics.text(screen.font, Theme.clip(screen.font, label, 64), bx + 5, by + 4, Theme.TEXT, false);
			Theme.icon(graphics, "chevron_down", bx + 70, by + 4, Theme.MUTED);
		}

		@Override
		void click(OrbitSettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			setter.accept(values[(value.get().ordinal() + 1) % values.length]);
			save();
		}
	}

	private static Category category = Category.GENERAL;
	private final List<Row> rows = new ArrayList<>();
	private double scroll;

	/** The list glides as it scrolls. */
	private final dev.orbit.cosmetic.client.gui.ui.SmoothScroll smooth = smoothScroll(() -> scroll, v -> scroll = v);
	/** The entries fade in one after another, as the screen opens and each time another category shows. */
	private final dev.orbit.cosmetic.client.gui.ui.Reveal reveal = new dev.orbit.cosmetic.client.gui.ui.Reveal();
	private int contentHeight;
	private @Nullable Row dragging;
	private long cacheBytes = -1;

	private int panelX;
	private int panelY;
	private int panelW;
	private int panelH;
	private int sideW;
	private int contentX;
	private int contentY;
	private int contentW;
	private int contentH;

	public OrbitSettingsScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.settings.title"), parent);
	}

	private static ClientConfig config() {
		return OrbitClient.get().config();
	}

	private static void save() {
		config().normalize();
		config().save();
	}

	@Override
	protected void init() {
		panelW = Math.min(width - 40, 520);
		panelH = Math.min(height - 16, 320);
		panelX = Math.max(30, (width - panelW) / 2);
		panelW = Math.min(panelW, width - panelX - 8);
		panelY = (height - panelH) / 2;
		sideW = Clamp.clamp(panelW / 4, 96, 130);
		contentX = panelX + sideW + 8;
		contentY = panelY + HEADER + 6;
		contentW = panelW - sideW - 20;
		contentH = panelH - HEADER - 12;
		backButton(panelX - 22, panelY);
		// Orbit's website, source code and Discord server, in the top right corner (Minecraft asks before opening a link).
		String[][] links = {{"discord", "https://discord.gg/FSBPvc9zqY"}, {"github", "https://github.com/ImNinnn/Orbit-Mod"}, {"web", "https://orbitcosmetics.dev/"}};
		for (int i = 0; i < links.length; i++) {
			String[] link = links[i];
			Component label = Component.translatable("orbit_cosmetic.settings.link." + link[0]);
			FlatButton button = addRenderableWidget(FlatButton.icon(panelX + panelW - 22 - i * 20, panelY + 3, 16, link[0], label, FlatButton.Style.GHOST,
				//? if >=1.20.2 {
				b -> net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(this, java.net.URI.create(link[1]), true)));
				//?} else {
				/*b -> net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(link[1], this, true)));
				*///?}
			button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(label));
		}
		int y = panelY + HEADER + 4;
		for (Category entry : Category.values()) {
			addRenderableWidget(new FlatButton(panelX + 4, y, sideW - 8, 16, entry.label(), null, FlatButton.Style.GHOST, b -> {
				if (category != entry) {
					reveal.restart();
				}
				category = entry;
				scroll = 0;
				rebuildWidgets();
			}).alignLeft()).setSelected(entry == category);
			y += 17;
		}
		buildRows();
		Util.ioPool().execute(() -> {
			long size = OrbitClient.get().cache().sizeBytes();
			minecraft.execute(() -> cacheBytes = size);
		});
	}

	private void buildRows() {
		rows.clear();
		ClientConfig config = config();
		switch (category) {
			case GENERAL -> {
				if (dev.orbit.cosmetic.client.Updates.available() != null) {
					// A newer Orbit is out: first, where it is seen.
					rows.add(new Action("update_now", () -> Component.translatable("orbit_cosmetic.settings.update_now.button", dev.orbit.cosmetic.client.Updates.available()),
						() -> Compat.setScreen(new UpdatePromptScreen(this))));
				}
				rows.add(new Action("setup", () -> Component.translatable("orbit_cosmetic.settings.setup.open"), () -> Compat.setScreen(new SetupScreen(this))));
				rows.add(new Action("tutorial", () -> Component.translatable("orbit_cosmetic.settings.tutorial.open"), () -> Compat.setScreen(new TutorialScreen(this))));
				rows.add(new Action("hud", () -> Component.translatable("orbit_cosmetic.settings.hud.open"),
					() -> dev.orbit.cosmetic.client.hud.HudEditorScreen.open(this)));
				rows.add(new Action("quick_menu", () -> Component.translatable("orbit_cosmetic.settings.quick_menu.open"), () -> Compat.setScreen(new QuickMenuEditScreen(this))));
				rows.add(new Toggle("render", () -> config.renderCosmetics, v -> config.renderCosmetics = v));
				rows.add(new Toggle("others", () -> config.showOtherPlayers, v -> config.showOtherPlayers = v));
				rows.add(new Toggle("first_person", () -> config.showInFirstPerson, v -> config.showInFirstPerson = v));
				rows.add(new Toggle("animations", () -> config.playAnimations, v -> config.playAnimations = v));
				rows.add(new Toggle("smooth_animations", () -> config.smoothAnimations, v -> config.smoothAnimations = v));
				rows.add(new Toggle("notifications", () -> config.showNotifications, v -> config.showNotifications = v));
				rows.add(new Toggle("updates", () -> dev.orbit.cosmetic.client.OrbitData.settings().checkUpdates, v -> {
					dev.orbit.cosmetic.client.OrbitData.settings().checkUpdates = v;
					dev.orbit.cosmetic.client.OrbitData.settings().save();
				}));
				rows.add(new Toggle("screenshot_notifications", () -> config.screenshotNotifications, v -> config.screenshotNotifications = v));
				rows.add(new Toggle("friend_online", () -> config.friendOnlineNotifications, v -> config.friendOnlineNotifications = v));
				rows.add(new Toggle("discord", () -> dev.orbit.cosmetic.client.OrbitData.settings().discordPresence, v -> {
					dev.orbit.cosmetic.client.OrbitData.settings().discordPresence = v;
					dev.orbit.cosmetic.client.OrbitData.settings().save();
				}));
			}
			case APPEARANCE -> {
				rows.add(new Toggle("emojis", () -> config.emojis, v -> config.emojis = v));
				rows.add(new Toggle("chat_bubbles", () -> config.chatBubbles, v -> config.chatBubbles = v));
				rows.add(new Toggle("waypoints_in_world", () -> config.waypointsInWorld, v -> config.waypointsInWorld = v));
				rows.add(new Toggle("menu_player", () -> config.menuPlayer, v -> config.menuPlayer = v));
				rows.add(new Toggle("custom_panorama", () -> config.customPanorama, v -> config.customPanorama = v));
				rows.add(new Toggle("grid_background", () -> config.gridBackground, v -> config.gridBackground = v));
				rows.add(new Toggle("menu_animations", () -> config.menuAnimations, v -> config.menuAnimations = v));
				if (dev.orbit.cosmetic.client.lobby.Lobby.available()) {
					rows.add(new Choice<>("lobby", ClientConfig.LobbyMode.values(), () -> config.lobby, v -> config.lobby = v));
					rows.add(new Toggle("save_lobby_world", () -> config.saveLobbyWorld, v -> config.saveLobbyWorld = v));
				}
				rows.add(new Choice<>("menu_title", ClientConfig.TitleStyle.values(), () -> config.title, v -> config.title = v));
				rows.add(new Choice<>("grid_style", ClientConfig.GridStyle.values(), () -> config.gridStyle, v -> config.gridStyle = v));
				rows.add(new Toggle("vanilla_buttons", () -> config.vanillaButtons, v -> config.vanillaButtons = v));
				rows.add(new Toggle("icons", () -> config.showNameplateIcons, v -> config.showNameplateIcons = v));
				rows.add(new Toggle("own_nameplate", () -> config.showOwnNameplate, v -> config.showOwnNameplate = v));
				rows.add(new Choice<>("attach", ClientConfig.AttachMode.values(), () -> config.attachMode, v -> config.attachMode = v));
			}
			case EMOTES -> {
				rows.add(new Toggle("other_emotes", () -> config.showOtherEmotes, v -> config.showOtherEmotes = v));
				rows.add(new Action("emote_wheels", () -> Component.translatable("orbit_cosmetic.settings.emote_wheels.open"),
					() -> Compat.setScreen(OrbitMenuScreen.emotes(this))));
				rows.add(new Heading(Component.translatable("orbit_cosmetic.settings.emote_key", OrbitClient.get().emoteWheelKey().getTranslatedKeyMessage())));
			}
			case RECORDING -> {
				rows.add(new Heading(Component.translatable("orbit_cosmetic.settings.record.how", net.minecraft.client.Minecraft.getInstance().options.keyScreenshot.getTranslatedKeyMessage())));
				int[] rates = {15, 24, 30, 48, 60, 90, 120};
				rows.add(new Slider("record_fps", 0, rates.length - 1, 1, () -> {
					int nearest = 0;
					for (int i = 0; i < rates.length; i++) {
						nearest = Math.abs(rates[i] - config.recordFps) < Math.abs(rates[nearest] - config.recordFps) ? i : nearest;
					}
					return nearest;
				}, v -> config.recordFps = rates[(int) v], v -> rates[(int) v] + " FPS"));
				rows.add(new Choice<>("record_quality", ClientConfig.RecordQuality.values(), () -> config.recordQuality, v -> config.recordQuality = v));
				rows.add(new Choice<>("record_resolution", ClientConfig.RecordResolution.values(), () -> config.recordResolution, v -> config.recordResolution = v));
				rows.add(new Toggle("record_sound", () -> config.recordSound, v -> config.recordSound = v));
				rows.add(new Action("record_sources", () -> Component.translatable("orbit_cosmetic.settings.record_sources.open", config.recordSources.size()),
					() -> Compat.setScreen(new SoundSourcesScreen(this))));
				rows.add(new Toggle("record_hide_hud", () -> config.recordHideHud, v -> config.recordHideHud = v));
				rows.add(new Toggle("record_indicator", () -> config.recordIndicator, v -> config.recordIndicator = v));
				rows.add(new Heading(Component.translatable("orbit_cosmetic.settings.replay.how", net.minecraft.client.Minecraft.getInstance().options.keyScreenshot.getTranslatedKeyMessage())));
				rows.add(new Toggle("instant_replay", () -> config.instantReplay, v -> {
					if (v) {
						// Asks for ffmpeg first when there is none.
						dev.orbit.cosmetic.client.video.VideoTools.need(() -> {
						});
					}
					config.instantReplay = v;
				}));
				rows.add(new Slider("replay_seconds", 10, 120, 5, () -> config.replaySeconds, v -> config.replaySeconds = (int) v, v -> dev.orbit.cosmetic.common.video.VideoInfo.clock((long) v * 1000)));
				rows.add(new Slider("record_minutes", 0, 60, 1, () -> config.recordMinutes, v -> config.recordMinutes = (int) v,
					v -> v < 1 ? Component.translatable("orbit_cosmetic.settings.record_minutes.none").getString() : (int) v + " min"));
				rows.add(new Toggle("record_graphics_card", () -> config.recordGraphicsCard, v -> config.recordGraphicsCard = v));
				rows.add(new Action("record_folder", () -> Component.translatable("orbit_cosmetic.settings.folder.open"), () -> {
					dev.orbit.cosmetic.client.video.Recorder.folder().toFile().mkdirs();
					Compat.openPath(dev.orbit.cosmetic.client.video.Recorder.folder());
				}));
				rows.add(new Action("ffmpeg", () -> {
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
				}));
			}
			case CLOUD -> {
				rows.add(new Toggle("backend", () -> config.useBackend, v -> config.useBackend = v));
				rows.add(new Toggle("downloads", () -> config.downloadFromServers, v -> config.downloadFromServers = v));
				rows.add(new Toggle("share_statistics", () -> config.shareStatistics, v -> {
					config.shareStatistics = v;
					OrbitClient.get().social().shareStats();
				}));
				rows.add(new Toggle("share_activity", () -> config.shareActivity, v -> {
					config.shareActivity = v;
					OrbitClient.get().social().activitySettingChanged();
				}));
				// Content: the mod list friends, your party and players joining your world see, and CurseForge.
				rows.add(new Toggle("share_mod_list", () -> config.shareModList, v -> {
					config.shareModList = v;
					dev.orbit.cosmetic.client.content.ModLists.share();
				}));
				rows.add(new Action("curseforge_key", () -> Component.translatable(config.curseForgeKey.isBlank() ? "orbit_cosmetic.settings.curseforge_key.cloud"
					: "orbit_cosmetic.settings.curseforge_key.own"), () -> Compat.setScreen(new CurseForgeKeyScreen(this))));
				// Orbit Cloud is connected from launch (friends, messages); servers only add sharing what you wear.
				rows.add(new Heading(Component.translatable(OrbitClient.get().social().isLoaded() ? "orbit_cosmetic.settings.cloud.connected" : "orbit_cosmetic.settings.cloud.idle")));
			}
			case PERFORMANCE -> {
				rows.add(new Slider("render_distance", 8, 256, 8, () -> config.renderDistance, v -> config.renderDistance = (int) v, v -> (int) v + " blocks"));
				rows.add(new Slider("animation_distance", 4, 256, 4, () -> config.animationDistance, v -> config.animationDistance = (int) v, v -> (int) v + " blocks"));
				rows.add(new Slider("max_faces", 500, ModelLimits.HARD.maxQuads(), 500, () -> config.maxFacesPerPlayer, v -> config.maxFacesPerPlayer = (int) v, v -> String.valueOf((int) v)));
			}
			case ADVANCED -> {
				rows.add(new Slider("cache_size", 16, 1024, 16, () -> config.maxCacheMegabytes, v -> config.maxCacheMegabytes = (int) v, v -> (int) v + " MiB"));
				rows.add(new Action("clear_cache", () -> cacheBytes < 0 ? Component.translatable("orbit_cosmetic.settings.clear_cache.button")
					: Component.translatable("orbit_cosmetic.settings.cache_usage", cacheBytes / 1024), this::clearCache));
				rows.add(new Action("folder", () -> Component.translatable("orbit_cosmetic.settings.folder.open"), () -> Compat.openPath(OrbitClient.get().paths().root())));
				// Risky: party commands sent without a click (servers may take it for a macro).
				rows.add(new Heading(Component.translatable("orbit_cosmetic.settings.risky").withStyle(net.minecraft.ChatFormatting.RED)));
				rows.add(new Toggle("auto_server_party", () -> dev.orbit.cosmetic.client.OrbitData.settings().autoServerParty, v -> {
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
						Compat.setScreen(this);
					}, Component.translatable("orbit_cosmetic.settings.auto_server_party.confirm.title").withStyle(net.minecraft.ChatFormatting.RED),
						Component.translatable("orbit_cosmetic.settings.auto_server_party.confirm.text")));
				}));
				// Hidden at the very bottom, as promised.
				rows.add(new Heading(Component.translatable("orbit_cosmetic.settings.just_for_fun")));
				rows.add(new Toggle("joke_coins", () -> dev.orbit.cosmetic.client.OrbitData.settings().jokeCoins, v -> {
					dev.orbit.cosmetic.client.OrbitData.settings().jokeCoins = v;
					dev.orbit.cosmetic.client.OrbitData.settings().save();
				}));
			}
		}
		contentHeight = 0;
		for (Row row : rows) {
			contentHeight += row.height(this, contentW) + ROW_GAP;
		}
	}

	private void clearCache() {
		cacheBytes = -1;
		Util.ioPool().execute(() -> {
			int removed = OrbitClient.get().cache().clear();
			minecraft.execute(() -> {
				cacheBytes = 0;
				dev.orbit.cosmetic.client.Notifications.info(Component.translatable("orbit_cosmetic.settings.cache_cleared", removed), null);
			});
		});
	}

	@Override
	public void onClose() {
		save();
		super.onClose();
	}

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (!Theme.inside(event.x(), event.y(), contentX, contentY, contentW, contentH)) {
			return false;
		}
		int y = contentY - (int) scroll;
		for (Row row : rows) {
			int height = row.height(this, contentW);
			if (event.y() >= y && event.y() < y + height) {
				row.click(this, event.x(), event.y(), contentX, y, contentW, height);
				dragging = row instanceof Slider ? row : null;
				return true;
			}
			y += height + ROW_GAP;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(OrbitClick event, double dx, double dy) {
		if (dragging != null) {
			dragging.drag(event.x(), contentX, contentW);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(OrbitClick event) {
		dragging = null;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		smooth.by(-scrollY * 24, contentHeight - contentH);
		return true;
	}

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.drawBackground(graphics, mouseX, mouseY, partialTick);
		Theme.panel(graphics, panelX, panelY, sideW, panelH, Theme.PANEL);
		Theme.panel(graphics, panelX + sideW - 1, panelY, panelW - sideW + 1, panelH, Theme.BACKGROUND);
		graphics.fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + HEADER, Theme.PANEL_2);
		graphics.fill(panelX + 1, panelY + HEADER, panelX + panelW - 1, panelY + HEADER + 1, Theme.BORDER);
		graphics.text(font, title, panelX + 8, panelY + 7, Theme.TEXT, false);
		graphics.text(font, category.label(), contentX, panelY + 7, Theme.MUTED, false);
		String version = OrbitPlatform.version();
		graphics.text(font, Component.translatable("orbit_cosmetic.settings.version", version), panelX + 8, panelY + panelH - 12, Theme.FAINT, false);
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		graphics.enableScissor(contentX, contentY, contentX + contentW, contentY + contentH);
		int y = contentY - (int) scroll;
		reveal.begin();
		for (Row row : rows) {
			int height = row.height(this, contentW);
			if (y + height >= contentY && y <= contentY + contentH) {
				float was = reveal.item();
				try {
					row.draw(this, graphics, contentX, y, contentW, height, mouseX, mouseY);
				} finally {
					reveal.done(was);
				}
			}
			y += height + ROW_GAP;
		}
		graphics.disableScissor();
	}
}
