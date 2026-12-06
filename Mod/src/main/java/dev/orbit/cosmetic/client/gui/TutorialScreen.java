package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.OrbitData;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.input.OrbitKey;
import dev.orbit.cosmetic.client.lobby.Lobby;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The tour of Orbit shown the first time Orbit starts on this computer (any instance, any launcher: kept in
 * {@link OrbitData}): what it has and where to find it, page by page, then the preferences ({@link SetupScreen}).
 * It can be skipped, and seen again from the settings.
 */
public final class TutorialScreen extends OrbitScreen {
	private static final int WIDTH = 380;
	private static final int HEIGHT = 232;
	/** How long a page takes to slide in, in seconds. */
	private static final float TURN_SECONDS = 0.22f;

	/** A page: its name in the language file, its icon, and the keys its text names. */
	private record Page(String key, String icon, Component... keys) {
	}

	/** Shown over a title screen in this game already. */
	private static boolean shown;

	private final List<Page> pages = new ArrayList<>();
	private int page;
	/** When the page last turned, and which way (1 forward, -1 back). */
	private long turnedAt;
	private int turned;
	private List<FormattedCharSequence> lines = List.of();

	public TutorialScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.tutorial.screen"), parent);
		pages.add(new Page("welcome", "orbit"));
		pages.add(new Page("cosmetics", "shirt", key("key.orbit_cosmetic.open_menu"), key("key.orbit_cosmetic.emote_wheel")));
		// The lobby is 26.1 and later.
		if (Lobby.available()) {
			pages.add(new Page("lobby", "window"));
		}
		pages.add(new Page("hosting", "host"));
		pages.add(new Page("social", "social", key("key.orbit_cosmetic.social")));
		pages.add(new Page("components", "hud", key("key.orbit_cosmetic.hud")));
		pages.add(new Page("content", "content"));
		pages.add(new Page("media", "image", key("key.orbit_cosmetic.screenshots"), key("key.screenshot")));
		pages.add(new Page("accounts", "account"));
		pages.add(new Page("preferences", "settings"));
	}

	/** A key as the text names it: the key it is set to, or where to set one (Orbit's keys start without one). */
	private static Component key(String name) {
		for (net.minecraft.client.KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
			if (mapping.getName().equals(name)) {
				return mapping.isUnbound() ? Component.translatable("orbit_cosmetic.tutorial.unbound") : mapping.getTranslatedKeyMessage();
			}
		}
		return Component.translatable("orbit_cosmetic.tutorial.unbound");
	}

	/** Opens the tour over the first title screen once Orbit's terms were answered, if this computer never saw it. */
	public static void register() {
		OrbitPlatform.onScreenOpened((screen, hooks) -> {
			if (screen instanceof TitleScreen && !shown && !OrbitData.settings().tutorialSeen && TermsScreen.done()) {
				Minecraft.getInstance().execute(() -> {
					// (The terms, asked over the same title screen, come first: the tour follows when they close.)
					if (!shown && Compat.screen() == screen) {
						shown = true;
						Compat.setScreen(new TutorialScreen(screen));
					}
				});
			}
		});
	}

	// ---------------------------------------------------------------- layout

	private int boxX() {
		return (width - boxW()) / 2;
	}

	private int boxY() {
		return (height - boxH()) / 2;
	}

	private int boxW() {
		return Math.min(width - 16, WIDTH);
	}

	private int boxH() {
		return Math.min(height - 12, HEIGHT);
	}

	@Override
	protected int contentTop() {
		return boxY();
	}

	@Override
	protected int[] contentSpan() {
		return new int[] {boxX(), boxW()};
	}

	@Override
	protected void init() {
		Page now = pages.get(page);
		lines = font.split(Component.translatable("orbit_cosmetic.tutorial." + now.key() + ".text", (Object[]) now.keys()), boxW() - 36);
		int x = boxX() + 14;
		int by = boxY() + boxH() - 28;
		int right = boxX() + boxW() - 14;
		boolean last = page == pages.size() - 1;
		if (!last) {
			addRenderableWidget(new FlatButton(x, by, 70, 20, Component.translatable("orbit_cosmetic.tutorial.skip"), null, FlatButton.Style.SECONDARY, b -> finish(false)));
		}
		FlatButton next = addRenderableWidget(new FlatButton(right - 90, by, 90, 20,
			Component.translatable(last ? "orbit_cosmetic.tutorial.set_up" : "orbit_cosmetic.setup.next"), last ? "settings" : "forward", FlatButton.Style.PRIMARY,
			b -> {
				if (last) {
					finish(true);
				} else {
					turn(1);
				}
			}));
		if (page > 0) {
			addRenderableWidget(FlatButton.icon(right - 90 - 24, by, 20, "back", Component.translatable("gui.back"), FlatButton.Style.SECONDARY, b -> turn(-1)));
		}
		setInitialFocus(next);
	}

	private void turn(int by) {
		int to = Math.max(0, Math.min(pages.size() - 1, page + by));
		if (to == page) {
			return;
		}
		page = to;
		turned = by;
		turnedAt = System.nanoTime();
		rebuildWidgets();
	}

	/** Done with the tour (seen on this computer from now on): on to the preferences, or back. */
	private void finish(boolean setUp) {
		OrbitData.Settings settings = OrbitData.settings();
		settings.tutorialSeen = true;
		settings.save();
		Compat.setScreen(setUp ? new SetupScreen(parent) : parent);
	}

	@Override
	public void onClose() {
		finish(false);
	}

	@Override
	public boolean keyPressed(OrbitKey key) {
		if (key.key() == InputConstants.KEY_RIGHT) {
			turn(1);
			return true;
		}
		if (key.key() == InputConstants.KEY_LEFT) {
			turn(-1);
			return true;
		}
		return super.keyPressed(key);
	}

	// ---------------------------------------------------------------- drawing

	/** How far the page has slid in: 0 to 1, eased. */
	private float turning() {
		if (turned == 0 || !OrbitClient.get().config().menuAnimations) {
			return 1;
		}
		float t = Math.min(1, (System.nanoTime() - turnedAt) / 1e9f / TURN_SECONDS);
		float out = 1 - t;
		return 1 - out * out * out;
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int x = boxX();
		int y = boxY();
		int w = boxW();
		int h = boxH();
		Theme.panel(graphics, x, y, w, h);
		graphics.fill(x, y, x + 2, y + h, Theme.RED);
		Theme.icon(graphics, "orbit", x + 14, y + 10, Theme.RED);
		graphics.text(font, title, x + 27, y + 10, Theme.MUTED, false);
		Component step = Component.translatable("orbit_cosmetic.setup.step", page + 1, pages.size());
		graphics.text(font, step, x + w - 14 - font.width(step), y + 10, Theme.FAINT, false);
		graphics.fill(x + 2, y + 26, x + w, y + 27, Theme.BORDER);

		// The page slides in from the side it was turned to.
		Page now = pages.get(page);
		float shown = turning();
		graphics.enableScissor(x + 2, y + 27, x + w, y + h - 34);
		graphics.push();
		graphics.translate(turned * 36 * (1 - shown), 0);
		int top = y + 40;
		// Its icon, large, on a tile.
		int tile = 40;
		graphics.fill(x + 14, top, x + 14 + tile, top + tile, Theme.PANEL_2);
		graphics.outline(x + 14, top, tile, tile, Theme.BORDER_LIGHT);
		graphics.push();
		graphics.translate(x + 14 + (tile - 27) / 2f, top + (tile - 27) / 2f);
		graphics.scale(3, 3);
		Theme.icon(graphics, now.icon(), 0, 0, Theme.RED);
		graphics.pop();
		int textX = x + 14 + tile + 12;
		graphics.push();
		graphics.translate(textX, top + 4);
		graphics.scale(1.5f, 1.5f);
		graphics.text(font, Component.translatable("orbit_cosmetic.tutorial." + now.key()), 0, 0, Theme.TEXT, false);
		graphics.pop();
		graphics.text(font, Theme.clip(font, Component.translatable("orbit_cosmetic.tutorial." + now.key() + ".where"), x + w - 14 - textX), textX, top + 22, Theme.RED, false);
		int ly = top + tile + 14;
		for (FormattedCharSequence line : lines) {
			graphics.text(font, line, x + 18, ly, Theme.MUTED, false);
			ly += 11;
		}
		graphics.pop();
		graphics.disableScissor();

		// Where one is: a dot a page, the current one longer.
		int dotsW = pages.size() * 7 + 6;
		int dx = x + (w - dotsW) / 2;
		int dy = y + h - 20;
		for (int i = 0; i < pages.size(); i++) {
			boolean at = i == page;
			graphics.fill(dx, dy, dx + (at ? 10 : 4), dy + 4, at ? Theme.RED : i < page ? Theme.MUTED : Theme.BORDER_LIGHT);
			dx += at ? 13 : 7;
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
