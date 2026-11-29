package dev.orbit.cosmetic.common.emoji;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Emojis by their names (":sob:") and as Orbit's font draws them. Most are one character; flags, families and the like
 * are several, and older symbols (a plain heart) are text unless a mark follows: for those the font has a character of
 * its own, which {@link #display} puts in their place, only ever for showing.
 */
public final class Emojis {
	/** An emoji: what is sent, what is shown, its names, and words it is also found by. */
	public record Emoji(String text, String shown, List<String> names, List<String> tags) {
		public String name() {
			return names.get(0);
		}
	}

	private static final Pattern NAME = Pattern.compile(":([a-z0-9_+\\-]{1,40}):");
	private static final int VARIATION = 0xFE0F;
	private static final int JOINER = 0x200D;

	private static List<Emoji> all = List.of();
	private static final Map<String, Emoji> BY_NAME = new TreeMap<>();
	/** What a text holds (without U+FE0F), and what to show: by its first character. */
	private static final Map<Integer, List<int[][]>> SEQUENCES = new HashMap<>();
	private static final Set<Integer> SHOWN = new LinkedHashSet<>();
	/** Symbols that are text on their own, and an emoji only with U+FE0F after them. */
	private static final Set<Integer> TEXT_ALONE = new LinkedHashSet<>();

	static {
		load();
	}

	private Emojis() {
	}

	private static void load() {
		List<Emoji> read = new ArrayList<>();
		try (InputStream in = Emojis.class.getResourceAsStream("emoji.tsv")) {
			if (in == null) {
				return;
			}
			BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
			for (String line; (line = lines.readLine()) != null; ) {
				String[] parts = line.split("\t", -1);
				if (parts.length < 4) {
					continue;
				}
				int[] points = java.util.Arrays.stream(parts[0].split("-")).mapToInt(hex -> Integer.parseInt(hex, 16)).toArray();
				int shown = Integer.parseInt(parts[1], 16);
				Emoji emoji = new Emoji(new String(points, 0, points.length), Character.toString(shown), List.of(parts[2].split(",")),
					parts[3].isEmpty() ? List.of() : List.of(parts[3].split(",")));
				read.add(emoji);
				emoji.names().forEach(name -> BY_NAME.putIfAbsent(name, emoji));
				SHOWN.add(shown);
				int[] bare = java.util.Arrays.stream(points).filter(point -> point != VARIATION).toArray();
				SEQUENCES.computeIfAbsent(bare[0], first -> new ArrayList<>()).add(new int[][] {bare, {shown}});
				if (bare.length == 1 && shown != bare[0]) {
					TEXT_ALONE.add(bare[0]);
				}
			}
		} catch (IOException | RuntimeException e) {
			org.slf4j.LoggerFactory.getLogger("Orbit").warn("Emojis: {}", e.toString());
		}
		// The longest first: a family before its first member.
		SEQUENCES.values().forEach(list -> list.sort((a, b) -> b[0].length - a[0].length));
		all = List.copyOf(read);
	}

	public static List<Emoji> all() {
		return all;
	}

	public static Emoji byName(String name) {
		return BY_NAME.get(name.toLowerCase(Locale.ROOT));
	}

	/** The names in a text (":sob:") replaced by the emojis themselves, as sent to others. */
	public static String typed(String text) {
		if (text.indexOf(':') < 0) {
			return text;
		}
		Matcher matcher = NAME.matcher(text);
		StringBuilder out = new StringBuilder();
		int done = 0;
		int from = 0;
		while (matcher.find(from)) {
			Emoji emoji = BY_NAME.get(matcher.group(1));
			// "12:100:5" and "a:b:c" hold none: short names and numbers stand on their own.
			boolean weak = matcher.group(1).length() <= 2 || matcher.group(1).chars().allMatch(Character::isDigit);
			boolean inWord = weak && (matcher.start() > 0 && Character.isLetterOrDigit(text.charAt(matcher.start() - 1))
				|| matcher.end() < text.length() && Character.isLetterOrDigit(text.charAt(matcher.end())));
			if (emoji == null || inWord) {
				// Its last colon may start another name.
				from = matcher.end() - 1;
				continue;
			}
			out.append(text, done, matcher.start()).append(emoji.text());
			done = matcher.end();
			from = done;
		}
		return done == 0 ? text : out.append(text, done, text.length()).toString();
	}

	private static boolean skinTone(int point) {
		return point >= 0x1F3FB && point <= 0x1F3FF;
	}

	/** Whether a text may hold anything {@link #display} changes (most do not). */
	private static boolean plain(String text) {
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == ':' || c >= 0x2000) {
				return false;
			}
		}
		return true;
	}

	/** The text as it is shown: names and sequences become the characters Orbit's font draws. */
	public static String display(String text) {
		if (plain(text)) {
			return text;
		}
		int[] points = typed(text).codePoints().toArray();
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < points.length; ) {
			int[] match = match(points, i);
			if (match != null) {
				out.appendCodePoint(match[0]);
				i = match[1];
			} else {
				out.appendCodePoint(points[i]);
				i++;
			}
		}
		return out.toString();
	}

	/** The longest emoji at a place: what to show and where it ends; null when there is none. */
	private static int[] match(int[] points, int at) {
		List<int[][]> candidates = SEQUENCES.get(points[at]);
		if (candidates == null) {
			return null;
		}
		for (int[][] candidate : candidates) {
			int[] wanted = candidate[0];
			int i = at;
			int matched = 0;
			boolean marked = false;
			while (matched < wanted.length && i < points.length) {
				if (points[i] == wanted[matched]) {
					matched++;
					i++;
				} else if (matched > 0 && (points[i] == VARIATION || skinTone(points[i]))) {
					marked |= points[i] == VARIATION;
					i++;
				} else {
					break;
				}
			}
			if (matched < wanted.length) {
				continue;
			}
			while (i < points.length && (points[i] == VARIATION || skinTone(points[i]))) {
				marked |= points[i] == VARIATION;
				i++;
			}
			if (wanted.length == 1 && TEXT_ALONE.contains(wanted[0]) && !marked) {
				continue;
			}
			return new int[] {candidate[1][0], i};
		}
		return null;
	}

	/** How many emojis a text as shown is made of, when it is nothing else (and spaces); 0 otherwise. */
	public static int onlyEmojis(String shown) {
		int count = 0;
		for (int i = 0; i < shown.length(); ) {
			int point = shown.codePointAt(i);
			i += Character.charCount(point);
			if (SHOWN.contains(point)) {
				count++;
			} else if (!Character.isWhitespace(point) && point != JOINER && point != VARIATION) {
				return 0;
			}
		}
		return count;
	}

	public static boolean isShown(int point) {
		return SHOWN.contains(point);
	}

	/** The emoji name being typed at the end of a text (":so" gives "so"), or null. */
	public static String typing(String text) {
		int colon = text.lastIndexOf(':');
		if (colon < 0 || colon > 0 && !Character.isWhitespace(text.charAt(colon - 1)) && text.charAt(colon - 1) < 0x2000) {
			return null;
		}
		String name = text.substring(colon + 1);
		return name.length() >= 2 && name.length() <= 30 && name.matches("[a-z0-9_+\\-]+") ? name : null;
	}

	/** Emojis for the start of a name: names that start with it, then that hold it, then other words for them. */
	public static List<Emoji> suggest(String start, int most) {
		Set<Emoji> found = new LinkedHashSet<>();
		for (int pass = 0; pass < 3 && found.size() < most; pass++) {
			int now = pass;
			all.stream().filter(emoji -> now < 2 ? emoji.names().stream().anyMatch(name -> now == 0 ? name.startsWith(start) : name.contains(start))
				: emoji.tags().stream().anyMatch(tag -> tag.startsWith(start)))
				// The shortest names are the closest ones.
				.sorted(java.util.Comparator.comparingInt((Emoji emoji) -> now < 2 ? emoji.names().stream().filter(name -> name.contains(start)).mapToInt(String::length).min().orElse(99) : 0))
				.forEach(found::add);
		}
		return found.stream().limit(most).toList();
	}
}
