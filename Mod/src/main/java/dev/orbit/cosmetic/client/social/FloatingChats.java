package dev.orbit.cosmetic.client.social;

import dev.orbit.cosmetic.common.util.Lists;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.video.PrivateOverlay;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.hud.HudComponent;
import dev.orbit.cosmetic.client.hud.HudLayout;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Conversations over the game (only in a world), each a chat component of the HUD: placed, scaled, linked and layered
 * like any other. In gameplay they are drawn with the components and hide after 30 seconds without news; with the chat
 * or the pause menu open they can be moved (title bar), scaled (bottom right corner), scrolled and typed in (the
 * message box). "–" hides one until the next message or until it is clicked (the pause menu shows hidden ones
 * see-through; a click on the title bar shows one again), "×" removes it.
 */
public final class FloatingChats {
	static final int TITLE = 16;
	static final int INPUT = 14;
	public static final int MIN_W = 130;
	public static final int MIN_H = 90;
	private static final int GRIP = 7;
	private static final long AUTO_HIDE_MS = 30_000;
	/** The default accent: the player's own bubbles and the bar on the window's left. */
	public static final int DEFAULT_ACCENT = 0xB81B1B;
	private static final int THEIRS = 0xFF34343C;

	/** What a chat component has beside its place and looks: how far it is scrolled, when it last had news. */
	public static final class Window {
		final HudComponent component;
		final UUID friend;
		final String name;
		/** Hidden with "–" until a new message. */
		boolean hidden;
		long active;
		int scroll;
		int maxScroll;
		@Nullable String lastId;

		public Window(HudComponent component, UUID friend, String name, @Nullable String lastId) {
			this.component = component;
			this.friend = friend;
			this.name = name;
			this.lastId = lastId;
		}

		public UUID friend() {
			return friend;
		}

		public String name() {
			return name;
		}

		public @Nullable String lastId() {
			return lastId;
		}

		boolean canWrite() {
			return !Social.isOrbit(friend);
		}

		// In its own pixels, from its top left corner.

		int w() {
			return component.width();
		}

		int h() {
			return component.height();
		}

		int inputX() {
			return 4;
		}

		int inputY() {
			return h() - INPUT - 4;
		}

		int inputW() {
			return w() - 8 - GRIP;
		}

		// On the screen.

		int x() {
			return component.x(Minecraft.getInstance().getWindow().getGuiScaledWidth());
		}

		int y() {
			return component.y(Minecraft.getInstance().getWindow().getGuiScaledHeight());
		}

		float scale() {
			return component.scale;
		}

		/** The mouse in the window's own pixels. */
		int localX(double mouseX) {
			return (int) Math.floor((mouseX - x()) / scale());
		}

		int localY(double mouseY) {
			return (int) Math.floor((mouseY - y()) / scale());
		}
	}

	private static @Nullable Window dragging;
	private static boolean resizing;
	private static int dragX;
	private static int dragY;

	private FloatingChats() {
	}

	/** Whether a conversation can be popped out now: in a world. */
	public static boolean available() {
		return Minecraft.getInstance().level != null;
	}

	/** Adds a conversation's component (or shows the one there is again). */
	public static @Nullable HudComponent open(UUID friend, String name) {
		Window window = find(friend);
		if (window == null) {
			Minecraft minecraft = Minecraft.getInstance();
			int screenW = minecraft.getWindow().getGuiScaledWidth();
			int screenH = minecraft.getWindow().getGuiScaledHeight();
			int offset = windows().size() % 5 * 14;
			HudComponent component = HudLayout.add(HudComponent.Type.CHAT, screenW, screenH);
			if (!HudLayout.components().contains(component)) {
				// No room for more components.
				return null;
			}
			List<Social.Entry> chat = OrbitClient.get().social().chat(friend);
			component.chat = window = new Window(component, friend, name, chat.isEmpty() ? null : Lists.last(chat).id());
			component.place(Math.max(0, screenW - component.scaledWidth() - 8 - offset), 30 + offset, screenW, screenH);
		}
		window.component.hidden = false;
		window.hidden = false;
		window.active = System.currentTimeMillis();
		HudLayout.save();
		return window.component;
	}

