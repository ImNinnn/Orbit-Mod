package dev.orbit.cosmetic.client.browser;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.hud.HudComponent;
import dev.orbit.cosmetic.client.hud.HudEditorScreen;
import dev.orbit.cosmetic.client.hud.HudLayout;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.client.video.PrivateOverlay;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The browser's component of the HUD: the page of the tab last looked at (or only its video) in a window like the
 * chats', with play and volume under it. In gameplay it is only looked at; with the chat or the pause menu open (or
 * any menu, when it is set to show in them) it can be moved, resized, clicked on and scrolled.
 */
public final class BrowserWindow {
	public static final int DEFAULT_W = 224;
	public static final int DEFAULT_H = 157;
	public static final int MIN_W = 130;
	public static final int MIN_H = 90;
	private static final int TITLE = 16;
	private static final int BAR = 16;
	private static final int GRIP = 7;
	/** Pages are made for screens: one is never drawn narrower than this, only smaller. */
	private static final int PAGE_W = 960;
	private static final int PAGE_MOST = 1920;

	private enum Drag {
		NONE, MOVE, RESIZE, VOLUME, PAGE
	}

	private static Drag drag = Drag.NONE;
	private static int dragX;
	private static int dragY;
	/** The volume before the speaker was clicked, to go back to. */
	private static float unmuted = 1;
	private static long drawnAt;

	private BrowserWindow() {
	}

	private static @Nullable HudComponent component() {
		for (HudComponent component : HudLayout.components()) {
			if (component.type == HudComponent.Type.BROWSER) {
				return component;
			}
		}
		return null;
	}

	/** Whether the component is there and not hidden (it still needs a page to show). */
	static boolean isOnHud() {
		HudComponent component = component();
		return component != null && !component.hidden;
	}

	/** Whether it was drawn just now, with its page. */
	static boolean isShown() {
		return System.currentTimeMillis() - drawnAt < 500;
	}

	/** Puts the browser on the HUD (at the top right the first time), or hides it. */
	static void toggle() {
		HudComponent component = component();
		if (component == null) {
			Minecraft minecraft = Minecraft.getInstance();
			int w = minecraft.getWindow().getGuiScaledWidth();
			int h = minecraft.getWindow().getGuiScaledHeight();
			component = HudLayout.add(HudComponent.Type.BROWSER, w, h);
			component.place(Math.max(0, w - component.scaledWidth() - 8), 8, w, h);
		} else {
			component.hidden = !component.hidden;
		}
		HudLayout.save();
	}

	/** Whether there is a page to show. */
	public static boolean hasPage() {
		return Browser.tab().page != null;
	}

	/** Whether it is used over this screen (drawn over it, taking clicks): as the chat windows. */
	public static boolean interactive(@Nullable Screen screen, HudComponent component) {
		if (screen == null || screen instanceof HudEditorScreen || screen instanceof BrowserScreen || component.hidden || HudLayout.allHidden() || !hasPage()) {
			return false;
		}
		return component.inMenus || Minecraft.getInstance().level != null && (screen instanceof ChatScreen || screen instanceof PauseScreen);
	}

	public static void register() {
		if (!Chromium.SUPPORTED) {
			return;
		}
		OrbitPlatform.onScreenOpened((screen, hooks) -> {
			// A new screen ends any drag (its button release goes to the new screen).
			release(0, 0);
			hooks.afterDraw((graphics, mouseX, mouseY, partialTick) -> {
				HudComponent component = component();
				if (component != null && interactive(screen, component)) {
					follow(component, mouseX, mouseY);
					graphics.layer();
					PrivateOverlay.draw(graphics, later -> draw(later, component, Browser.tab().page, x(component), y(component), component.scale, mouseX, mouseY, true, false));
				}
			});
			hooks.onClick((x, y) -> click(screen, x, y));
			hooks.onRelease(BrowserWindow::release);
			hooks.onScroll((x, y, amount) -> scroll(screen, x, y, amount));
		});
	}

	private static int x(HudComponent component) {
		return component.x(Minecraft.getInstance().getWindow().getGuiScaledWidth());
	}

	private static int y(HudComponent component) {
		return component.y(Minecraft.getInstance().getWindow().getGuiScaledHeight());
	}

	/** The mouse in the component's own pixels. */
	private static double localX(HudComponent component, double mouseX) {
		return (mouseX - x(component)) / component.scale;
	}

	private static double localY(HudComponent component, double mouseY) {
		return (mouseY - y(component)) / component.scale;
	}

	// ---------------------------------------------------------------- where the page is

	/** What of the page shows, in its pixels, and where in the component, in the component's: x, y, width and height each. */
	private record View(int[] from, int[] to, boolean video) {
	}

