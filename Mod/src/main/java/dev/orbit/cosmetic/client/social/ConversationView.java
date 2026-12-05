package dev.orbit.cosmetic.client.social;

import com.google.gson.JsonObject;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * A conversation's messages as bubbles, newest at the bottom: the player's own on the right in the accent colour,
 * the others' on the left (in a group, under the sender's name and face), what only the Social screen can show as a
 * grey line, and the time over messages that come after a pause. Drawn by the floating chat windows and the chat tabs.
 */
public final class ConversationView {
	private static final int THEIRS = 0xFF34343C;
	/** A pause this long between two messages puts the time over the second. */
	private static final double PAUSE_SECONDS = 30 * 60;

	private ConversationView() {
	}

	/** One bubble of a message: its text, or a grey line for what cannot show here. */
	private record Part(Component text, boolean grey) {
	}

	/**
	 * Draws the messages between {@code top} and {@code bottom} (in the pose's pixels, which are {@code scale} times
	 * screen pixels from {@code screenX, screenY}), {@code scroll} pixels up from the newest; how tall they all are.
	 */
	public static int draw(OrbitGraphics graphics, List<Social.Entry> chat, boolean group, int x, int top, int w, int bottom, int scroll, int accent, int textColor,
		int screenX, int screenY, float scale) {
		Font font = Minecraft.getInstance().font;
		int bubbleMax = Math.max(40, (w - 12) * 4 / 5);
		Social social = OrbitClient.get().social();
		UUID me = social.me();
		int left = x + 6 + (group ? 12 : 0);
		graphics.enableScissor(screenX + Math.round((x + 1) * scale), screenY + Math.round(top * scale), screenX + Math.round((x + w - 1) * scale), screenY + Math.round(bottom * scale));
		graphics.push();
		graphics.translate(screenX, screenY);
		graphics.scale(scale, scale);
		int cy = bottom - 2 + scroll;
		int height = 0;
		for (int i = chat.size() - 1; i >= 0; i--) {
			Social.Entry entry = chat.get(i);
			Social.Entry before = i > 0 ? chat.get(i - 1) : null;
			boolean mine = me != null && entry.mine(me);
			// A new speaker in a group: their name over it (their face beside its first bubble).
			boolean named = group && !mine && (before == null || !before.from().equals(entry.from()) || entry.at() - before.at() >= PAUSE_SECONDS);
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
				int bx = mine ? x + w - 6 - bw : left;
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
				if (named && p == 0) {
					SocialPopups.face(graphics, entry.from(), social.nameOf(entry.from()), x + 5, cy + 1, 8);
				}
			}
			if (named) {
				cy -= 10;
				height += 10;
				if (cy + 9 > top && cy < bottom) {
					graphics.text(font, Theme.clip(font, Component.literal(social.nameOf(entry.from())), w - 30), left + 1, cy + 1, Theme.MUTED, false);
				}
			}
			if (before == null || entry.at() - before.at() >= PAUSE_SECONDS) {
				cy -= 14;
				height += 14;
				if (cy + 12 > top && cy < bottom) {
					graphics.centeredText(font, Component.literal(when(entry.at())), x + w / 2, cy + 3, Theme.FAINT);
				}
			}
		}
		graphics.pop();
		graphics.disableScissor();
		return height;
	}

	/** A message's time as a separator says it: "9:08 PM" today, "Saturday 9:08 PM" this week, a date before. */
	static String when(double at) {
		ZonedDateTime time = Instant.ofEpochMilli((long) (at * 1000)).atZone(ZoneId.systemDefault());
		LocalDate today = LocalDate.now();
		Locale locale = Locale.getDefault();
		String clock = time.format(DateTimeFormatter.ofPattern("h:mm a", locale));
		LocalDate day = time.toLocalDate();
		if (day.equals(today)) {
			return clock;
		}
		if (day.isAfter(today.minusDays(7))) {
			return time.getDayOfWeek().getDisplayName(TextStyle.FULL, locale) + " " + clock;
		}
		return time.format(DateTimeFormatter.ofPattern("MMM d, yyyy", locale)) + " " + clock;
	}

	/** How long ago, shortly: "now", "5m", "7h", "3d", "2w". */
	public static String ago(double at) {
		long seconds = Math.max(0, (long) (System.currentTimeMillis() / 1000.0 - at));
		if (seconds < 60) {
			return Component.translatable("orbit_cosmetic.chat_tabs.now").getString();
		}
		if (seconds < 3600) {
			return seconds / 60 + "m";
		}
		if (seconds < 86_400) {
			return seconds / 3600 + "h";
		}
		if (seconds < 7 * 86_400) {
			return seconds / 86_400 + "d";
		}
		return seconds / (7 * 86_400) + "w";
	}

	/**
	 * A message as bubbles: its text, then a grey "*sent a screenshot*" (or cosmetic, emote, body part, invite) in
	 * place of what only the Social screen shows.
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

	/** A message on one line, as a list shows it: its text, or what it holds. */
	public static String preview(Social.Entry entry) {
		if (entry.deleted()) {
			return Component.translatable("orbit_cosmetic.social.deleted").getString();
		}
		JsonObject content = entry.content();
		if (content == null) {
			return Component.translatable("orbit_cosmetic.social.unreadable").getString();
		}
		return dev.orbit.cosmetic.client.chat.EmojiText.display(Social.preview(content));
	}
}