	/** The chat components' windows, the last drawn on top. */
	static List<Window> windows() {
		List<Window> windows = new ArrayList<>();
		for (HudComponent component : HudLayout.components()) {
			if (component.chat != null) {
				windows.add(component.chat);
			}
		}
		return windows;
	}

	/** The ones that can show now: not hidden as a component. */
	private static List<Window> usable() {
		List<Window> windows = windows();
		windows.removeIf(window -> window.component.hidden || HudLayout.allHidden());
		return windows;
	}

	/** True when this conversation's component shows its new messages (so no popup is needed). */
	public static boolean has(UUID friend) {
		Window window = available() ? find(friend) : null;
		return window != null && !window.component.hidden && !HudLayout.allHidden();
	}

	static @Nullable Window find(UUID friend) {
		return windows().stream().filter(window -> window.friend.equals(friend)).findFirst().orElse(null);
	}

	static boolean exists(Window window) {
		return windows().contains(window);
	}

	/** The screens the windows can be used over: the chat, the pause menu and the message box. */
	public static boolean interactive(@Nullable Screen screen) {
		return available() && (screen instanceof ChatScreen || screen instanceof PauseScreen || screen instanceof FloatingChatInput);
	}

	public static void register() {
		OrbitPlatform.onScreenOpened((screen, hooks) -> {
			// A new screen ends any drag (its button release goes to the new screen).
			dragging = null;
			if (!interactive(screen)) {
				return;
			}
			if (screen instanceof PauseScreen) {
				long now = System.currentTimeMillis();
				for (Window window : windows()) {
					window.active = now;
				}
			}
			if (!(screen instanceof FloatingChatInput)) {
				// The message box draws the windows itself, under its text field.
				hooks.afterDraw((graphics, mouseX, mouseY, partialTick) -> PrivateOverlay.draw(graphics, later -> draw(later, mouseX, mouseY)));
			}
			hooks.onClick((x, y) -> click(screen, x, y));
			hooks.onRelease((x, y) -> {
				boolean was = dragging != null;
				dragging = null;
				if (was) {
					HudLayout.save();
				}
				return was;
			});
			hooks.onScroll((x, y, amount) -> scroll(x, y, amount));
		});
	}

	private static boolean shown(Window window, boolean interactive, long now) {
		return !window.hidden && (interactive || !window.component.autoHide || now - window.active < AUTO_HIDE_MS);
	}

	/** Whether a chat component shows while playing. */
	public static boolean shows(Window window) {
		return available() && shown(window, false, System.currentTimeMillis());
	}

	/** Every tick: a window with news shows again. */
	public static void tick() {
		if (!available()) {
			return;
		}
		Social social = OrbitClient.get().social();
		for (Window window : windows()) {
			List<Social.Entry> chat = social.chat(window.friend);
			String last = chat.isEmpty() ? null : Lists.last(chat).id();
			if (last != null && !last.equals(window.lastId)) {
				window.lastId = last;
				window.hidden = false;
				window.active = System.currentTimeMillis();
				window.scroll = 0;
			}
		}
	}

	/** Hidden windows show see-through over the pause menu, where a click brings them back. */
	private static boolean ghosts() {
		return Compat.screen() instanceof PauseScreen;
	}

	/** Draws the windows over a screen they can be used in: hovers, drags and scaling follow the mouse. */
	static void draw(OrbitGraphics graphics, int mouseX, int mouseY) {
		long now = System.currentTimeMillis();
		follow(mouseX, mouseY, Minecraft.getInstance().getWindow().getGuiScaledWidth(), Minecraft.getInstance().getWindow().getGuiScaledHeight());
		for (Window window : usable()) {
			if (shown(window, true, now)) {
				graphics.layer();
				drawWindow(graphics, window, window.x(), window.y(), window.scale(), mouseX, mouseY, true);
			} else if (window.hidden && ghosts()) {
				graphics.layer();
				drawGhost(graphics, window, Theme.inside(mouseX, mouseY, window.x(), window.y(), window.component.scaledWidth(), Math.round(TITLE * window.scale())));
			}
		}
	}

