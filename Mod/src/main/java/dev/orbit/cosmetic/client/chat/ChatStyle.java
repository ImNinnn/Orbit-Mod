package dev.orbit.cosmetic.client.chat;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.OrbitKeys;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.hud.HudComponent;
import dev.orbit.cosmetic.client.hud.HudLayout;
import dev.orbit.cosmetic.client.mixin.ChatComponentAccessor;
import dev.orbit.cosmetic.client.social.SocialPopups;
import dev.orbit.cosmetic.common.chat.ChatLine;
import dev.orbit.cosmetic.common.emoji.Emojis;
import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The game's chat in the look of Orbit's chats, while the HUD has the chat style component: players' messages in
 * bubbles (the own ones on the right), everything else in the middle like a separator. It stands where the game's chat
 * does, with its width, height, scale, opacity and fading, and links in it work as they do there.
 */
public final class ChatStyle {
	private static final int THEIRS = 0x34343C;

	/** A message as it is laid out. */
	private static final class Laid {
		@Nullable ChatLine line;
		boolean mine;
		int emojis;
		@Nullable Component heading;
		List<FormattedCharSequence> text = List.of();
		int width;
	}

	/** A line of text as drawn, for clicks: its place and scale on the screen. */
	private record Hit(FormattedCharSequence text, float x, float y, float scale) {
	}

	private static final Map<GuiMessage, Laid> LAID = new IdentityHashMap<>();
	private static final List<Hit> HITS = new ArrayList<>();
	private static int laidFor;
	private static int scroll;
	private static int total;

	private ChatStyle() {
	}

	/** The component that styles the chat, or null. */
	public static @Nullable HudComponent component() {
		if (HudLayout.allHidden() || Minecraft.getInstance().level == null) {
			return null;
		}
		for (HudComponent component : HudLayout.components()) {
			if (component.type == HudComponent.Type.CHAT_STYLE) {
				return component.hidden ? null : component;
			}
		}
		return null;
	}

	public static boolean active() {
		return component() != null;
	}

	private static boolean focused() {
		return Compat.screen() instanceof ChatScreen || OrbitKeys.peekingChat();
	}

	private static float scale() {
		return Minecraft.getInstance().options.chatScale().get().floatValue();
	}

	/** Its size in its own pixels. */
	public static int width() {
		return (int) Math.ceil(ChatComponent.getWidth(Minecraft.getInstance().options.chatWidth().get()) / Math.max(0.1F, scale()));
	}

	private static int height(boolean focused) {
		var options = Minecraft.getInstance().options;
		return (int) (ChatComponent.getHeight(focused ? options.chatHeightFocused().get() : options.chatHeightUnfocused().get()) / 1F);
	}

	/** Where it stands on the screen: {left, top, width, height}. */
	public static int[] bounds(int screenWidth, int screenHeight) {
		float scale = scale();
		int h = Math.round(height(true) * scale);
		return new int[] {0, screenHeight - 40 - h, Math.round((width() + 8) * scale), h};
	}

	public static void scroll(int lines) {
		scroll = Clamp.clamp(scroll + lines * 9, 0, Math.max(0, total - height(true)));
	}

	public static void resetScroll() {
		scroll = 0;
	}

	private static Laid lay(GuiMessage message, Font font, int width) {
		Laid known = LAID.get(message);
		if (known != null) {
			return known;
		}
		Laid laid = new Laid();
		Component content = message.content();
		String plain = EmojiText.plain(content);
		ChatLine line = ChatLine.parse(plain, ChatBubbles::online);
		laid.line = line;
		if (line == null) {
			laid.text = font.split(content.copy().withStyle(content.getStyle().getColor() == null ? content.getStyle().withColor(Theme.MUTED & 0xFFFFFF) : content.getStyle()), width - 24);
		} else {
			Component body = EmojiText.part(content, line.textStart(), plain.length());
			laid.mine = ChatLines.isMine(content, line);
			laid.emojis = Emojis.onlyEmojis(plain.substring(line.textStart()));
			// What comes before the message, with its looks: titles and the name.
			// Without a head in front of it: one is drawn there already.
			String heading = line.heading();
			int skip = 0;
			while (skip < heading.length() && (heading.charAt(skip) == '\uFFFC' || heading.charAt(skip) == ' ')) {
				skip++;
			}
			int at = plain.indexOf(heading);
			laid.heading = at < 0 ? Component.literal(line.name()) : EmojiText.part(content, at + skip, at + heading.length());
			laid.text = font.split(body, Math.max(40, (width - 24) * 4 / 5));
		}
		laid.width = laid.text.stream().mapToInt(font::width).max().orElse(0);
		LAID.put(message, laid);
		if (LAID.size() > 400) {
			LAID.clear();
		}
		return laid;
	}

