package dev.orbit.cosmetic.client.chat;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.common.emoji.Emojis;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Emojis in the game's texts, and texts cut at a place with their looks kept. */
public final class EmojiText {
	private record Run(String text, Style style) {
	}

	private EmojiText() {
	}

	public static boolean on() {
		return OrbitClient.get().config().emojis;
	}

	/** A text as it is shown. */
	public static String display(String text) {
		return on() ? Emojis.display(text) : text;
	}

	private static List<Run> runs(Component component) {
		List<Run> runs = new ArrayList<>();
		// (26.4 named the visit without a length limit "visitUnbounded".)
		//? if >=26.4 {
		/*component.visitUnbounded((FormattedText.StyledContentConsumer<Object>) (style, text) -> {
		*///?} else {
		component.visit((FormattedText.StyledContentConsumer<Object>) (style, text) -> {
		//?}
			addRuns(runs, text, style);
			return Optional.empty();
		}, Style.EMPTY);
		return runs;
	}

	/** A text's parts: some servers write colours as codes in it ("\u00A77Alex"), which become its style. */
	private static void addRuns(List<Run> runs, String text, Style style) {
		if (text.indexOf('\u00A7') < 0) {
			runs.add(new Run(text, style));
			return;
		}
		Style now = style;
		int start = 0;
		for (int i = 0; i <= text.length(); i++) {
			boolean end = i == text.length();
			if (!end && (text.charAt(i) != '\u00A7' || i + 1 == text.length())) {
				continue;
			}
			if (i > start) {
				runs.add(new Run(text.substring(start, i), now));
			}
			if (!end) {
				ChatFormatting code = ChatFormatting.getByCode(text.charAt(i + 1));
				now = code == null ? now : code == ChatFormatting.RESET ? style : now.applyLegacyFormat(code);
				i++;
				start = i + 1;
			}
		}
	}

	/** The component with its emojis as they are shown, in their own colours; the same one when it has none. */
	public static Component display(Component component) {
		if (!on()) {
			return component;
		}
		List<Run> runs = runs(component);
		boolean any = false;
		for (Run run : runs) {
			any |= !Emojis.display(run.text()).equals(run.text()) || run.text().codePoints().anyMatch(Emojis::isShown);
		}
		if (!any) {
			return component;
		}
		MutableComponent out = Component.empty();
		for (Run run : runs) {
			String shown = Emojis.display(run.text());
			int start = 0;
			boolean emoji = false;
			for (int i = 0; i <= shown.length(); ) {
				boolean end = i == shown.length();
				int point = end ? 0 : shown.codePointAt(i);
				boolean now = !end && Emojis.isShown(point);
				if (end || now != emoji) {
					if (i > start) {
						// White: a text's colour would tint the picture.
						out.append(Component.literal(shown.substring(start, i)).withStyle(emoji ? run.style().withColor(0xFFFFFF) : run.style()));
					}
					start = i;
					emoji = now;
				}
				i += end ? 1 : Character.charCount(point);
			}
		}
		return out;
	}

	/**
	 * A component's text as {@link #part} counts it. (Not {@code getString()}: a picture in a text, such as a player's
	 * head, is one character where it is drawn and a whole description there.)
	 */
	public static String plain(Component component) {
		StringBuilder out = new StringBuilder();
		runs(component).forEach(run -> out.append(run.text()));
		return out.toString();
	}

	/** The part of a component from a character on, or up to one, with its looks. */
	public static MutableComponent part(Component component, int from, int to) {
		MutableComponent out = Component.empty();
		int at = 0;
		for (Run run : runs(component)) {
			int start = Math.max(from - at, 0);
			int end = Math.min(to - at, run.text().length());
			if (start < end) {
				out.append(Component.literal(run.text().substring(start, end)).withStyle(run.style()));
			}
			at += run.text().length();
		}
		return out;
	}
}