	/** The room for the page: x, y, width, height. */
	private static int[] room(HudComponent component) {
		return new int[] {3, TITLE, component.width() - 4, component.height() - TITLE - BAR};
	}

	/** The part of the page to show: its video alone, or all of it. */
	private static View view(HudComponent component, WebPage page) {
		int[] room = room(component);
		WebPage.Media media = page.media();
		int x = Math.max(0, media.x());
		int y = Math.max(0, media.y());
		int w = Math.min(page.width(), media.x() + media.width()) - x;
		int h = Math.min(page.height(), media.y() + media.height()) - y;
		if (!component.browserVideo || media.width() <= 0 || w < 40 || h < 40) {
			return new View(new int[] {0, 0, page.width(), page.height()}, room, false);
		}
		// As large as fits, in the middle.
		float fit = Math.min(room[2] / (float) w, room[3] / (float) h);
		int tw = Math.max(1, Math.min(room[2], Math.round(w * fit)));
		int th = Math.max(1, Math.min(room[3], Math.round(h * fit)));
		return new View(new int[] {x, y, w, h}, new int[] {room[0] + (room[2] - tw) / 2, room[1] + (room[3] - th) / 2, tw, th}, true);
	}

	/** Gives the page the shape of the component, large enough for a page made for screens. */
	private static void fit(HudComponent component, float scale, WebPage page) {
		if (drag == Drag.RESIZE) {
			return;
		}
		int[] room = room(component);
		int w = Clamp.clamp((int) Math.round(room[2] * scale * Minecraft.getInstance().getWindow().getGuiScale()), PAGE_W, PAGE_MOST);
		int h = Math.max(1, Math.round(w * room[3] / (float) room[2]));
		WebPage.Media media = page.media();
		if (component.browserVideo && media.width() > 0) {
			// Room for all of the video, under the site's own bar.
			h = Math.max(h, Math.min(w, media.y() + media.height()));
		}
		page.resize(w, h);
	}

	private static int pageX(View view, double x) {
		return (int) Math.floor(view.from[0] + (x - view.to[0]) * view.from[2] / view.to[2]);
	}

	private static int pageY(View view, double y) {
		return (int) Math.floor(view.from[1] + (y - view.to[1]) * view.from[3] / view.to[3]);
	}

	// ---------------------------------------------------------------- drawing

	/** Draws it at a place and scale, not used with the mouse (the HUD, the editor): an example where there is no page ({@code preview}), or always. */
	public static void drawComponent(OrbitGraphics graphics, HudComponent component, int x, int y, float scale, boolean preview, boolean example) {
		draw(graphics, component, example ? null : Browser.tab().page, x, y, scale, -10_000, -10_000, false, preview || example);
	}

	private static void draw(OrbitGraphics graphics, HudComponent component, @Nullable WebPage page, int screenX, int screenY, float scale, int screenMouseX, int screenMouseY,
		boolean interactive, boolean example) {
		Browser.Tab tab = Browser.tab();
		if (page == null && !example) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int mouseX = (int) Math.floor((screenMouseX - screenX) / scale);
		int mouseY = (int) Math.floor((screenMouseY - screenY) / scale);
		int w = component.width();
		int h = component.height();
		boolean frame = component.background || interactive || page == null;
		graphics.push();
		graphics.translate(screenX, screenY);
		graphics.scale(scale, scale);
		if (frame) {
			Theme.panel(graphics, 0, 0, w, h, interactive ? Theme.PANEL : 0xE81C1C20);
			graphics.fill(0, 0, 2, h, 0xFF000000 | component.accent);
		}
		int[] room = room(component);
		if (page != null) {
			drawnAt = System.currentTimeMillis();
			fit(component, scale, page);
			View view = view(component, page);
			if (page.error() != null) {
				graphics.centeredText(font, Theme.clip(font, Component.translatable("orbit_cosmetic.browser.page_failed", dev.orbit.cosmetic.common.browser.WebAddress.site(tab.address()),
					page.error()), room[2] - 8), w / 2, room[1] + room[3] / 2 - 4, Theme.YELLOW);
			} else {
				if (view.video && frame) {
					graphics.fill(room[0], room[1], room[0] + room[2], room[1] + room[3], 0xFF000000);
				}
				float pw = Math.max(1, page.width());
				float ph = Math.max(1, page.height());
				page.draw(graphics, view.to[0], view.to[1], view.to[2], view.to[3], view.from[0] / pw, (view.from[0] + view.from[2]) / pw, view.from[1] / ph,
					(view.from[1] + view.from[3]) / ph);
			}
		} else {
			graphics.fill(room[0], room[1], room[0] + room[2], room[1] + room[3], 0xFF000000);
			Theme.icon(graphics, "play", w / 2 - 4, room[1] + room[3] / 2 - 4, Theme.MUTED);
		}
		if (frame) {
			drawTitle(graphics, font, component, page == null ? Component.translatable("orbit_cosmetic.browser.title") : Component.literal(tab.title()), mouseX, mouseY, w);
			drawBar(graphics, font, component, page, mouseX, mouseY, w, h);
		}
		graphics.pop();
	}