	/** Draws a chat component at a place and scale, not used with the mouse (the HUD, the editor). */
	public static void drawComponent(OrbitGraphics graphics, Window window, int x, int y, float scale) {
		drawWindow(graphics, window, x, y, scale, -10_000, -10_000, false);
	}

	private static void drawWindow(OrbitGraphics graphics, Window window, int screenX, int screenY, float scale, int screenMouseX, int screenMouseY, boolean interactive) {
		Font font = Minecraft.getInstance().font;
		HudComponent component = window.component;
		List<Social.Entry> chat = OrbitClient.get().social().chat(window.friend);
		int mouseX = (int) Math.floor((screenMouseX - screenX) / scale);
		int mouseY = (int) Math.floor((screenMouseY - screenY) / scale);
		int x = 0;
		int y = 0;
		int w = window.w();
		int h = window.h();
		int accent = 0xFF000000 | component.accent;
		int textColor = 0xFF000000 | component.color;
		graphics.push();
		graphics.translate(screenX, screenY);
		graphics.scale(scale, scale);
		if (component.background || interactive) {
			Theme.panel(graphics, x, y, w, h, interactive ? Theme.PANEL : 0xE81C1C20);
			graphics.fill(x, y, x + 2, y + h, accent);
		}
		// Title bar, like the update window's: face and name, then minimize and close.
		graphics.fill(x + 1, y + TITLE - 1, x + w - 1, y + TITLE, Theme.BORDER);
		SocialPopups.face(graphics, window.friend, window.name, x + 4, y + 3, 10);
		graphics.text(font, Theme.clip(font, Component.literal(window.name), w - 56), x + 18, y + 4, textColor, false);
		int minimizeX = x + w - 34;
		int closeX = x + w - 17;
		boolean minimizeHot = Theme.inside(mouseX, mouseY, minimizeX, y + 1, 16, TITLE - 2);
		boolean closeHot = Theme.inside(mouseX, mouseY, closeX, y + 1, 16, TITLE - 2);
		if (minimizeHot) {
			graphics.fill(minimizeX, y + 1, minimizeX + 16, y + TITLE - 1, Theme.PANEL_HOVER);
		}
		graphics.fill(minimizeX + 5, y + 8, minimizeX + 11, y + 9, minimizeHot ? Theme.TEXT : Theme.MUTED);
		if (closeHot) {
			graphics.fill(closeX, y + 1, closeX + 16, y + TITLE - 1, Theme.RED_DARK);
		}
		Theme.icon(graphics, "close", closeX + 4, y + 3, closeHot ? Theme.TEXT : Theme.MUTED);

		graphics.pop();

		// The messages, newest at the bottom. What is cut off is in screen pixels.
		int top = y + TITLE + 2;
		int bottom = window.canWrite() ? window.inputY() - 3 : y + h - 4;
		int bubbleMax = Math.max(40, (w - 12) * 4 / 5);
		UUID me = OrbitClient.get().social().me();
		graphics.enableScissor(screenX + Math.round(scale), screenY + Math.round(top * scale), screenX + Math.round((w - 1) * scale), screenY + Math.round(bottom * scale));
		graphics.push();
		graphics.translate(screenX, screenY);
		graphics.scale(scale, scale);
		int cy = bottom - 2 + window.scroll;
		int height = 0;
		for (int i = chat.size() - 1; i >= 0; i--) {
			Social.Entry entry = chat.get(i);
			boolean mine = me != null && entry.mine(me);
			List<Part> parts = parts(entry);
			for (int p = parts.size() - 1; p >= 0; p--) {
				Part part = parts.get(p);
				Component text = part.text();
				boolean grey = part.grey();
				int emojis = grey ? 0 : dev.orbit.cosmetic.common.emoji.Emojis.onlyEmojis(text.getString());
				// Only emojis: large, without a bubble.
				boolean large = emojis > 0 && emojis <= 8 && font.width(text) * 2 <= bubbleMax;
				List<FormattedCharSequence> lines = font.split(grey ? text.copy().withStyle(ChatFormatting.ITALIC) : text, bubbleMax - 8);
				int bw = 8;
				for (FormattedCharSequence line : lines) {
					bw = Math.max(bw, font.width(line) + 8);
				}
				int bh = large ? 20 : lines.size() * 9 + 5;
				bw = large ? font.width(text) * 2 + 2 : bw;
				int gap = p == parts.size() - 1 ? 4 : 2;
				cy -= bh + gap;
				height += bh + gap;
				if (cy > bottom || cy + bh < top) {
					continue;
				}
				int bx = mine ? x + w - 6 - bw : x + 6;
				if (entry.encrypted() && !entry.deleted()) {
					// End-to-end encrypted: the dashed outline of the Social screen.
					Theme.dashed(graphics, bx - 2, cy - 2, bw + 4, bh + 4, 0xFFB0B0BA);
				}
				if (large) {
					graphics.push();
					graphics.translate(bx + 1, cy);
					graphics.scale(2, 2);
					graphics.text(font, text, 0, 1, 0xFFFFFFFF, false);
					graphics.pop();
				} else {
					Theme.bubble(graphics, bx, cy, bw, bh, grey ? THEIRS : mine ? accent : THEIRS, 1, mine);
				}
				int ly = cy + 3;
				for (FormattedCharSequence line : large ? List.<FormattedCharSequence>of() : lines) {
					graphics.text(font, line, bx + 4, ly, grey ? Theme.MUTED : textColor, false);
					ly += 9;
				}
				if (entry.edited() && !entry.deleted() && p == 0) {
					Component edited = Component.translatable("orbit_cosmetic.social.edited").withStyle(ChatFormatting.ITALIC);
					int ex = mine ? bx - 4 - font.width(edited) : bx + bw + 4;
					graphics.text(font, edited, ex, cy + bh - 9, Theme.FAINT, false);
				}
			}
		}
		graphics.pop();
		graphics.disableScissor();
		graphics.push();
		graphics.translate(screenX, screenY);
		graphics.scale(scale, scale);
		window.maxScroll = Math.max(0, height - (bottom - top) + 4);
		window.scroll = Clamp.clamp(window.scroll, 0, window.maxScroll);
		if (chat.isEmpty()) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.social.say_hi").withStyle(ChatFormatting.GRAY), x + w / 2, (top + bottom) / 2 - 4, Theme.TEXT);
		}

