package dev.orbit.cosmetic.client.chat;

import dev.orbit.cosmetic.common.chat.ChatLine;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Which lines of the chat the player wrote. A line with their name is not enough (a bridge from Discord or a plugin
 * may write one): it has to come soon after a message they sent, with its text (or most of its words:
 * servers may change some).
 */
public final class ChatLines {
	private static final long SOON_MS = 15_000;
	private static final long CHANGED_MS = 2_500;
	private static final int KEPT = 200;

	private static final class Sent {
		final String text;
		final long at = System.currentTimeMillis();
		boolean seen;

		Sent(String text) {
			this.text = text;
		}
	}

	/** A line as it arrived, and whether it is the player's. */
	private record Known(Component line, boolean mine) {
	}

	private static final ArrayDeque<Sent> SENT = new ArrayDeque<>();
	private static final ArrayDeque<Known> KNOWN = new ArrayDeque<>();

	private ChatLines() {
	}

	/** The player sent a chat message. */
	public static void sent(String message) {
		SENT.addFirst(new Sent(bare(message)));
		while (SENT.size() > 8) {
			SENT.removeLast();
		}
	}

	/** The player sent a command (without its slash): what is written with a message command counts as a message. */
	public static void sentCommand(String command) {
		if (EmojiInput.isMessageCommand("/" + command)) {
			sent(command.substring(command.indexOf(' ') + 1));
		}
	}

	/** Colour codes, capitals and spaces aside, with emojis as they are shown. */
	private static String bare(String text) {
		return EmojiText.display(text).replaceAll("\u00A7.", "").strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	static void arrived(Component message) {
		String plain = EmojiText.plain(message);
		ChatLine line = ChatLine.parse(plain, ChatBubbles::online);
		if (line != null) {
			KNOWN.addFirst(new Known(message, !line.relayed() && isMe(line) && wrote(bare(plain.substring(line.textStart())))));
			while (KNOWN.size() > KEPT) {
				KNOWN.removeLast();
			}
		}
	}

	private static boolean isMe(ChatLine line) {
		return line.name().equals(Minecraft.getInstance().getUser().getName());
	}

	private static boolean wrote(String text) {
		long now = System.currentTimeMillis();
		for (Sent sent : SENT) {
			if (!sent.seen && now - sent.at < SOON_MS && (sent.text.equals(text) || text.length() > 1 && sent.text.endsWith(" " + text))) {
				sent.seen = true;
				return true;
			}
		}
		for (Sent sent : SENT) {
			if (!sent.seen && now - sent.at < CHANGED_MS && alike(sent.text, text)) {
				sent.seen = true;
				return true;
			}
		}
		return false;
	}

	/** Whether at least half of the words of what was sent are in what came (a word filter changes some). */
	private static boolean alike(String sent, String came) {
		java.util.List<String> words = java.util.List.of(sent.split(" "));
		java.util.Set<String> there = new java.util.HashSet<>(java.util.Arrays.asList(came.split(" ")));
		return words.stream().filter(there::contains).count() * 2 >= words.size();
	}

	/** Whether the player wrote a line of the chat (as it was shown; lines from before Orbit knew: by the name). */
	static boolean isMine(Component content, ChatLine line) {
		for (Known known : KNOWN) {
			if (known.line() == content) {
				return known.mine();
			}
		}
		return !line.relayed() && isMe(line);
	}
}
