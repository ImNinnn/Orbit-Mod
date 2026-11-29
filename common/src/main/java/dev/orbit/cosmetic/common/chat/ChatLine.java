package dev.orbit.cosmetic.common.chat;

import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * A line of the game's chat read as "who says what". Servers write players' messages in many ways ("&lt;Alex&gt; hi",
 * "[VIP] Alex: hi", "Alex » hi"); a line counts as a player's when it starts with the name of someone on the server
 * (titles before and after it) and then a separator.
 *
 * @param name the player
 * @param heading the part before the separator, as it is ("[VIP] Alex")
 * @param textStart where the message begins in the line
 */
public record ChatLine(String name, String heading, int textStart) {
	private static final String SEPARATORS = ":»>›→➜⇨|➤▸▶";
	private static final int MOST_HEADING = 64;

	/** {@code online} says whether a name is a player's here; null for lines that are no player's. */
	public static @Nullable ChatLine parse(String line, Predicate<String> online) {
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
					return text(line, name, inside, end + 1);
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
				return text(line, name, heading, i + 1);
			}
		}
		return null;
	}

	private static @Nullable ChatLine text(String line, String name, String heading, int start) {
		while (start < line.length() && line.charAt(start) == ' ') {
			start++;
		}
		return start < line.length() ? new ChatLine(name, heading, start) : null;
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