		if (!component.background && !interactive) {
			// Only the messages float over the game.
			graphics.pop();
			return;
		}
		// The message box (typed in on its own small screen) and the corner that scales.
		if (window.canWrite()) {
			boolean typing = Compat.screen() instanceof FloatingChatInput input && input.window() == window;
			boolean hot = Theme.inside(mouseX, mouseY, window.inputX(), window.inputY(), window.inputW(), INPUT);
			Theme.panel(graphics, window.inputX(), window.inputY(), window.inputW(), INPUT, Theme.PANEL_2);
			if (typing || hot) {
				graphics.outline(window.inputX(), window.inputY(), window.inputW(), INPUT, Theme.BORDER_LIGHT);
			}
			if (!typing) {
				Component hint = Component.translatable("orbit_cosmetic.social.message_to", window.name).withStyle(ChatFormatting.DARK_GRAY);
				graphics.text(font, Theme.clip(font, hint, window.inputW() - 8), window.inputX() + 4, window.inputY() + 3, Theme.TEXT, false);
			}
		}
		int gx = x + w - GRIP;
		int gy = y + h - GRIP;
		int grip = Theme.inside(mouseX, mouseY, gx - 1, gy - 1, GRIP + 1, GRIP + 1) || dragging == window && resizing ? Theme.TEXT : Theme.FAINT;
		for (int i = 0; i < 3; i++) {
			graphics.fill(gx + 4 - i * 2, gy + 4, gx + 5 - i * 2, gy + 5, grip);
			if (i > 0) {
				graphics.fill(gx + 4, gy + 4 - i * 2, gx + 5, gy + 5 - i * 2, grip);
			}
		}
		graphics.fill(gx + 2, gy + 2, gx + 3, gy + 3, grip);
		graphics.pop();
	}

	/** Moves or scales the window being dragged to the mouse (until the button is released). */
	static void follow(int mouseX, int mouseY, int screenW, int screenH) {
		Window window = dragging;
		if (window == null || !exists(window)) {
			dragging = null;
			return;
		}
		HudComponent component = window.component;
		if (resizing) {
			float factor = Math.max((mouseX - window.x() + dragX) / (float) window.w(), (mouseY - window.y() + dragY) / (float) window.h());
			float scale = Math.round(factor * 20) / 20F;
			int[] at = {window.x(), window.y()};
			component.scale = Clamp.clamp(scale, HudComponent.MIN_SCALE, HudComponent.MAX_SCALE);
			if (!HudLayout.linked(component)) {
				component.place(at[0], at[1], screenW, screenH);
			}
		} else {
			HudLayout.move(component, mouseX - dragX - window.x(), mouseY - dragY - window.y(), screenW, screenH);
		}
		window.active = System.currentTimeMillis();
	}

	/** A hidden window over the pause menu: see-through, its outline and name only. */
	private static void drawGhost(OrbitGraphics graphics, Window window, boolean hovered) {
		Font font = Minecraft.getInstance().font;
		int w = window.w();
		int h = window.h();
		graphics.push();
		graphics.translate(window.x(), window.y());
		graphics.scale(window.scale(), window.scale());
		graphics.fill(0, 0, w, h, hovered ? 0x501C1C20 : 0x281C1C20);
		graphics.fill(0, 0, w, TITLE, hovered ? 0x701C1C20 : 0x401C1C20);
		Theme.dashed(graphics, 0, 0, w, h, hovered ? 0xA0ECECEF : 0x50ECECEF);
		Component show = Component.translatable("orbit_cosmetic.social.floating.show");
		int showW = hovered ? font.width(show) + 8 : 0;
		graphics.text(font, Theme.clip(font, Component.literal(window.name), w - 12 - showW), 6, 4, hovered ? 0xC0ECECEF : 0x70ECECEF, false);
		if (hovered) {
			graphics.text(font, show, w - showW, 4, 0xC0A3A3AD, false);
		}
		graphics.pop();
	}

	/** One bubble of a message: its text, or a grey line for what cannot show here. */
	private record Part(Component text, boolean grey) {
	}

	/**
	 * A message as the window shows it: its text, then a grey "*sent a screenshot*" (or cosmetic, emote, body part,
	 * invite) in place of what only the Social screen shows.
	 */
	private static List<Part> parts(Social.Entry entry) {
		if (entry.deleted()) {
			return List.of(new Part(Component.translatable("orbit_cosmetic.social.deleted"), true));
		}
		JsonObject content = entry.content();
		if (content == null) {
			return List.of(new Part(Component.translatable("orbit_cosmetic.social.unreadable"), true));
		}
		List<Part> parts = new ArrayList<>();
		String text = content.has("text") ? content.get("text").getAsString().strip() : "";
		if (!text.isEmpty()) {
			parts.add(new Part(Component.literal(dev.orbit.cosmetic.client.chat.EmojiText.display(text)), false));
		}
		if (content.has("image")) {
			parts.add(new Part(Component.translatable("orbit_cosmetic.social.sent.screenshot"), true));
		}
		if (content.has("video")) {
			parts.add(new Part(Component.translatable("orbit_cosmetic.social.sent.video"), true));
		}
		if (content.get("cosmetic") instanceof JsonObject cosmetic) {
			String kind = cosmetic.has("kind") ? cosmetic.get("kind").getAsString() : "cosmetic";
			parts.add(new Part(Component.translatable("orbit_cosmetic.social.sent." + (kind.equals("emote") ? "emote" : kind.equals("bodypart") ? "body_part" : "cosmetic")), true));
		}
		if (content.has("invite")) {
			parts.add(new Part(Component.translatable("orbit_cosmetic.social.sent.invite"), true));
		}
		if (content.has("party")) {
			parts.add(new Part(Component.translatable("orbit_cosmetic.social.sent.party"), true));
		}
		if (parts.isEmpty()) {
			parts.add(new Part(Component.literal(Social.preview(content)), false));
		}
		return parts;
	}

	private static @Nullable Window windowAt(double mouseX, double mouseY) {
		long now = System.currentTimeMillis();
		boolean ghosts = ghosts();
		List<Window> windows = usable();
		for (int i = windows.size() - 1; i >= 0; i--) {
			Window window = windows.get(i);
			int x = window.localX(mouseX);
			int y = window.localY(mouseY);
			// A see-through hidden window only takes clicks on its title bar: the menu under it stays usable.
			boolean ghost = window.hidden && ghosts && Theme.inside(x, y, 0, 0, window.w(), TITLE);
			if (ghost || shown(window, true, now) && Theme.inside(x, y, 0, 0, window.w(), window.h())) {
				return window;
			}
		}
		return null;
	}

	/** A click over the chat or pause menu: true when a window used it. */
	private static boolean click(Screen screen, double mouseX, double mouseY) {
		if (screen instanceof FloatingChatInput && dev.orbit.cosmetic.client.chat.EmojiInput.at(mouseX, mouseY) != null) {
			return false; // an offered emoji, over the window: the text field's
		}
		Window window = windowAt(mouseX, mouseY);
		if (window == null) {
			return false;
		}
		window.active = System.currentTimeMillis();
		if (window.hidden) {
			// A see-through hidden window: a click brings it back.
			window.hidden = false;
			return true;
		}
		int x = window.localX(mouseX);
		int y = window.localY(mouseY);
		if (Theme.inside(x, y, window.w() - 17, 1, 16, TITLE - 2)) {
			HudLayout.removeAlone(window.component, Minecraft.getInstance().getWindow().getGuiScaledWidth(), Minecraft.getInstance().getWindow().getGuiScaledHeight());
			closeInput(screen, window);
		} else if (Theme.inside(x, y, window.w() - 34, 1, 16, TITLE - 2)) {
			window.hidden = true;
			closeInput(screen, window);
		} else if (y < TITLE) {
			dragging = window;
			resizing = false;
			dragX = (int) mouseX - window.x();
			dragY = (int) mouseY - window.y();
		} else if (x >= window.w() - GRIP - 1 && y >= window.h() - GRIP - 1) {
			dragging = window;
			resizing = true;
			dragX = window.x() + window.component.scaledWidth() - (int) mouseX;
			dragY = window.y() + window.component.scaledHeight() - (int) mouseY;
		} else if (window.canWrite() && Theme.inside(x, y, window.inputX(), window.inputY(), window.inputW(), INPUT)) {
			if (screen instanceof FloatingChatInput input && input.window() == window) {
				return false;
			}
			Screen back = screen instanceof FloatingChatInput input ? input.parent() : screen instanceof ChatScreen ? null : screen;
			Compat.setScreen(new FloatingChatInput(window, back));
		}
		return true;
	}

	private static void closeInput(Screen screen, Window window) {
		if (screen instanceof FloatingChatInput input && input.window() == window) {
			input.onClose();
		}
	}

	private static boolean scroll(double mouseX, double mouseY, double amount) {
		Window window = windowAt(mouseX, mouseY);
		if (window == null || window.hidden) {
			return false;
		}
		window.scroll = Clamp.clamp(window.scroll + (int) Math.round(amount * 12), 0, window.maxScroll);
		window.active = System.currentTimeMillis();
		return true;
	}
}
