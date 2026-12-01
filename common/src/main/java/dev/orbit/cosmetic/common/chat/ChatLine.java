package dev.orbit.cosmetic.common.chat;

import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A line of the game's chat read as "who says what". Servers write players' messages in many ways ("&lt;Alex&gt; hi",
 * "[VIP] Alex: hi", "Alex » hi"); a line counts as a player's when it starts with the name of someone on the server
 * (titles before and after it) and then a separator.
 *
 * @param name the player
 * @param heading the part before the separator, as it is ("[VIP] Alex")
 * @param textStart where the message begins in the line
 * @param relayed it comes from somewhere else (Discord...): the name is whoever wrote it there, maybe no player here
 */
public record ChatLine(String name, String heading, int textStart, boolean relayed) {
	/** "[Discord | Alex", "(Telegram) Alex": where a bridge says a message comes from, and the name after it. */
	private static final Pattern RELAY = Pattern.compile("^[^A-Za-z0-9_]*[\\[(<{]\\s*(?:discord|telegram|irc|matrix|twitch|youtube|guilded|dc)\\b[^A-Za-z0-9_]*(.*)$",
		Pattern.CASE_INSENSITIVE);
	private static final String SEPARATORS = ":»>›→➜⇨|➤▸▶";
	private static final int MOST_HEADING = 64;

	/** {@code online} says whether a name is a player's here; null for lines that are no player's. */
	public static @Nullable ChatLine parse(String line, Predicate<String> online) {
		ChatLine relayed = relayed(line);
		if (relayed != null) {
			return relayed;
		}
		// Minecraft's own: <Alex> hi. The name in it may have titles.
		if (line.startsWith("<")) {
			int end = line.indexOf('>');
			if (end > 1 && end + 1 < line.length() && line.charAt(end + 1) == ' ' && end <= MOST_HEADING) {
				String inside = line.substring(1, end).strip();
				String name = name(inside, online);
				if (name == null && inside.matches("[A-Za-z0-9_]{1,16}")) {
					name = inside;
				}
				if (name != null) {
					return text(line, name, inside, end + 1, false);
				}
			}
		}
		// Anything else: the first separator after a player's name, followed by a space.
		for (int i = 1; i < line.length() && i <= MOST_HEADING; i++) {
			if (SEPARATORS.indexOf(line.charAt(i)) < 0 || i + 1 >= line.length()) {
				continue;
			}
			boolean spaced = line.charAt(i + 1) == ' ';
			if (!spaced) {
				continue;
			}
			String heading = line.substring(0, i).strip();
			String name = lastName(heading, online);
			if (name != null) {
				// "[Alex: Set the time to 1000]" is the game telling what Alex's command did.
				return closesAfter(line, i) ? null : text(line, name, heading, i + 1, false);
			}
		}
		return null;
	}

	/** A line that says where it comes from ("[Discord | Alex » hi"), whether or not its writer is on this server. */
	private static @Nullable ChatLine relayed(String line) {
		for (int i = 1; i < line.length() && i <= MOST_HEADING; i++) {
			if (SEPARATORS.indexOf(line.charAt(i)) < 0 || i + 1 >= line.length() || line.charAt(i + 1) != ' ') {
				continue;
			}
			String heading = line.substring(0, i).strip();
			Matcher relay = RELAY.matcher(heading);
			if (!relay.matches() || relay.group(1).isBlank()) {
				continue;
			}
			String name = relay.group(1).replaceAll("[\\])>}\\s]+$", "").strip();
			return name.isEmpty() || closesAfter(line, i) ? null : text(line, name, heading, i + 1, true);
		}
		return null;
	}

	/** Whether a bracket opened before {@code at} is closed by the line's very end. */
	private static boolean closesAfter(String line, int at) {
		int open = 0;
		for (int i = 0; i < at; i++) {
			char c = line.charAt(i);
			open = c == '[' || c == '(' ? open + 1 : c == ']' || c == ')' ? Math.max(0, open - 1) : open;
		}
		String bare = line.stripTrailing();
		return open > 0 && (bare.endsWith("]") || bare.endsWith(")"));
	}

	private static @Nullable ChatLine text(String line, String name, String heading, int start, boolean relayed) {
		while (start < line.length() && line.charAt(start) == ' ') {
			start++;
		}
		return start < line.length() ? new ChatLine(name, heading, start, relayed) : null;
	}

	/** The first player's name among the words. */
	private static @Nullable String name(String heading, Predicate<String> online) {
		for (String word : heading.split("[^A-Za-z0-9_]+")) {
			if (!word.isEmpty() && online.test(word)) {
				return word;
			}
		}
		return null;
	}

	/** The name right before the separator, or before a title in brackets ("Alex [Knight]"); few words come before it. */
	private static @Nullable String lastName(String heading, Predicate<String> online) {
		String bare = heading.replaceAll("\\s*[\\[(<{][^\\])>}]*[\\])>}]\\s*$", "");
		String[] words = bare.strip().split("\\s+");
		String last = words[words.length - 1];
		// "~Alex", "+Alex", "Alex" right after a bracket: "[VIP]Alex".
		String name = last.replaceAll("^.*[^A-Za-z0-9_]", "");
		// "You have joined Alex: ..." is a sentence, not a name with titles.
		long plain = java.util.Arrays.stream(words).limit(words.length - 1L).filter(word -> word.matches("[a-z]+[.,]?")).count();
		return !name.isEmpty() && plain == 0 && online.test(name) ? name : null;
	}
}