	private static boolean big(Laid laid) {
		return laid.emojis > 0 && laid.emojis <= 8 && laid.text.size() == 1;
	}

	private static boolean sameSpeaker(@Nullable Laid before, Laid laid) {
		return before != null && before.line != null && laid.line != null && before.mine == laid.mine && before.line.heading().equals(laid.line.heading());
	}

	private static int heightOf(Laid laid, boolean headed) {
		if (laid.line == null) {
			return laid.text.size() * 10 + 4;
		}
		return (headed ? 11 : 0) + (big(laid) ? 20 : laid.text.size() * 10 + 5) + 2;
	}

	/** Draws the chat; {@code ticks} is the game's clock its messages are marked with. */
	public static void draw(OrbitGraphics graphics, ChatComponent chat, int ticks, int mouseX, int mouseY) {
		HudComponent component = component();
		if (component == null) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Font font = minecraft.font;
		boolean focused = focused();
		float scale = scale();
		int width = width();
		int height = height(focused);
		if (laidFor != width) {
			LAID.clear();
			laidFor = width;
		}
		HITS.clear();
		int screenH = minecraft.getWindow().getGuiScaledHeight();
		float opacity = minecraft.options.chatOpacity().get().floatValue() * 0.9F + 0.1F;
		int bottom = (int) Math.floor((screenH - 40) / scale);
		List<GuiMessage> messages = ((ChatComponentAccessor) chat).orbit$messages();
		// Cut off above, in screen pixels.
		graphics.enableScissor(0, Math.round((bottom - height) * scale), Math.round((width + 12) * scale), Math.round((bottom + 2) * scale));
		graphics.push();
		graphics.scale(scale, scale);
		int shift = focused ? scroll : 0;
		int y = bottom + shift;
		int used = 0;
		for (int i = 0; i < messages.size(); i++) {
			GuiMessage message = messages.get(i);
			Laid laid = lay(message, font, width);
			Laid before = i + 1 < messages.size() ? lay(messages.get(i + 1), font, width) : null;
			boolean headed = laid.line != null && !laid.mine && !sameSpeaker(before, laid);
			int h = heightOf(laid, headed);
			used += h;
			y -= h;
			float alpha = focused ? 1 : fade(ticks - message.addedTime());
			if (alpha > 0.03F && y + h > bottom - height && y < bottom) {
				drawMessage(graphics, font, component, laid, headed, y, width, alpha * opacity, focused);
			} else if (y + h <= bottom - height && !focused) {
				break;
			}
		}
		if (focused) {
			total = used;
			scroll = Clamp.clamp(scroll, 0, Math.max(0, total - height));
			if (total > height) {
				int thumb = Math.max(8, height * height / total);
				int ty = bottom - thumb - (height - thumb) * scroll / Math.max(1, total - height);
				graphics.fill(width + 5, ty, width + 7, ty + thumb, 0x80A3A3AD);
			}
		}
		graphics.pop();
		graphics.disableScissor();
	}

	/** As the game's chat fades: after 10 seconds. */
	private static float fade(int age) {
		float t = Clamp.clamp((1 - age / 200F) * 10, 0F, 1F);
		return t * t;
	}

