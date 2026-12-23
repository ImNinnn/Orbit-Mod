package dev.orbit.cosmetic.client.gui.keyboard;

import com.mojang.blaze3d.platform.InputConstants;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Where the keys of a keyboard are, in key widths (a letter is 1 by 1): one of five sizes, as QWERTY (American, wide
 * Enter) or AZERTY (French, tall Enter and one more key by the left Shift). Minecraft names a key after its place on
 * a QWERTY keyboard whatever is printed on it, so both have the same names and only the labels differ.
 */
public final class KeyboardLayout {
	public enum Size {
		FULL("100%"), TENKEYLESS("80%"), COMPACT("75%"), SMALL("65%"), SIXTY("60%");

		public final String label;

		Size(String label) {
			this.label = label;
		}

		public Size next() {
			return values()[(ordinal() + 1) % values().length];
		}
	}

	/**
	 * A key: its place, and what it is to Minecraft, or null for one that cannot be bound (Escape always opens the
	 * menu, and Fn never leaves the keyboard). The tall Enter also reaches {@code notch} further left in its upper half.
	 */
	public record Key(InputConstants.@Nullable Key input, String label, float x, float y, float w, float h, float notch) {
	}

	/** What is printed on a French keyboard, by the name Minecraft gives the key. */
	private static final Map<String, String> AZERTY = Map.ofEntries(Map.entry("grave.accent", "²"), Map.entry("minus", ")"), Map.entry("q", "A"),
		Map.entry("w", "Z"), Map.entry("a", "Q"), Map.entry("z", "W"), Map.entry("left.bracket", "^"), Map.entry("right.bracket", "$"),
		Map.entry("semicolon", "M"), Map.entry("apostrophe", "ù"), Map.entry("backslash", "*"), Map.entry("m", ","), Map.entry("comma", ";"),
		Map.entry("period", ":"), Map.entry("slash", "!"));

	private final boolean azerty;
	private final List<Key> keys = new ArrayList<>();
	private float width;
	private float height;

	public KeyboardLayout(Size size, boolean azerty) {
		this.azerty = azerty;
		boolean big = size == Size.FULL || size == Size.TENKEYLESS;
		float top = big ? 1.25F : size == Size.COMPACT ? 1 : 0;
		if (big) {
			row(0, 0, "|Esc");
			row(2, 0, "f1|F1", "f2|F2", "f3|F3", "f4|F4");
			row(6.5F, 0, "f5|F5", "f6|F6", "f7|F7", "f8|F8");
			row(11, 0, "f9|F9", "f10|F10", "f11|F11", "f12|F12");
			row(15.25F, 0, "print.screen|PrtSc", "scroll.lock|ScrLk", "pause|Pause");
			row(15.25F, top, "insert|Ins", "home|Home", "page.up|PgUp");
			row(15.25F, top + 1, "delete|Del", "end|End", "page.down|PgDn");
			row(16.25F, top + 3, "up|↑");
			row(15.25F, top + 4, "left|←", "down|↓", "right|→");
		} else if (size == Size.COMPACT) {
			row(0, 0, "|Esc", "f1|F1", "f2|F2", "f3|F3", "f4|F4", "f5|F5", "f6|F6", "f7|F7", "f8|F8", "f9|F9", "f10|F10", "f11|F11", "f12|F12",
				"print.screen|PrtSc", "pause|Pause", "delete|Del");
		}
		if (size == Size.FULL) {
			row(18.5F, top, "num.lock|Num", "keypad.divide|/", "keypad.multiply|*", "keypad.subtract|-");
			row(18.5F, top + 1, "keypad.7|7", "keypad.8|8", "keypad.9|9");
			add("keypad.add", "+", 21.5F, top + 1, 1, 2, 0);
			row(18.5F, top + 2, "keypad.4|4", "keypad.5|5", "keypad.6|6");
			row(18.5F, top + 3, "keypad.1|1", "keypad.2|2", "keypad.3|3");
			add("keypad.enter", "Ent", 21.5F, top + 3, 1, 2, 0);
			//? if >=26.3 {
			row(18.5F, top + 4, "keypad.0|0|2", "keypad.period|.");
			//?} else
			/*row(18.5F, top + 4, "keypad.0|0|2", "keypad.decimal|.");*/
		}
		letters(top, size == Size.SMALL || size == Size.SIXTY, size == Size.COMPACT || size == Size.SMALL);
		if (big) {
			//? if >=26.3 {
			String menu = "application|Menu|1.25";
			//?} else
			/*String menu = "menu|Menu|1.25";*/
			row(0, top + 4, "left.control|Ctrl|1.25", "left.win|Win|1.25", "left.alt|Alt|1.25", "space||6.25", "right.alt|" + altGr() + "|1.25", "right.win|Win|1.25", menu,
				"right.control|Ctrl|1.25");
		} else if (size == Size.SIXTY) {
			row(0, top + 4, "left.control|Ctrl|1.25", "left.win|Win|1.25", "left.alt|Alt|1.25", "space||6.25", "right.alt|" + altGr() + "|1.25", "right.win|Win|1.25", "|Fn|1.25",
				"right.control|Ctrl|1.25");
		} else {
			// The arrows are part of the block, with a column of keys above them.
			row(0, top + 4, "left.control|Ctrl|1.25", "left.win|Win|1.25", "left.alt|Alt|1.25", "space||6.25", "right.alt|" + altGr(), "|Fn", "right.control|Ctrl",
				"left|←", "down|↓", "right|→");
			row(15, top, size == Size.COMPACT ? "home|Home" : "delete|Del");
			row(15, top + 1, "page.up|PgUp");
			row(15, top + 2, "page.down|PgDn");
			row(14, top + 3, "up|↑", "end|End");
		}
		for (Key key : keys) {
			width = Math.max(width, key.x() + key.w());
			height = Math.max(height, key.y() + key.h());
		}
	}