	private static void drawTitle(OrbitGraphics graphics, Font font, HudComponent component, Component title, int mouseX, int mouseY, int w) {
		Theme.icon(graphics, "web", 6, 4, 0xFF000000 | component.accent);
		graphics.text(font, Theme.clip(font, title, w - 56), 18, 4, 0xFF000000 | component.color, false);
		boolean openHot = Theme.inside(mouseX, mouseY, w - 34, 1, 16, TITLE - 2);
		boolean closeHot = Theme.inside(mouseX, mouseY, w - 17, 1, 16, TITLE - 2);
		if (openHot) {
			graphics.fill(w - 34, 1, w - 18, TITLE - 1, Theme.PANEL_HOVER);
		}
		if (closeHot) {
			graphics.fill(w - 17, 1, w - 1, TITLE - 1, Theme.RED_DARK);
		}
		Theme.icon(graphics, "popout", w - 30, 3, openHot ? Theme.TEXT : Theme.MUTED);
		Theme.icon(graphics, "close", w - 13, 3, closeHot ? Theme.TEXT : Theme.MUTED);
	}

	/** Where the volume's line starts and ends. */
	private static int[] slider(HudComponent component) {
		int w = component.width();
		return new int[] {36, w - GRIP - 8 - (w >= 160 ? 26 : 0)};
	}

	private static void drawBar(OrbitGraphics graphics, Font font, HudComponent component, @Nullable WebPage page, int mouseX, int mouseY, int w, int h) {
		int y = h - BAR;
		WebPage.Media media = page == null ? WebPage.Media.NONE : page.media();
		int color = !media.any() ? Theme.FAINT : Theme.inside(mouseX, mouseY, 4, y + 1, 14, 14) ? Theme.TEXT : Theme.MUTED;
		if (media.playing()) {
			graphics.fill(8, y + 4, 10, y + 12, color);
			graphics.fill(12, y + 4, 14, y + 12, color);
		} else {
			Theme.icon(graphics, "play", 7, y + 4, color);
		}
		float volume = Browser.volume();
		int speaker = Theme.inside(mouseX, mouseY, 19, y + 1, 14, 14) ? Theme.TEXT : volume == 0 ? Theme.FAINT : Theme.MUTED;
		Theme.icon(graphics, "speaker", 22, y + 4, speaker);
		if (volume == 0) {
			// Crossed out.
			for (int i = 0; i < 9; i++) {
				graphics.fill(22 + i, y + 4 + i, 23 + i, y + 5 + i, Theme.TEXT);
			}
		}
		int[] line = slider(component);
		int at = line[0] + Math.round((line[1] - line[0]) * volume);
		boolean hot = drag == Drag.VOLUME || Theme.inside(mouseX, mouseY, line[0] - 3, y + 2, line[1] - line[0] + 6, 12);
		graphics.fill(line[0], y + 7, line[1], y + 9, Theme.BORDER_LIGHT);
		graphics.fill(line[0], y + 7, at, y + 9, 0xFF000000 | component.accent);
		graphics.fill(at - 1, y + 4, at + 2, y + 12, hot ? Theme.TEXT : Theme.MUTED);
		if (w >= 160) {
			graphics.text(font, Math.round(volume * 100) + "%", line[1] + 5, y + 4, Theme.MUTED, false);
		}
		int gx = w - GRIP;
		int gy = h - GRIP;
		int grip = drag == Drag.RESIZE || Theme.inside(mouseX, mouseY, gx - 1, gy - 1, GRIP + 1, GRIP + 1) ? Theme.TEXT : Theme.FAINT;
		for (int row = 0; row < 3; row++) {
			for (int column = 2 - row; column < 3; column++) {
				graphics.fill(gx + column * 2, gy + row * 2, gx + column * 2 + 1, gy + row * 2 + 1, grip);
			}
		}
	}

	// ---------------------------------------------------------------- the mouse