	private static void drawMessage(OrbitGraphics graphics, Font font, HudComponent component, Laid laid, boolean headed, int y, int width, float opacity, boolean focused) {
		int alpha = Clamp.clamp(Math.round(opacity * 255), 8, 255);
		if (laid.line == null) {
			// In the middle, with a rule on each side when it is one line.
			int ly = y + 2;
			if (component.background && laid.text.size() == 1 && laid.width < width - 40) {
				int gap = (width + 8 - laid.width) / 2;
				int rule = Theme.BORDER_LIGHT & 0xFFFFFF | alpha / 2 << 24;
				graphics.fill(4, ly + 4, gap - 4, ly + 5, rule);
				graphics.fill(gap + laid.width + 4, ly + 4, width + 4, ly + 5, rule);
			}
			for (FormattedCharSequence line : laid.text) {
				text(graphics, font, line, (width + 8 - font.width(line)) / 2, ly, 0xFFFFFF, alpha, focused, 1);
				ly += 10;
			}
			return;
		}
		int top = y;
		if (headed) {
			PlayerInfo info = laid.line.relayed() ? null : ChatBubbles.info(laid.line.name());
			if (info != null && alpha > 90) {
				SocialPopups.face(graphics, info.getProfile().id(), laid.line.name(), 6, top + 1, 8);
			}
			if (laid.heading != null) {
				graphics.text(font, Theme.clip(font, laid.heading, width - 20), info == null ? 7 : 17, top + 1, 0xA3A3AD | alpha << 24, true);
			}
			top += 11;
		}
		if (big(laid)) {
			// Only emojis: large, without a bubble.
			int x = laid.mine ? width + 4 - laid.width * 2 : 6;
			graphics.push();
			graphics.translate(x, top);
			graphics.scale(2, 2);
			text(graphics, font, laid.text.get(0), 0, 1, 0xFFFFFF, alpha, focused, 2);
			graphics.pop();
			return;
		}
		int w = laid.width + 10;
		int h = laid.text.size() * 10 + 5;
		int x = laid.mine ? width + 4 - w : 6;
		int fill = (laid.mine ? component.accent : THEIRS) | alpha * 225 / 255 << 24;
		Theme.bubble(graphics, x, top, w, h, fill, 1, laid.mine);
		int ly = top + 3;
		for (FormattedCharSequence line : laid.text) {
			text(graphics, font, line, x + 5, ly, component.color, alpha, focused, 1);
			ly += 10;
		}
	}

	private static void text(OrbitGraphics graphics, Font font, FormattedCharSequence text, int x, int y, int color, int alpha, boolean focused, int size) {
		if (focused) {
			float scale = scale();
			// Where it is on the screen: its own position, scaled (large emojis are moved by their pose).
			HITS.add(new Hit(text, graphics.originX() + x * scale * size, graphics.originY() + y * scale * size, scale * size));
		}
		graphics.hoverText(font, text, x, y, color | alpha << 24, focused && Compat.screen() instanceof ChatScreen);
	}

	/** Every line as drawn, for the game's own way of finding what is clicked. */
	public interface Lines {
		void line(FormattedCharSequence text, float x, float y, float scale);
	}

	public static void lines(Lines to) {
		HITS.forEach(hit -> to.line(hit.text(), hit.x(), hit.y(), hit.scale()));
	}

	//? if <1.21.11 {
	/*/^* The style of the text at a place on the screen (links, hover texts), or null. ^/
	public static @Nullable Style styleAt(double mouseX, double mouseY) {
		Font font = Minecraft.getInstance().font;
		for (Hit hit : HITS) {
			double x = (mouseX - hit.x()) / hit.scale();
			double y = (mouseY - hit.y()) / hit.scale();
			if (y >= -1 && y < 9 && x >= 0 && x < font.width(hit.text())) {
				return font.getSplitter().componentStyleAtWidth(hit.text(), (int) x);
			}
		}
		return null;
	}
	*///?}

	/** An example for the HUD editor. */
	public static void drawSample(OrbitGraphics graphics, Font font, HudComponent component, int w, int h) {
		Component[] others = {Component.translatable("orbit_cosmetic.hud.sample.joined")};
		int y = h - 17;
		String mine = Emojis.display("gg :tada:");
		int mw = font.width(mine) + 10;
		Theme.bubble(graphics, w - 4 - mw, y, mw, 15, 0xE0000000 | component.accent, 1, true);
		graphics.text(font, mine, w + 1 - mw, y + 3, 0xFFFFFFFF, false);
		y -= 18;
		String theirs = Component.translatable("orbit_cosmetic.hud.sample.message").getString();
		Theme.bubble(graphics, 6, y, font.width(theirs) + 10, 15, 0xE0000000 | THEIRS, 1, false);
		graphics.text(font, theirs, 11, y + 3, 0xFFECECEF, false);
		graphics.text(font, "Alex", 15, y - 10, Theme.MUTED, false);
		graphics.centeredText(font, others[0], w / 2, y - 26, Theme.MUTED);
	}
}