	private String altGr() {
		return azerty ? "AltGr" : "Alt";
	}

	/** The four rows from the digits to the Shift keys. */
	private void letters(float top, boolean escapeFirst, boolean shortShift) {
		row(0, top, escapeFirst ? "|Esc" : "grave.accent|`", "1|1", "2|2", "3|3", "4|4", "5|5", "6|6", "7|7", "8|8", "9|9", "0|0", "minus|-", "equal|=",
			"backspace|Back|2");
		row(0, top + 1, "tab|Tab|1.5", "q|Q", "w|W", "e|E", "r|R", "t|T", "y|Y", "u|U", "i|I", "o|O", "p|P", "left.bracket|[", "right.bracket|]");
		row(0, top + 2, "caps.lock|Caps|1.75", "a|A", "s|S", "d|D", "f|F", "g|G", "h|H", "j|J", "k|K", "l|L", "semicolon|;", "apostrophe|'");
		String rightShift = "right.shift|Shift|" + (shortShift ? "1.75" : "2.75");
		String[] lower = {"z|Z", "x|X", "c|C", "v|V", "b|B", "n|N", "m|M", "comma|,", "period|.", "slash|/", rightShift};
		if (azerty) {
			row(12.75F, top + 2, "backslash|\\");
			add("enter", "Enter", 13.75F, top + 1, 1.25F, 2, 0.25F);
			row(0, top + 3, "left.shift|Shift|1.25", extraKey() + "|<");
		} else {
			row(13.5F, top + 1, "backslash|\\|1.5");
			row(12.75F, top + 2, "enter|Enter|2.25");
			row(0, top + 3, "left.shift|Shift|2.25");
		}
		row(2.25F, top + 3, lower);
	}

	/** The key between the left Shift and the letters: before 26.3 Windows reports it as another one than Linux and macOS. */
	private static String extraKey() {
		//? if >=26.3 {
		return "world.1";
		//?} else
		/*return System.getProperty("os.name", "").startsWith("Windows") ? "world.2" : "world.1";*/
	}

	/** Keys side by side from {@code x}: "name|label", or "name|label|width". No name: a key that cannot be bound. */
	private void row(float x, float y, String... entries) {
		for (String entry : entries) {
			String[] parts = entry.split("\\|", -1);
			float w = parts.length > 2 ? Float.parseFloat(parts[2]) : 1;
			add(parts[0], parts[1], x, y, w, 1, 0);
			x += w;
		}
	}

	private void add(String name, String label, float x, float y, float w, float h, float notch) {
		InputConstants.Key input = name.isEmpty() ? null : InputConstants.getKey("key.keyboard." + name);
		keys.add(new Key(input, azerty ? AZERTY.getOrDefault(name, label) : label, x, y, w, h, notch));
	}

	public List<Key> keys() {
		return keys;
	}

	/** In key widths. */
	public float width() {
		return width;
	}

	public float height() {
		return height;
	}

	/** Whether this computer types on an AZERTY keyboard: its key in Q's place writes an A. */
	public static boolean computerIsAzerty() {
		return InputConstants.getKey("key.keyboard.q").getDisplayName().getString().equalsIgnoreCase("a");
	}
}