	/** What is being dragged follows the mouse, and the page hears where the mouse is. */
	private static void follow(HudComponent component, int mouseX, int mouseY) {
		int screenW = Minecraft.getInstance().getWindow().getGuiScaledWidth();
		int screenH = Minecraft.getInstance().getWindow().getGuiScaledHeight();
		int x = x(component);
		int y = y(component);
		switch (drag) {
			case MOVE -> HudLayout.move(component, mouseX - dragX - x, mouseY - dragY - y, screenW, screenH);
			case RESIZE -> {
				float scale = component.scale;
				component.browserW = Clamp.clamp(Math.round((mouseX - x + dragX) / scale), MIN_W, Clamp.clamp(Math.round((screenW - x) / scale), MIN_W, 800));
				component.browserH = Clamp.clamp(Math.round((mouseY - y + dragY) / scale), MIN_H, Clamp.clamp(Math.round((screenH - y) / scale), MIN_H, 600));
				if (!HudLayout.linked(component)) {
					component.place(x, y, screenW, screenH);
				}
			}
			case VOLUME -> slide(component, localX(component, mouseX));
			default -> {
				WebPage page = Browser.tab().page;
				if (page != null) {
					View view = view(component, page);
					double lx = localX(component, mouseX);
					double ly = localY(component, mouseY);
					if (drag == Drag.PAGE || inside(view.to, lx, ly)) {
						page.mouseMoved(pageX(view, lx), pageY(view, ly));
					}
				}
			}
		}
	}

	private static boolean inside(int[] box, double x, double y) {
		return x >= box[0] && y >= box[1] && x < box[0] + box[2] && y < box[1] + box[3];
	}

	private static void slide(HudComponent component, double x) {
		int[] line = slider(component);
		Browser.setVolume((float) ((x - line[0]) / Math.max(1, line[1] - line[0])));
	}

	private static boolean over(@Nullable HudComponent component, Screen screen, double mouseX, double mouseY) {
		return component != null && interactive(screen, component)
			&& inside(new int[] {0, 0, component.width(), component.height()}, localX(component, mouseX), localY(component, mouseY));
	}

	private static boolean click(Screen screen, double mouseX, double mouseY) {
		HudComponent component = component();
		WebPage page = Browser.tab().page;
		if (!over(component, screen, mouseX, mouseY) || page == null) {
			return false;
		}
		double x = localX(component, mouseX);
		double y = localY(component, mouseY);
		int w = component.width();
		int h = component.height();
		if (y < TITLE) {
			if (x >= w - 17) {
				// Hidden, with what plays paused: the browser shows it again.
				component.hidden = true;
				page.play(false);
				HudLayout.save();
			} else if (x >= w - 34) {
				Browser.open(screen instanceof ChatScreen ? null : screen);
			} else {
				drag = Drag.MOVE;
				dragX = (int) mouseX - x(component);
				dragY = (int) mouseY - y(component);
			}
		} else if (y < h - BAR) {
			View view = view(component, page);
			if (page.error() != null) {
				page.reload();
			} else if (inside(view.to, x, y)) {
				drag = Drag.PAGE;
				page.setFocused(true);
				page.mouseMoved(pageX(view, x), pageY(view, y));
				page.leftButton(true, pageX(view, x), pageY(view, y));
			}
		} else if (x >= w - GRIP - 1 && y >= h - GRIP - 1) {
			drag = Drag.RESIZE;
			dragX = x(component) + component.scaledWidth() - (int) mouseX;
			dragY = y(component) + component.scaledHeight() - (int) mouseY;
		} else if (x < 19) {
			if (page.media().any()) {
				page.play(page.media().paused());
			}
		} else if (x < 33) {
			if (Browser.volume() > 0) {
				unmuted = Browser.volume();
				Browser.setVolume(0);
			} else {
				Browser.setVolume(unmuted);
			}
		} else if (x <= slider(component)[1] + 3) {
			drag = Drag.VOLUME;
			slide(component, x);
		}
		return true;
	}

	private static boolean release(double mouseX, double mouseY) {
		Drag was = drag;
		drag = Drag.NONE;
		HudComponent component = component();
		if (component != null && (was == Drag.MOVE || was == Drag.RESIZE)) {
			HudLayout.save();
		} else if (component != null && was == Drag.PAGE && Browser.tab().page != null) {
			WebPage page = Browser.tab().page;
			View view = view(component, page);
			page.leftButton(false, pageX(view, localX(component, mouseX)), pageY(view, localY(component, mouseY)));
			page.setFocused(false);
		}
		return was != Drag.NONE;
	}

	private static boolean scroll(Screen screen, double mouseX, double mouseY, double amount) {
		HudComponent component = component();
		WebPage page = Browser.tab().page;
		if (!over(component, screen, mouseX, mouseY) || page == null) {
			return false;
		}
		double x = localX(component, mouseX);
		double y = localY(component, mouseY);
		View view = view(component, page);
		if (view.video || y >= component.height() - BAR) {
			// (Scrolling the page would take the video away.)
			Browser.setVolume(Math.round((Browser.volume() + Math.signum(amount) * 0.05) * 100) / 100F);
		} else if (inside(view.to, x, y)) {
			page.scrolled(pageX(view, x), pageY(view, y), amount);
		}
		return true;
	}
}
