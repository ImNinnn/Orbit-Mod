package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.Hotspot;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.hud.HudComponent;
import dev.orbit.cosmetic.client.hud.HudLayout;
import dev.orbit.cosmetic.client.lobby.Lobby;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Setting Orbit up, page by page (from the settings): the main menu, how Orbit looks, what is seen of other players,
 * the chat and Orbit Cloud. Everything takes effect at once and stays in the settings.
 */
public final class SetupScreen extends OrbitScreen {
	private static final int GAP = 6;
	private static final int TOGGLE_ROW = 22;
	private static final Identifier MINECRAFT_LOGO = Identifier.withDefaultNamespace("textures/gui/title/minecraft.png");
	private static final Identifier ORBIT_LOGO = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "textures/gui/lobby/logo.png");
	private static final String LOOK_PACK = "orbit_cosmetic:orbit_look";

	/** Draws a choice's picture in its card. */
	private interface Picture {
		void draw(OrbitGraphics graphics, int choice, int x, int y, int w, int h);
	}

	/** A row of cards to choose one of. */
	private record Cards(String key, int count, IntSupplier value, IntConsumer choose, Picture picture) {
	}

	/** A switch, named by a setting's key (with its explanation). */
	private record Toggle(String key, BooleanSupplier value, Consumer<Boolean> set) {
	}

	private record Page(String key, List<Object> items) {
	}

	private final List<Page> pages = new ArrayList<>();
	private int page;
	private final boolean packWas;
	private boolean pack;

	public SetupScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.setup.screen"), parent);
		packWas = Lobby.available() && Minecraft.getInstance().getResourcePackRepository().getSelectedIds().contains(LOOK_PACK);
		pack = packWas;
		ClientConfig config = orbit().config();
		List<Object> menu = new ArrayList<>();
		if (Lobby.available()) {
			menu.add(new Cards("menu", 3, () -> config.lobby.ordinal(), i -> config.lobby = ClientConfig.LobbyMode.values()[i], SetupScreen::drawMenu));
			menu.add(new Cards("title", 2, () -> config.title.ordinal(), i -> config.title = ClientConfig.TitleStyle.values()[i], SetupScreen::drawTitle));
		}
		Toggle menuPlayer = new Toggle("menu_player", () -> config.menuPlayer, v -> config.menuPlayer = v);
		if (Lobby.available()) {
			menu.add(menuPlayer);
			pages.add(new Page("menu", menu));
		}
		List<Object> look = new ArrayList<>();
		look.add(new Cards("grid", 3, () -> !config.gridBackground ? 0 : config.gridStyle == ClientConfig.GridStyle.STILL ? 1 : 2, i -> {
			config.gridBackground = i > 0;
			config.gridStyle = i == 2 ? ClientConfig.GridStyle.MOVING : ClientConfig.GridStyle.STILL;
		}, SetupScreen::drawGrid));
		look.add(new Cards("buttons", 2, () -> config.vanillaButtons ? 1 : 0, i -> config.vanillaButtons = i == 1, SetupScreen::drawButton));
		if (Lobby.available()) {
			look.add(new Toggle("look_pack", () -> pack, v -> pack = v));
		}
		pages.add(new Page("look", look));
		pages.add(new Page("players", List.of(
			new Toggle("others", () -> config.showOtherPlayers, v -> config.showOtherPlayers = v),
			new Toggle("other_emotes", () -> config.showOtherEmotes, v -> config.showOtherEmotes = v),
			new Toggle("animations", () -> config.playAnimations, v -> config.playAnimations = v),
			new Toggle("icons", () -> config.showNameplateIcons, v -> config.showNameplateIcons = v),
			new Toggle("own_nameplate", () -> config.showOwnNameplate, v -> config.showOwnNameplate = v),
			// Where there is no main menu page, the menu's player is with the others.
			Lobby.available() ? new Toggle("friend_online", () -> config.friendOnlineNotifications, v -> config.friendOnlineNotifications = v) : menuPlayer)));
		pages.add(new Page("chat", List.of(
			new Toggle("emojis", () -> config.emojis, v -> config.emojis = v),
			new Toggle("chat_bubbles", () -> config.chatBubbles, v -> config.chatBubbles = v),
			new Toggle("chat_style", SetupScreen::hasChatStyle, SetupScreen::setChatStyle))));
		pages.add(new Page("cloud", List.of(
			new Toggle("backend", () -> config.useBackend, v -> config.useBackend = v),
			new Toggle("share_activity", () -> config.shareActivity, v -> {
				config.shareActivity = v;
				orbit().social().activitySettingChanged();
			}),
			new Toggle("share_statistics", () -> config.shareStatistics, v -> {
				config.shareStatistics = v;
				orbit().social().shareStats();
			}),
			new Toggle("share_mod_list", () -> config.shareModList, v -> {
				config.shareModList = v;
				dev.orbit.cosmetic.client.content.ModLists.share();
			}))));
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	private static boolean hasChatStyle() {
		return HudLayout.components().stream().anyMatch(component -> component.type == HudComponent.Type.CHAT_STYLE);
	}

	private static void setChatStyle(boolean on) {
		Minecraft minecraft = Minecraft.getInstance();
		if (on && !hasChatStyle()) {
			HudLayout.add(HudComponent.Type.CHAT_STYLE, minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight());
		} else if (!on) {
			HudLayout.components().stream().filter(component -> component.type == HudComponent.Type.CHAT_STYLE).toList().forEach(HudLayout::remove);
		}
		HudLayout.save();
	}

	// ---------------------------------------------------------------- layout

	private int[] box() {
		int w = Math.min(width - 16, 360);
		// As tall as the fullest page needs.
		int needed = 0;
		for (Page each : pages) {
			int h = 40 + 34 + 8;
			for (Object item : each.items()) {
				h += item instanceof Cards ? 16 + 66 : TOGGLE_ROW;
			}
			needed = Math.max(needed, h);
		}
		int h = Math.min(height - 12, needed);
		return new int[] {(width - w) / 2, (height - h) / 2, w, h};
	}

	/** How tall a row of cards is: the room left by the page's switches, shared by its rows of cards. */
	private int cardHeight() {
		int[] box = box();
		long cards = pages.get(page).items().stream().filter(item -> item instanceof Cards).count();
		long toggles = pages.get(page).items().size() - cards;
		int room = box[3] - 40 - 34 - (int) toggles * TOGGLE_ROW - (int) cards * 16;
		return cards == 0 ? 0 : (int) Math.max(34, Math.min(70, room / cards));
	}

	@Override
	protected void init() {
		int[] box = box();
		int x = box[0] + 12;
		int w = box[2] - 24;
		int y = box[1] + 40;
		int cardH = cardHeight();
		for (Object item : pages.get(page).items()) {
			if (item instanceof Cards cards) {
				y += 12;
				int each = (w - (cards.count() - 1) * GAP) / cards.count();
				for (int i = 0; i < cards.count(); i++) {
					int choice = i;
					Hotspot spot = addRenderableWidget(new Hotspot(Component.translatable("orbit_cosmetic.setup." + cards.key() + "." + i), h -> {
						cards.choose().accept(choice);
						orbit().config().save();
					}));
					spot.place(x + i * (each + GAP), y, each, cardH);
				}
				y += cardH + 4;
			} else if (item instanceof Toggle toggle) {
				Hotspot spot = addRenderableWidget(new Hotspot(Component.translatable("orbit_cosmetic.settings." + toggle.key()), h -> {
					toggle.set().accept(!toggle.value().getAsBoolean());
					orbit().config().save();
				}));
				spot.place(x, y, w, TOGGLE_ROW - 2);
				spot.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("orbit_cosmetic.settings." + toggle.key() + ".tooltip")));
				y += TOGGLE_ROW;
			}
		}
		int by = box[1] + box[3] - 26;
		if (page > 0) {
			addRenderableWidget(new FlatButton(x, by, 80, 20, Component.translatable("gui.back"), "back", FlatButton.Style.SECONDARY, b -> turn(-1)));
		}
		boolean last = page == pages.size() - 1;
		FlatButton next = addRenderableWidget(new FlatButton(x + w - 80, by, 80, 20, Component.translatable(last ? "orbit_cosmetic.setup.done" : "orbit_cosmetic.setup.next"),
			last ? "check" : "forward", FlatButton.Style.PRIMARY, b -> {
				if (last) {
					onClose();
				} else {
					turn(1);
				}
			}));
		setInitialFocus(next);
	}

	private void turn(int by) {
		page = Math.max(0, Math.min(pages.size() - 1, page + by));
		rebuildWidgets();
	}

	@Override
	public void onClose() {
		orbit().config().save();
		if (pack != packWas) {
			// The look pack: turned on or off in Minecraft's own pack list (which loads the packs again).
			var packs = Minecraft.getInstance().getResourcePackRepository();
			if (pack) {
				packs.addPack(LOOK_PACK);
			} else {
				packs.removePack(LOOK_PACK);
			}
			Minecraft.getInstance().options.updateResourcePacks(packs);
		}
		super.onClose();
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] box = box();
		Theme.panel(graphics, box[0], box[1], box[2], box[3]);
		graphics.fill(box[0], box[1], box[0] + 2, box[1] + box[3], Theme.RED);
		Theme.icon(graphics, "orbit", box[0] + 12, box[1] + 9, Theme.RED);
		Page now = pages.get(page);
		graphics.text(font, Component.translatable("orbit_cosmetic.setup.page." + now.key()), box[0] + 25, box[1] + 9, Theme.TEXT, false);
		Component step = Component.translatable("orbit_cosmetic.setup.step", page + 1, pages.size());
		graphics.text(font, step, box[0] + box[2] - 12 - font.width(step), box[1] + 9, Theme.FAINT, false);
		List<FormattedCharSequence> hint = font.split(Component.translatable("orbit_cosmetic.setup.page." + now.key() + ".hint"), box[2] - 24);
		if (!hint.isEmpty()) {
			graphics.text(font, hint.get(0), box[0] + 12, box[1] + 22, Theme.MUTED, false);
		}
		var spots = children().stream().filter(child -> child instanceof Hotspot).map(child -> (Hotspot) child).toList();
		int at = 0;
		int cardH = cardHeight();
		for (Object item : now.items()) {
			if (item instanceof Cards cards) {
				Hotspot first = spots.get(at);
				graphics.text(font, Component.translatable("orbit_cosmetic.setup." + cards.key()), first.getX(), first.getY() - 11, Theme.MUTED, false);
				for (int i = 0; i < cards.count(); i++) {
					drawCard(graphics, spots.get(at++), cards, i, cardH);
				}
			} else if (item instanceof Toggle toggle) {
				Hotspot spot = spots.get(at++);
				boolean hot = spot.isHoveredOrFocused();
				if (hot) {
					graphics.fill(spot.getX(), spot.getY(), spot.getRight(), spot.getBottom(), Theme.PANEL_2);
				}
				graphics.text(font, Theme.clip(font, spot.getMessage(), spot.getWidth() - 40), spot.getX() + 4, spot.getY() + (spot.getHeight() - 8) / 2, Theme.TEXT, false);
				Theme.toggleSwitch(graphics, spot.getRight() - 26, spot.getY() + (spot.getHeight() - 10) / 2, toggle.value().getAsBoolean());
				spot.drawFocus(graphics);
			}
		}
		// Where one is: a dot a page.
		int dots = pages.size() * 8 - 4;
		for (int i = 0; i < pages.size(); i++) {
			int dx = box[0] + (box[2] - dots) / 2 + i * 8;
			graphics.fill(dx, box[1] + box[3] - 18, dx + 4, box[1] + box[3] - 14, i == page ? Theme.RED : Theme.BORDER_LIGHT);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}

	private void drawCard(OrbitGraphics graphics, Hotspot spot, Cards cards, int choice, int h) {
		int x = spot.getX();
		int y = spot.getY();
		int w = spot.getWidth();
		boolean chosen = cards.value().getAsInt() == choice;
		boolean hot = spot.isHoveredOrFocused();
		graphics.fill(x, y, x + w, y + h, hot ? Theme.PANEL_HOVER : Theme.PANEL_2);
		graphics.fill(x + 1, y + 1, x + w - 1, y + h - 14, Theme.BACKGROUND);
		graphics.enableScissor(x + 1, y + 1, x + w - 1, y + h - 14);
		cards.picture().draw(graphics, choice, x + 1, y + 1, w - 2, h - 15);
		graphics.disableScissor();
		graphics.outline(x, y, w, h, chosen ? Theme.RED : hot ? Theme.BORDER_LIGHT : Theme.BORDER);
		if (chosen) {
			graphics.outline(x + 1, y + 1, w - 2, h - 2, Theme.RED);
		}
		graphics.centeredText(font, Theme.clip(font, spot.getMessage(), w - 6), x + w / 2, y + h - 11, chosen ? Theme.TEXT : Theme.MUTED);
		spot.drawFocus(graphics);
	}

	private static void drawGrid(OrbitGraphics graphics, int choice, int x, int y, int w, int h) {
		if (choice == 0) {
			// Minecraft's own background: the world, blurred.
			graphics.fillGradient(x, y, x + w, y + h, 0xFF5D7FA8, 0xFF6E8F4A);
		} else {
			Theme.grid(graphics, x, y, x + w, y + h, choice == 2 ? ClientConfig.GridStyle.MOVING : ClientConfig.GridStyle.STILL);
		}
	}

	private static void drawButton(OrbitGraphics graphics, int choice, int x, int y, int w, int h) {
		int bw = Math.min(w - 16, 90);
		int bx = x + (w - bw) / 2;
		int by = y + (h - 20) / 2;
		if (choice == 0) {
			Theme.raisedButton(graphics, bx, by, bw, 20, true, false);
		} else {
			graphics.sprite(Identifier.withDefaultNamespace("widget/button"), bx, by, bw, 20);
		}
		graphics.centeredText(Minecraft.getInstance().font, Component.translatable("orbit_cosmetic.setup.buttons.sample"), bx + bw / 2, by + 6, Theme.TEXT);
	}

	private static void drawTitle(OrbitGraphics graphics, int choice, int x, int y, int w, int h) {
		int lw = Math.min(w - 12, (h - 8) * 256 / 44);
		int lh = lw * 44 / 256;
		int lx = x + (w - lw) / 2;
		int ly = y + (h - lh) / 2;
		if (choice == 0) {
			graphics.image(MINECRAFT_LOGO, lx, ly, lx + lw, ly + lh, 0, 1, 0, 44 / 64F);
		} else {
			graphics.image(ORBIT_LOGO, lx, ly, lx + lw, ly + lh, 0, 1, 0, 1);
		}
	}

	/** A main menu in small: Minecraft's, or the lobby with one player or a party. */
	private static void drawMenu(OrbitGraphics graphics, int choice, int x, int y, int w, int h) {
		ClientConfig.LobbyMode mode = ClientConfig.LobbyMode.values()[choice];
		int cx = x + w / 2;
		int bar = Theme.BORDER_LIGHT;
		if (mode == ClientConfig.LobbyMode.NEVER) {
			graphics.fill(cx - 14, y + 4, cx + 14, y + 8, Theme.MUTED);
			for (int i = 0; i < 3; i++) {
				graphics.fill(cx - 16, y + 13 + i * 6, cx + 16, y + 17 + i * 6, bar);
			}
			person(graphics, cx - 28, y + 30, Theme.MUTED);
			return;
		}
		int gy = y + h / 2 + 6;
		for (int i = 0; i < 9; i++) {
			graphics.fill(cx - 36 + i * 4, gy - i - 1, cx + 36 - i * 4, gy - i, 0xFF4E7A3A);
			graphics.fill(cx - 36 + i * 4, gy + i, cx + 36 - i * 4, gy + i + 1, 0xFF4E7A3A);
		}
		person(graphics, cx, gy + 1, Theme.RED);
		if (mode == ClientConfig.LobbyMode.PARTY) {
			person(graphics, cx - 12, gy, Theme.MUTED);
			person(graphics, cx + 12, gy, Theme.MUTED);
		}
		graphics.fill(x + 3, y + 3, x + 12, y + 6, bar);
		graphics.fill(x + 14, y + 3, x + 23, y + 6, bar);
		for (int i = 0; i < 3; i++) {
			graphics.fill(x + w - 18, y + h - 5 - i * 5, x + w - 3, y + h - 2 - i * 5, bar);
		}
		graphics.fill(x + 3, y + h - 5, x + 16, y + h - 2, bar);
	}

	private static void person(OrbitGraphics graphics, int x, int feet, int color) {
		graphics.fill(x - 2, feet - 13, x + 2, feet - 9, 0xFFD9A066);
		graphics.fill(x - 3, feet - 9, x + 3, feet - 4, color);
		graphics.fill(x - 2, feet - 4, x + 2, feet, 0xFF3B4A8C);
	}
}
