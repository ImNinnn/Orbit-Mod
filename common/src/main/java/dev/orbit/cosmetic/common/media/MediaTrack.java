package dev.orbit.cosmetic.common.media;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a media player plays: title, artist, album, cover (a file:// or https:// address, and another to try when it
 * cannot be read: a YouTube video's thumbnail), length and position (milliseconds, as read at {@code readAt}) and
 * whether it plays. Read from MPRIS (Linux, through gdbus) or from the line Orbit's PowerShell script prints (Windows).
 */
public record MediaTrack(String player, String title, String artist, String album, @Nullable String art, @Nullable String fallbackArt, long lengthMs,
	long positionMs, boolean playing, long readAt) {

	private static final Pattern YOUTUBE_ID = Pattern.compile("^https?://(?:www\\.|m\\.|music\\.)?(?:youtube\\.com/watch\\?(?:.*&)?v=|youtu\\.be/)([A-Za-z0-9_-]{6,})");

	/** Where it is now: the position read, moved on while it plays (never past the end). */
	public long positionNow(long now) {
		long position = positionMs + (playing ? Math.max(0, now - readAt) : 0);
		return lengthMs > 0 ? Math.min(position, lengthMs) : position;
	}

	/**
	 * How good a source this is when several players show the same thing (a browser's own entry and the desktop's
	 * browser integration): one that plays first, then one with a cover, an artist, a length.
	 */
	public int quality() {
		return (playing ? 8 : 0) + (art != null || fallbackArt != null ? 4 : 0) + (artist.isBlank() ? 0 : 2) + (lengthMs > 0 ? 1 : 0);
	}

	/**
	 * This reading, after {@code before} (what was shown for the same player, whose position read then was
	 * {@code reportedBefore}). Some players (Firefox) send the position only after a seek and the length now and then:
	 * while the same track's position read does not change, the time keeps counting from what was shown, and a length
	 * read once is kept.
	 */
	public MediaTrack after(@Nullable MediaTrack before, long reportedBefore) {
		if (before == null || !before.player.equals(player) || !before.title.equals(title)) {
			return this;
		}
		long length = lengthMs > 0 ? lengthMs : before.lengthMs;
		long position = positionMs == reportedBefore ? before.positionNow(readAt) : positionMs;
		return new MediaTrack(player, title, artist, album, art, fallbackArt, length, position, playing, readAt);
	}

	// ---------------------------------------------------------------- MPRIS, as gdbus prints it

	private static final Pattern PLAYER_NAME = Pattern.compile("'(org\\.mpris\\.MediaPlayer2\\.[^']+)'");
	/**
	 * A GVariant string: 'text' (\\' inside), or "text" when it holds a quote. Possessive, so that a very long value
	 * (a cover sent as a data: address) does not run the matcher out of stack.
	 */
	private static final String STRING = "(?:'((?:[^'\\\\]++|\\\\.)*+)'|\"((?:[^\"\\\\]++|\\\\.)*+)\")";

	/** The MPRIS players among the session bus's names (ListNames' answer). */
	public static List<String> players(String listNames) {
		List<String> out = new ArrayList<>();
		Matcher matcher = PLAYER_NAME.matcher(listNames);
		while (matcher.find()) {
			out.add(matcher.group(1));
		}
		return out;
	}

	/** A player's state from Properties.GetAll on org.mpris.MediaPlayer2.Player; null when it shows nothing. */
	public static @Nullable MediaTrack fromMpris(String player, String getAll, long now) {
		String status = string(getAll, "PlaybackStatus");
		if (status == null || status.equals("Stopped")) {
			return null;
		}
		String title = string(getAll, "xesam:title");
		if (title == null || title.isBlank()) {
			return null;
		}
		List<String> artists = strings(getAll, "xesam:artist");
		long lengthUs = number(getAll, "mpris:length");
		long positionUs = number(getAll, "Position");
		String album = string(getAll, "xesam:album");
		String url = string(getAll, "xesam:url");
		String fallback = null;
		Matcher youtube = YOUTUBE_ID.matcher(url == null ? "" : url);
		if (youtube.find()) {
			// A browser's tab: its cover may be missing or in a folder Orbit cannot read (a Flatpak launcher has its own
			// /tmp); YouTube's thumbnail stands in. The tab's title loses its unread count and " - YouTube".
			fallback = "https://i.ytimg.com/vi/" + youtube.group(1) + "/mqdefault.jpg";
			title = title.replaceFirst("^\\(\\d+\\) ", "").replaceFirst(" - YouTube$", "");
		}
		String art = string(getAll, "mpris:artUrl");
		return new MediaTrack(player, title, String.join(", ", artists).trim(), album == null ? "" : album, art == null || art.isBlank() ? null : art, fallback,
			Math.max(0, lengthUs / 1000), Math.max(0, positionUs / 1000), status.equals("Playing"), now);
	}

	private static @Nullable String string(String text, String key) {
		Matcher matcher = Pattern.compile("'" + Pattern.quote(key) + "': <" + STRING + ">").matcher(text);
		if (!matcher.find()) {
			return null;
		}
		return unescape(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
	}

	private static List<String> strings(String text, String key) {
		List<String> out = new ArrayList<>();
		Matcher list = Pattern.compile("'" + Pattern.quote(key) + "': <\\[(.*?)\\]>").matcher(text);
		if (list.find()) {
			Matcher item = Pattern.compile(STRING).matcher(list.group(1));
			while (item.find()) {
				out.add(unescape(item.group(1) != null ? item.group(1) : item.group(2)));
			}
		} else {
			String single = string(text, key);
			if (single != null) {
				out.add(single);
			}
		}
		return out;
	}

	private static long number(String text, String key) {
		Matcher matcher = Pattern.compile("'" + Pattern.quote(key) + "': <(?:u?int64 |uint32 |int32 )?(-?\\d+)>").matcher(text);
		return matcher.find() ? Long.parseLong(matcher.group(1)) : 0;
	}

	private static String unescape(String text) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '\\' && i + 1 < text.length()) {
				char next = text.charAt(++i);
				switch (next) {
					case 'n' -> out.append('\n');
					case 't' -> out.append('\t');
					case 'u' -> {
						if (i + 4 < text.length()) {
							out.append((char) Integer.parseInt(text.substring(i + 1, i + 5), 16));
							i += 4;
						}
					}
					default -> out.append(next);
				}
			} else {
				out.append(c);
			}
		}
		return out.toString();
	}

	// ---------------------------------------------------------------- Windows (Orbit's PowerShell script)

	/**
	 * A line the script prints: fields separated by tab characters (none in them): app, title, artist, album, cover
	 * file, length ms, position ms, playing (1 or 0). "-" alone: nothing plays.
	 */
	public static @Nullable MediaTrack fromScriptLine(String line, long now) {
		String[] fields = line.split("\t", -1);
		if (fields.length < 8 || fields[1].isBlank()) {
			return null;
		}
		try {
			return new MediaTrack(fields[0], fields[1], fields[2], fields[3], fields[4].isEmpty() ? null : fields[4], null, Long.parseLong(fields[5]), Long.parseLong(fields[6]),
				fields[7].equals("1"), now);
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
