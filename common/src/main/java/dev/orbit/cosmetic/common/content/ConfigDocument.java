package dev.orbit.cosmetic.common.content;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A mod's config file (JSON, JSON5, TOML, .properties or key=value text) as settings: each value with its section, key,
 * type, the comment above it (Forge's "Range:" and "Allowed Values:" hints too) and where it is in the text. A change
 * rewrites only that value, so the file keeps its comments, order and layout. Files that cannot be read this way
 * (YAML, scripts, broken files) give no document: they are edited as text.
 */
public final class ConfigDocument {
	/** How a file is written, from its name. */
	public enum Format {
		JSON, TOML, PROPERTIES;

		public static @Nullable Format of(String fileName) {
			String name = fileName.toLowerCase(Locale.ROOT);
			if (name.endsWith(".json") || name.endsWith(".json5") || name.endsWith(".jsonc")) {
				return JSON;
			}
			if (name.endsWith(".toml")) {
				return TOML;
			}
			if (name.endsWith(".properties") || name.endsWith(".txt") || name.endsWith(".ini") || name.endsWith(".cfg")) {
				return PROPERTIES;
			}
			return null;
		}
	}

	/** What a value is, for the control that edits it. */
	public enum Type {
		BOOLEAN, INTEGER, DECIMAL, STRING, CHOICE,
		/** A list, or anything else edited as the file's own text (a TOML array, a JSON list). */
		RAW
	}

	/** A setting: where it is, what it is, its value as shown (strings without quotes) and hints from its comment. */
	public static final class Entry {
		public final List<String> section;
		public final String key;
		public final Type type;
		public final String comment;
		public final List<String> choices;
		public final @Nullable Double min;
		public final @Nullable Double max;
		private String value;
		private int start;
		private int end;
		/** How a string was quoted (" or '), to write it back the same way. */
		private final char quote;

		Entry(List<String> section, String key, Type type, String value, String comment, List<String> choices, @Nullable Double min, @Nullable Double max,
			int start, int end, char quote) {
			this.section = List.copyOf(section);
			this.key = key;
			this.type = type;
			this.value = value;
			this.comment = comment;
			this.choices = List.copyOf(choices);
			this.min = min;
			this.max = max;
			this.start = start;
			this.end = end;
			this.quote = quote;
		}

		public String value() {
			return value;
		}

		/** "section.key", for searching and as a stable name. */
		public String path() {
			return section.isEmpty() ? key : String.join(".", section) + "." + key;
		}
	}

	private final Format format;
	private String text;
	private final List<Entry> entries;

	private ConfigDocument(Format format, String text, List<Entry> entries) {
		this.format = format;
		this.text = text;
		this.entries = entries;
	}

	public Format format() {
		return format;
	}

	/** The file's text, with the changes made. */
	public String text() {
		return text;
	}

	public List<Entry> entries() {
		return entries;
	}

	/** The settings of a file, or null when it cannot be shown as settings (it is edited as text then). */
	public static @Nullable ConfigDocument parse(String text, Format format) {
		try {
			List<Entry> entries = switch (format) {
				case JSON -> new JsonReader(text).read();
				case TOML -> new TomlReader(text).read();
				case PROPERTIES -> new PropertiesReader(text).read();
			};
			return entries == null || entries.isEmpty() ? null : new ConfigDocument(format, text, entries);
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** Why a value cannot be set, or null when it can. */
	public @Nullable String problem(Entry entry, String value) {
		switch (entry.type) {
			case BOOLEAN:
				return value.equals("true") || value.equals("false") ? null : "true or false";
			case INTEGER:
			case DECIMAL: {
				double number;
				try {
					number = entry.type == Type.INTEGER ? Long.parseLong(value.strip()) : Double.parseDouble(value.strip());
				} catch (NumberFormatException e) {
					return entry.type == Type.INTEGER ? "a whole number" : "a number";
				}
				if (entry.min != null && number < entry.min || entry.max != null && number > entry.max) {
					return "between " + bound(entry.min) + " and " + bound(entry.max);
				}
				return null;
			}
			case CHOICE:
				return entry.choices.contains(value) ? null : "one of " + String.join(", ", entry.choices);
			case RAW:
				return value.isBlank() ? "a value" : null;
			default:
				return format == Format.PROPERTIES || !value.contains("\n") ? null : "one line";
		}
	}

	private static String bound(@Nullable Double value) {
		if (value == null) {
			return "any";
		}
		return value == Math.rint(value) && Math.abs(value) < 1e15 ? Long.toString(value.longValue()) : value.toString();
	}

	/** Sets a value (checked with {@link #problem} first); the text changes only there. */
	public void set(Entry entry, String value) {
		String problem = problem(entry, value);
		if (problem != null) {
			throw new IllegalArgumentException(entry.path() + " must be " + problem);
		}
		String written = written(entry, value);
		text = text.substring(0, entry.start) + written + text.substring(entry.end);
		int shift = written.length() - (entry.end - entry.start);
		for (Entry other : entries) {
			if (other != entry && other.start >= entry.end) {
				other.start += shift;
				other.end += shift;
			}
		}
		entry.end = entry.start + written.length();
		entry.value = value;
	}

	/** A value as the file writes it. */
	private String written(Entry entry, String value) {
		boolean quoted = entry.type == Type.STRING || entry.type == Type.CHOICE && entry.quote != 0;
		if (!quoted) {
			return value.strip();
		}
		if (format == Format.PROPERTIES) {
			return escapeProperty(value);
		}
		if (entry.quote == '\'' && format == Format.TOML && !value.contains("'") && !value.contains("\n")) {
			// A TOML literal string has no escapes.
			return "'" + value + "'";
		}
		return entry.quote == '\'' ? "'" + escape(value, '\'') + "'" : "\"" + escape(value, '"') + "\"";
	}

	private static String escape(String value, char quote) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c == quote || c == '\\') {
				out.append('\\').append(c);
			} else if (c == '\n') {
				out.append("\\n");
			} else if (c == '\t') {
				out.append("\\t");
			} else if (c == '\r') {
				out.append("\\r");
			} else if (c < 0x20) {
				out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
			} else {
				out.append(c);
			}
		}
		return out.toString();
	}

	private static String escapeProperty(String value) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c == '\\') {
				out.append("\\\\");
			} else if (c == '\n') {
				out.append("\\n");
			} else if (c == ' ' && i == 0) {
				out.append("\\ ");
			} else {
				out.append(c);
			}
		}
		return out.toString();
	}

	// ---------------------------------------------------------------- type hints

	private static final Pattern INTEGER = Pattern.compile("[+-]?\\d+");
	private static final Pattern DECIMAL = Pattern.compile("[+-]?(\\d+\\.\\d*|\\.\\d+|\\d+)([eE][+-]?\\d+)?");
	/** Forge's range comment: "Range: 0 ~ 10", "Range: > 0", "Range: 0.0 ~ 1.0". */
	private static final Pattern RANGE = Pattern.compile("Range:\\s*([-+0-9.eE]+)\\s*~\\s*([-+0-9.eE]+)");
	private static final Pattern RANGE_ABOVE = Pattern.compile("Range:\\s*>\\s*([-+0-9.eE]+)");
	private static final Pattern ALLOWED = Pattern.compile("Allowed Values:\\s*(.+)");

	/** A number's type from its text, or null when it is not a plain number. */
	private static @Nullable Type numberType(String raw) {
		if (INTEGER.matcher(raw).matches()) {
			return Type.INTEGER;
		}
		return DECIMAL.matcher(raw).matches() ? Type.DECIMAL : null;
	}

	private static @Nullable Double parseBound(String text) {
		try {
			double value = Double.parseDouble(text);
			// Forge writes the type's limits for "no limit".
			return Math.abs(value) >= 2.147483647E9 ? null : value;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** An entry, with what its comment tells about it. */
	private static Entry entry(List<String> section, String key, Type type, String value, String comment, int start, int end, char quote) {
		List<String> choices = List.of();
		Double min = null;
		Double max = null;
		Matcher allowed = ALLOWED.matcher(comment);
		if (allowed.find() && (type == Type.STRING || type == Type.CHOICE)) {
			List<String> found = new ArrayList<>();
			for (String choice : allowed.group(1).split(",")) {
				if (!choice.isBlank()) {
					found.add(choice.strip());
				}
			}
			if (found.contains(value)) {
				choices = found;
				type = Type.CHOICE;
			}
		}
		Matcher range = RANGE.matcher(comment);
		if (range.find()) {
			min = parseBound(range.group(1));
			max = parseBound(range.group(2));
		} else {
			Matcher above = RANGE_ABOVE.matcher(comment);
			if (above.find()) {
				min = parseBound(above.group(1));
			}
		}
		return new Entry(section, key, type, value, comment.strip(), choices, min, max, start, end, quote);
	}

	// ---------------------------------------------------------------- JSON and JSON5

	/**
	 * JSON, with what JSON5 and mods' own files add: comments, unquoted keys, single quotes, trailing commas. Values in
	 * objects become entries; lists are edited as text.
	 */
	private static final class JsonReader {
		private final String text;
		private int at;
		private final List<Entry> entries = new ArrayList<>();
		private String comment = "";

		JsonReader(String text) {
			this.text = text;
		}

		@Nullable List<Entry> read() {
			space();
			if (at >= text.length() || text.charAt(at) != '{') {
				return null;
			}
			object(new ArrayList<>());
			space();
			if (at != text.length()) {
				throw new IllegalStateException("text after the end");
			}
			return entries;
		}

		/** Skips spaces and comments (kept, for the next key's description). */
		private void space() {
			while (at < text.length()) {
				char c = text.charAt(at);
				if (Character.isWhitespace(c)) {
					at++;
				} else if (text.startsWith("//", at) || c == '#') {
					int end = text.indexOf('\n', at);
					end = end < 0 ? text.length() : end;
					comment += text.substring(at + (c == '#' ? 1 : 2), end).strip() + "\n";
					at = end;
				} else if (text.startsWith("/*", at)) {
					int end = text.indexOf("*/", at + 2);
					if (end < 0) {
						throw new IllegalStateException("open comment");
					}
					comment += text.substring(at + 2, end).replaceAll("(?m)^\\s*\\*", "").strip() + "\n";
					at = end + 2;
				} else {
					return;
				}
			}
		}

		private char next() {
			if (at >= text.length()) {
				throw new IllegalStateException("unexpected end");
			}
			return text.charAt(at);
		}

		private void object(List<String> path) {
			at++;
			while (true) {
				space();
				if (next() == '}') {
					at++;
					return;
				}
				String key = key();
				space();
				if (next() != ':') {
					throw new IllegalStateException("expected :");
				}
				at++;
				String description = comment;
				comment = "";
				space();
				value(path, key, description);
				space();
				if (next() == ',') {
					at++;
				} else if (next() != '}') {
					throw new IllegalStateException("expected , or }");
				}
			}
		}

		private String key() {
			char c = next();
			if (c == '"' || c == '\'') {
				return string(c);
			}
			int start = at;
			while (at < text.length() && (Character.isLetterOrDigit(text.charAt(at)) || "_$-.".indexOf(text.charAt(at)) >= 0)) {
				at++;
			}
			if (start == at) {
				throw new IllegalStateException("expected a key");
			}
			return text.substring(start, at);
		}

		private void value(List<String> path, String key, String description) {
			char c = next();
			int start = at;
			if (c == '{') {
				List<String> inner = new ArrayList<>(path);
				inner.add(key);
				comment = "";
				object(inner);
				return;
			}
			if (c == '[') {
				skipArray();
				entries.add(entry(path, key, Type.RAW, text.substring(start, at), description, start, at, (char) 0));
				return;
			}
			if (c == '"' || c == '\'') {
				String value = string(c);
				entries.add(entry(path, key, Type.STRING, value, description, start, at, c));
				return;
			}
			while (at < text.length() && ",}]\n\r/#".indexOf(text.charAt(at)) < 0) {
				at++;
			}
			String raw = text.substring(start, at).strip();
			int end = start + raw.length();
			if (raw.isEmpty()) {
				throw new IllegalStateException("expected a value");
			}
			if (raw.equals("true") || raw.equals("false")) {
				entries.add(entry(path, key, Type.BOOLEAN, raw, description, start, end, (char) 0));
			} else if (numberType(raw) != null) {
				entries.add(entry(path, key, numberType(raw), raw, description, start, end, (char) 0));
			} else {
				// null, hexadecimal, Infinity...: as written.
				entries.add(entry(path, key, Type.RAW, raw, description, start, end, (char) 0));
			}
		}

		private void skipArray() {
			int depth = 0;
			while (at < text.length()) {
				char c = text.charAt(at);
				if (c == '"' || c == '\'') {
					string(c);
					continue;
				}
				if (c == '[' || c == '{') {
					depth++;
				} else if (c == ']' || c == '}') {
					depth--;
					if (depth == 0) {
						at++;
						return;
					}
				}
				at++;
			}
			throw new IllegalStateException("open list");
		}

		/** A quoted string (at its opening quote), unescaped. */
		private String string(char quote) {
			at++;
			StringBuilder out = new StringBuilder();
			while (true) {
				char c = next();
				at++;
				if (c == quote) {
					return out.toString();
				}
				if (c != '\\') {
					out.append(c);
					continue;
				}
				char escaped = next();
				at++;
				switch (escaped) {
					case 'n' -> out.append('\n');
					case 't' -> out.append('\t');
					case 'r' -> out.append('\r');
					case 'b' -> out.append('\b');
					case 'f' -> out.append('\f');
					case 'u' -> {
						out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
						at += 4;
					}
					default -> out.append(escaped);
				}
			}
		}
	}

	// ---------------------------------------------------------------- TOML

	/** TOML, line by line: tables, keys (dotted or quoted), strings, numbers, booleans; arrays and the rest as text. */
	private static final class TomlReader {
		private final String text;
		private final List<Entry> entries = new ArrayList<>();
		private final java.util.Map<String, Integer> arrayTables = new java.util.HashMap<>();

		TomlReader(String text) {
			this.text = text;
		}

		@Nullable List<Entry> read() {
			List<String> section = new ArrayList<>();
			StringBuilder comment = new StringBuilder();
			int at = 0;
			while (at < text.length()) {
				int lineEnd = text.indexOf('\n', at);
				lineEnd = lineEnd < 0 ? text.length() : lineEnd;
				String line = text.substring(at, lineEnd);
				String trimmed = line.strip();
				int indent = line.length() - line.stripLeading().length();
				if (trimmed.isEmpty()) {
					comment.setLength(0);
					at = lineEnd + 1;
				} else if (trimmed.startsWith("#")) {
					comment.append(trimmed.substring(1).strip()).append('\n');
					at = lineEnd + 1;
				} else if (trimmed.startsWith("[")) {
					boolean array = trimmed.startsWith("[[");
					int close = trimmed.indexOf(array ? "]]" : "]");
					if (close < 0) {
						return null;
					}
					section = keyParts(trimmed.substring(array ? 2 : 1, close));
					if (array) {
						// Each [[table]] is its own: numbered.
						String name = String.join(".", section);
						int index = arrayTables.merge(name, 1, Integer::sum);
						section.set(section.size() - 1, section.get(section.size() - 1) + "[" + index + "]");
					}
					comment.setLength(0);
					at = lineEnd + 1;
				} else {
					int equals = keyEnd(trimmed);
					if (equals < 0) {
						return null;
					}
					List<String> keys = keyParts(trimmed.substring(0, equals));
					List<String> path = new ArrayList<>(section);
					path.addAll(keys.subList(0, keys.size() - 1));
					String key = keys.get(keys.size() - 1);
					int valueStart = at + indent + equals + 1;
					while (valueStart < text.length() && (text.charAt(valueStart) == ' ' || text.charAt(valueStart) == '\t')) {
						valueStart++;
					}
					at = value(path, key, comment.toString(), valueStart);
					comment.setLength(0);
				}
			}
			return entries;
		}

		/** Where a line's key ends (its "="), skipping quoted parts. */
		private static int keyEnd(String line) {
			char quote = 0;
			for (int i = 0; i < line.length(); i++) {
				char c = line.charAt(i);
				if (quote != 0) {
					if (c == quote) {
						quote = 0;
					}
				} else if (c == '"' || c == '\'') {
					quote = c;
				} else if (c == '=') {
					return i;
				}
			}
			return -1;
		}

		private static List<String> keyParts(String keys) {
			List<String> parts = new ArrayList<>();
			StringBuilder current = new StringBuilder();
			char quote = 0;
			for (int i = 0; i < keys.length(); i++) {
				char c = keys.charAt(i);
				if (quote != 0) {
					if (c == quote) {
						quote = 0;
					} else {
						current.append(c);
					}
				} else if (c == '"' || c == '\'') {
					quote = c;
				} else if (c == '.') {
					parts.add(current.toString().strip());
					current.setLength(0);
				} else {
					current.append(c);
				}
			}
			parts.add(current.toString().strip());
			return parts;
		}

		/** Reads a value starting there; returns where the next line starts. */
		private int value(List<String> path, String key, String comment, int start) {
			if (text.startsWith("\"\"\"", start) || text.startsWith("'''", start)) {
				String quotes = text.substring(start, start + 3);
				int close = text.indexOf(quotes, start + 3);
				if (close < 0) {
					throw new IllegalStateException("open string");
				}
				int end = close + 3;
				entries.add(entry(path, key, Type.RAW, text.substring(start, end), comment, start, end, (char) 0));
				return lineAfter(end);
			}
			char c = start < text.length() ? text.charAt(start) : '\n';
			if (c == '"' || c == '\'') {
				int i = start + 1;
				StringBuilder value = new StringBuilder();
				while (true) {
					if (i >= text.length() || text.charAt(i) == '\n') {
						throw new IllegalStateException("open string");
					}
					char ch = text.charAt(i);
					if (ch == c) {
						break;
					}
					if (ch == '\\' && c == '"') {
						char escaped = text.charAt(i + 1);
						switch (escaped) {
							case 'n' -> value.append('\n');
							case 't' -> value.append('\t');
							case 'r' -> value.append('\r');
							case 'u' -> {
								value.append((char) Integer.parseInt(text.substring(i + 2, i + 6), 16));
								i += 4;
							}
							default -> value.append(escaped);
						}
						i += 2;
						continue;
					}
					value.append(ch);
					i++;
				}
				int end = i + 1;
				entries.add(entry(path, key, Type.STRING, value.toString(), comment, start, end, c));
				return lineAfter(end);
			}
			if (c == '[' || c == '{') {
				int end = closeBracket(start);
				entries.add(entry(path, key, Type.RAW, text.substring(start, end), comment, start, end, (char) 0));
				return lineAfter(end);
			}
			int lineEnd = text.indexOf('\n', start);
			lineEnd = lineEnd < 0 ? text.length() : lineEnd;
			String raw = text.substring(start, lineEnd);
			int hash = raw.indexOf('#');
			raw = (hash >= 0 ? raw.substring(0, hash) : raw).strip();
			int end = start + raw.length();
			Type type = raw.equals("true") || raw.equals("false") ? Type.BOOLEAN : numberType(raw);
			entries.add(entry(path, key, type == null ? Type.RAW : type, raw, comment, start, end, (char) 0));
			return lineEnd + 1;
		}

		/** The end of a bracketed value (an array or inline table, over several lines), past strings and comments. */
		private int closeBracket(int start) {
			int depth = 0;
			int i = start;
			while (i < text.length()) {
				char c = text.charAt(i);
				if (c == '"' || c == '\'') {
					int close = text.indexOf(c, i + 1);
					while (close > 0 && c == '"' && text.charAt(close - 1) == '\\') {
						close = text.indexOf(c, close + 1);
					}
					if (close < 0) {
						throw new IllegalStateException("open string");
					}
					i = close + 1;
					continue;
				}
				if (c == '#') {
					int lineEnd = text.indexOf('\n', i);
					i = lineEnd < 0 ? text.length() : lineEnd;
					continue;
				}
				if (c == '[' || c == '{') {
					depth++;
				} else if (c == ']' || c == '}') {
					depth--;
					if (depth == 0) {
						return i + 1;
					}
				}
				i++;
			}
			throw new IllegalStateException("open bracket");
		}

		/** After a value: only a comment may follow on its line. */
		private int lineAfter(int end) {
			int lineEnd = text.indexOf('\n', end);
			lineEnd = lineEnd < 0 ? text.length() : lineEnd;
			String rest = text.substring(end, lineEnd).strip();
			if (!rest.isEmpty() && !rest.startsWith("#")) {
				throw new IllegalStateException("text after a value");
			}
			return lineEnd + 1;
		}
	}

	// ---------------------------------------------------------------- .properties, .txt, .ini

	/**
	 * "key=value" or "key: value" lines (.properties, options-style .txt, .ini with [sections]); comments start with #,
	 * ! or ;. Text that is mostly something else is not read as settings.
	 */
	private static final class PropertiesReader {
		private static final Pattern LINE = Pattern.compile("^(\\s*)([^=:\\s][^=:]*?)\\s*[=:]\\s*(.*?)\\s*$");
		private final String text;

		PropertiesReader(String text) {
			this.text = text;
		}

		@Nullable List<Entry> read() {
			List<Entry> entries = new ArrayList<>();
			List<String> section = new ArrayList<>();
			StringBuilder comment = new StringBuilder();
			int lines = 0;
			int at = 0;
			while (at < text.length()) {
				int lineEnd = text.indexOf('\n', at);
				lineEnd = lineEnd < 0 ? text.length() : lineEnd;
				String line = text.substring(at, lineEnd);
				if (line.endsWith("\r")) {
					line = line.substring(0, line.length() - 1);
				}
				String trimmed = line.strip();
				if (trimmed.isEmpty()) {
					comment.setLength(0);
				} else if (trimmed.startsWith("#") || trimmed.startsWith("!") || trimmed.startsWith(";")) {
					comment.append(trimmed.substring(1).strip()).append('\n');
				} else if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
					section = List.of(trimmed.substring(1, trimmed.length() - 1).strip());
					comment.setLength(0);
				} else {
					lines++;
					Matcher matcher = LINE.matcher(line);
					if (matcher.matches() && !line.endsWith("\\")) {
						String raw = matcher.group(3);
						int start = at + matcher.start(3);
						int end = start + raw.length();
						String value = unescape(raw);
						Type type = value.equals("true") || value.equals("false") ? Type.BOOLEAN : numberType(value);
						entries.add(entry(section, matcher.group(2).strip(), type == null ? Type.STRING : type, value, comment.toString(), start, end,
							type == null ? '"' : (char) 0));
					}
					comment.setLength(0);
				}
				at = lineEnd + 1;
			}
			// Mostly not key=value: free text, edited as text.
			return lines == 0 || entries.size() * 10 < lines * 8 ? null : entries;
		}

		private static String unescape(String raw) {
			if (raw.indexOf('\\') < 0) {
				return raw;
			}
			StringBuilder out = new StringBuilder();
			for (int i = 0; i < raw.length(); i++) {
				char c = raw.charAt(i);
				if (c != '\\' || i + 1 >= raw.length()) {
					out.append(c);
					continue;
				}
				char escaped = raw.charAt(++i);
				switch (escaped) {
					case 'n' -> out.append('\n');
					case 't' -> out.append('\t');
					case 'u' -> {
						out.append((char) Integer.parseInt(raw.substring(i + 1, i + 5), 16));
						i += 4;
					}
					default -> out.append(escaped);
				}
			}
			return out.toString();
		}
	}
}
