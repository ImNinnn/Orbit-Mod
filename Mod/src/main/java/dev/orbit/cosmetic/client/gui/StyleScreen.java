package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.Hotspot;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.lobby.Lobby;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Asked once, on the first start of an instance (after the terms): which main menu (where there is the lobby) and
 * which grid. Closing it keeps what is chosen; the settings have both.
 */
public final class StyleScreen extends OrbitScreen {
	private static final int GAP = 6;

	/** One thing to choose: its card, its group's place in it, and whether it is the one chosen. */
	private record Card(Hotspot spot, ClientConfig.@Nullable LobbyMode menu, ClientConfig.@Nullable GridStyle grid) {
	}

	private final List<Card> cards = new ArrayList<>();

	public StyleScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.style.title"), parent);
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	/** Asks over the first title screen. */
	public static void register() {
		OrbitPlatform.onScreenOpened((screen, hooks) -> {
			if (screen instanceof TitleScreen && OrbitClient.get().config().askStyle && TermsScreen.done()) {
				Minecraft.getInstance().execute(() -> {
					// The terms may just have opened over it.
					if (Compat.screen() == screen) {
						Compat.setScreen(new StyleScreen(screen));
					}
				});
			}
		});
	}

	private static boolean hasMenus() {
		return Lobby.available();
	}

	@Override
	protected int[] panel() {
		int w = Math.min(width - 16, 340);
		int h = hasMenus() ? 2 * (12 + cardHeight() + 8) + 26 + 34 : 12 + cardHeight() + 8 + 26 + 34;
		return new int[] {(width - w) / 2, Math.max(4, (height - h) / 2), w, h};
	}

	private int cardHeight() {
		return hasMenus() ? Math.max(40, Math.min(66, (height - 8 - 26 - 34 - 40) / 2)) : 66;
	}

	@Override
	protected void init() {
		cards.clear();
		int[] panel = panel();
		int x = panel[0] + 10;
		int w = panel[2] - 20;
		int y = panel[1] + 38;
		if (hasMenus()) {
			int each = (w - 2 * GAP) / 3;
			for (ClientConfig.LobbyMode mode : ClientConfig.LobbyMode.values()) {
				Hotspot spot = addRenderableWidget(new Hotspot(menuLabel(mode), h -> orbit().config().lobby = mode));
				spot.place(x + mode.ordinal() * (each + GAP), y, each, cardHeight());
				cards.add(new Card(spot, mode, null));
			}
			y += cardHeight() + 20;
		}
		int half = (w - GAP) / 2;
		for (ClientConfig.GridStyle style : ClientConfig.GridStyle.values()) {
			Hotspot spot = addRenderableWidget(new Hotspot(Component.translatable("orbit_cosmetic.settings.grid_style." + style.name().toLowerCase(Locale.ROOT)),
				h -> orbit().config().gridStyle = style));
			spot.place(x + style.ordinal() * (half + GAP), y, half, cardHeight());
			cards.add(new Card(spot, null, style));
		}
		FlatButton done = addRenderableWidget(new FlatButton(panel[0] + panel[2] / 2 - 60, panel[1] + panel[3] - 26, 120, 20, Component.translatable("orbit_cosmetic.style.done"), "check",
			FlatButton.Style.PRIMARY, b -> onClose()));
		setInitialFocus(done);
	}

	private static Component menuLabel(ClientConfig.LobbyMode mode) {
		return Component.translatable("orbit_cosmetic.style.menu." + mode.name().toLowerCase(Locale.ROOT));
	}

	@Override
	public void onClose() {
		orbit().config().askStyle = false;
		orbit().config().save();
		super.onClose();
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] panel = panel();
		Theme.panel(graphics, panel[0], panel[1], panel[2], panel[3]);
		graphics.fill(panel[0], panel[1], panel[0] + 2, panel[1] + panel[3], Theme.RED);
		Theme.icon(graphics, "orbit", panel[0] + 10, panel[1] + 8, Theme.RED);
		graphics.text(font, title, panel[0] + 22, panel[1] + 8, Theme.TEXT, false);
		Component hint = Component.translatable("orbit_cosmetic.style.hint");
		graphics.text(font, Theme.clip(font, hint, panel[2] - 40 - font.width(title)), panel[0] + 30 + font.width(title), panel[1] + 8, Theme.FAINT, false);
		int y = panel[1] + 26;
		if (hasMenus()) {
			graphics.text(font, Component.translatable("orbit_cosmetic.style.menu"), panel[0] + 10, y, Theme.MUTED, false);
			y += cardHeight() + 20;
		}
		graphics.text(font, Component.translatable("orbit_cosmetic.style.grid"), panel[0] + 10, y, Theme.MUTED, false);
		for (Card card : cards) {
			drawCard(graphics, card);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}

	private void drawCard(OrbitGraphics graphics, Card card) {
		Hotspot spot = card.spot();
		int x = spot.getX();
		int y = spot.getY();
		int w = spot.getWidth();
		int h = spot.getHeight();
		boolean chosen = card.menu() != null ? orbit().config().lobby == card.menu() : orbit().config().gridStyle == card.grid();
		boolean hot = spot.isHoveredOrFocused();
		graphics.fill(x, y, x + w, y + h, hot ? Theme.PANEL_HOVER : Theme.PANEL_2);
		graphics.fill(x + 1, y + 1, x + w - 1, y + h - 14, Theme.BACKGROUND);
		if (card.grid() != null) {
			Theme.grid(graphics, x + 1, y + 1, x + w - 1, y + h - 14, card.grid());
		} else {
			drawMenu(graphics, card.menu(), x + 1, y + 1, w - 2, h - 15);
		}
		graphics.outline(x, y, w, h, chosen ? Theme.RED : hot ? Theme.BORDER_LIGHT : Theme.BORDER);
		if (chosen) {
			graphics.outline(x + 1, y + 1, w - 2, h - 2, Theme.RED);
		}
		graphics.centeredText(font, Theme.clip(font, spot.getMessage(), w - 6), x + w / 2, y + h - 11, chosen ? Theme.TEXT : Theme.MUTED);
		spot.drawFocus(graphics);
	}

	/** A main menu in small: Minecraft's, or the lobby with one player or a party. */
	private static void drawMenu(OrbitGraphics graphics, ClientConfig.LobbyMode mode, int x, int y, int w, int h) {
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
		// A piece of ground on its corner, and who stands on it.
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
