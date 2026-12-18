package dev.orbit.cosmetic.client.chat;

import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.emoji.Emojis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.ChatScreen;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * What a message box offers while typing. Emoji names: ":sob:" becomes the emoji at once, and while a name is being typed
 * the emojis it may be are offered over the box (click one, or Tab for the first, which is marked). Player names: Tab
 * on a word writes the first player whose name starts with it (on the server, the friends, the chat's members), Tab
 * again the next one, with the others offered over the box; a word starting with {@code @} offers them as it is typed.
 */
public final class EmojiInput {
	private static final int ROW = 11;
	private static final int MOST = 7;

	/** Something offered: an emoji, or a player's name. */
	public record Offer(Emojis.@Nullable Emoji emoji, @Nullable String name) {
	}

	/** What is offered now, and where. */
	private static List<Offer> offered = List.of();
	/** Which of them Tab writes (marked). */
	private static int marked;
	private static int x;
	private static int bottom;
	private static int width;
	private static long shownAt;

	private EmojiInput() {
	}

	public static void register() {
		OrbitPlatform.onScreenOpened((screen, hooks) -> {
			if (!(screen instanceof ChatScreen)) {
				return;
			}
			hooks.afterDraw((graphics, mouseX, mouseY, partialTick) -> {
				EditBox box = box(screen);
				if (box != null && takes(box.getValue())) {
					replace(box);
					graphics.layer();
					draw(graphics, box.getValue().substring(0, box.getCursorPosition()), 4, box.getY() - 6, mouseX, mouseY);
				}
			});
			hooks.onClick((mouseX, mouseY) -> {
				EditBox box = box(screen);
				Offer picked = box == null ? null : at(mouseX, mouseY);
				if (picked != null) {
					put(box, picked);
				}
				return picked != null;
			});
		});
	}

	private static EditBox box(net.minecraft.client.gui.screens.Screen screen) {
		for (var child : screen.children()) {
			if (child instanceof EditBox box) {
				return box;
			}
		}
		return null;
	}

	/** Tab in the game's chat: an emoji or a player's name. False when there is none (Tab then does what it does in Minecraft). */
	public static boolean tab(net.minecraft.client.gui.screens.Screen screen) {
		EditBox box = box(screen);
		return box != null && takes(box.getValue()) && tab(box);
	}

	/** Tab in a message box: writes the first emoji offered for what is being typed, else the next player name. */
	public static boolean tab(EditBox box) {
		int cursor = box.getCursorPosition();
		String typed = box.getValue().substring(0, cursor);
		Offer offer = first(typed);
		if (offer == null) {
			return false;
		}
		String done = finish(typed, offer);
		set(box, done + box.getValue().substring(cursor), done.length());
		return true;
	}

	/**
	 * What Tab writes for what is typed: the first emoji offered, else the next player name (after the one Tab wrote
	 * last, when the text still ends with it), or null. It is then written with {@link #finish}.
	 */
	public static @Nullable Offer first(String typed) {
		String start = EmojiText.on() ? Emojis.typing(typed) : null;
		List<Emojis.Emoji> found = start == null ? List.of() : Emojis.suggest(start, 1);
		if (!found.isEmpty()) {
			return new Offer(found.get(0), null);
		}
		List<String> names;
		int next;
		if (cycle != null && typed.equals(cycle.before + cycle.names.get(cycle.index))) {
			names = cycle.names;
			next = (cycle.index + 1) % names.size();
		} else {
			String word = word(typed);
			names = word == null ? List.of() : names(word.startsWith("@") ? word.substring(1) : word);
			next = 0;
			if (names.isEmpty()) {
				return null;
			}
			cycle = new Cycle(typed.substring(0, typed.length() - word.length()), names, -1);
		}
		cycle = new Cycle(cycle.before, names, next);
		return new Offer(null, names.get(next));
	}

	/** Names written by Tab in turn: the text before the word, the names for it, and which one is written now. */
	private record Cycle(String before, List<String> names, int index) {
	}

	private static @Nullable Cycle cycle;

	/** The word being typed (from the last space), or null when there is none. */
	private static @Nullable String word(String typed) {
		int space = Math.max(typed.lastIndexOf(' '), typed.lastIndexOf('\n'));
		String word = typed.substring(space + 1);
		return word.isEmpty() || word.length() > 17 || !word.matches("@?[A-Za-z0-9_]*") ? null : word;
	}

	/**
	 * Player names that start with {@code start} (any case), then those that hold it: the players on the server, Orbit
	 * friends and the members of the party and groups.
	 */
	static List<String> names(String start) {
		Set<String> all = new LinkedHashSet<>();
		Minecraft minecraft = Minecraft.getInstance();
		var connection = minecraft.getConnection();
		if (connection != null) {
			for (var info : connection.getOnlinePlayers()) {
				all.add(info.getProfile().name());
			}
		}
		try {
			var social = dev.orbit.cosmetic.client.OrbitClient.get().social();
			social.friends().forEach(person -> all.add(person.name()));
			var party = social.party();
			if (party != null) {
				party.members().forEach(person -> all.add(person.name()));
			}
			social.groups().forEach(group -> group.members().forEach(person -> all.add(person.name())));
		} catch (RuntimeException e) {
			// Orbit's social data not ready: the server's players only.
		}
		String lower = start.toLowerCase(Locale.ROOT);
		List<String> starting = new ArrayList<>();
		List<String> holding = new ArrayList<>();
		for (String name : all) {
			if (name == null || name.isEmpty() || name.equalsIgnoreCase(start)) {
				continue;
			}
			String low = name.toLowerCase(Locale.ROOT);
			if (low.startsWith(lower)) {
				starting.add(name);
			} else if (!lower.isEmpty() && low.contains(lower)) {
				holding.add(name);
			}
		}
		starting.sort(String.CASE_INSENSITIVE_ORDER);
		holding.sort(String.CASE_INSENSITIVE_ORDER);
		starting.addAll(holding);
		return starting;
	}

	/** What is typed, its unfinished emoji name or word replaced by what was offered. */
	public static String finish(String typed, Offer offer) {
		if (offer.emoji() != null) {
			return typed.substring(0, typed.lastIndexOf(':')) + offer.emoji().text();
		}
		if (cycle != null && cycle.names.contains(offer.name()) && typed.startsWith(cycle.before)) {
			return cycle.before + offer.name();
		}
		String word = word(typed);
		return typed.substring(0, typed.length() - (word == null ? 0 : word.length())) + offer.name();
	}

	public static void put(EditBox box, Offer offer) {
		int cursor = box.getCursorPosition();
		String done = finish(box.getValue().substring(0, cursor), offer);
		if (offer.name() != null) {
			// Picked: the next Tab starts again from what is typed.
			cycle = null;
			done += " ";
		}
		set(box, done + box.getValue().substring(cursor), done.length());
	}

	/** Picked with the mouse in a box that is not an EditBox (all of its text typed so far). */
	public static String picked(String typed, Offer offer) {
		String done = finish(typed, offer);
		if (offer.name() != null) {
			cycle = null;
			done += " ";
		}
		return done;
	}

	/** Commands are left as typed (they may hold such names), but for the ones that are messages. */
	private static boolean takes(String text) {
		return EmojiText.on() && (!text.startsWith("/") || isMessageCommand(text));
	}

	/** A command whose rest is a message. */
	static boolean isMessageCommand(String text) {
		return text.matches("/(msg|tell|w|r|me|say|teammsg|tm|reply|whisper|g|gc|p|pc|party|ac|pchat|gchat|shout)\\s.*");
	}

	private static void set(EditBox box, String text, int cursor) {
		box.setValue(text);
		box.setCursorPosition(Math.min(cursor, box.getValue().length()));
		box.setHighlightPos(box.getCursorPosition());
	}

	/** Finished names in a box become emojis. */
	public static void replace(EditBox box) {
		String text = box.getValue();
		int cursor = box.getCursorPosition();
		if (!EmojiText.on() || text.indexOf(':') < 0) {
			return;
		}
		String before = Emojis.typed(text.substring(0, cursor));
		if (!before.equals(text.substring(0, cursor))) {
			set(box, before + text.substring(cursor), before.length());
		}
	}

	/** The same in a box of several lines (the cursor goes to the end). */
	public static void replace(MultiLineEditBox box) {
		String typed = EmojiText.on() ? Emojis.typed(box.getValue()) : box.getValue();
		if (!typed.equals(box.getValue())) {
			box.setValue(typed);
		}
	}

	/** What is offered for what is typed, and which one Tab writes (or wrote). */
	private static List<Offer> offers(String typed) {
		String start = EmojiText.on() ? Emojis.typing(typed) : null;
		if (start != null) {
			marked = 0;
			return Emojis.suggest(start, MOST).stream().map(emoji -> new Offer(emoji, null)).toList();
		}
		List<String> names;
		if (cycle != null && cycle.index >= 0 && typed.equals(cycle.before + cycle.names.get(cycle.index))) {
			// Tab wrote one of them: the others are offered too, the one written marked.
			names = cycle.names;
			marked = cycle.index;
		} else {
			String word = word(typed);
			names = word != null && word.startsWith("@") ? names(word.substring(1)) : List.of();
			marked = 0;
		}
		int from = Math.max(0, Math.min(marked - MOST / 2, names.size() - MOST));
		marked -= from;
		return names.subList(from, Math.min(names.size(), from + MOST)).stream().map(name -> new Offer(null, name)).toList();
	}

	/** Offers emojis or names for what is typed, in a list that ends at {@code bottom}. */
	public static void draw(OrbitGraphics graphics, String typed, int left, int bottomY, int mouseX, int mouseY) {
		offered = offers(typed);
		if (offered.isEmpty()) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		width = offered.stream().mapToInt(offer -> offer.emoji() != null ? font.width(offer.emoji().name()) + 34 : font.width(offer.name()) + 10).max().orElse(0);
		x = left;
		bottom = bottomY;
		shownAt = System.currentTimeMillis();
		int top = bottom - offered.size() * ROW;
		Theme.panel(graphics, x - 1, top - 2, width + 2, offered.size() * ROW + 4, Theme.PANEL);
		for (int i = 0; i < offered.size(); i++) {
			int y = top + i * ROW;
			if (Theme.inside(mouseX, mouseY, x, y, width, ROW)) {
				graphics.fill(x, y, x + width, y + ROW, Theme.PANEL_HOVER);
			}
			if (i == marked) {
				// What Tab writes.
				graphics.fill(x, y, x + 1, y + ROW, Theme.RED);
			}
			Offer offer = offered.get(i);
			if (offer.emoji() != null) {
				graphics.text(font, offer.emoji().shown(), x + 3, y + 2, 0xFFFFFFFF, false);
				graphics.text(font, ":" + offer.emoji().name() + ":", x + 17, y + 2, Theme.MUTED, false);
			} else {
				graphics.text(font, offer.name(), x + 5, y + 2, i == marked ? Theme.TEXT : Theme.MUTED, false);
			}
		}
	}

	/** What is offered at a place, or null. */
	public static @Nullable Offer at(double mouseX, double mouseY) {
		if (offered.isEmpty() || System.currentTimeMillis() - shownAt > 250) {
			return null;
		}
		int top = bottom - offered.size() * ROW;
		int row = (int) Math.floor((mouseY - top) / ROW);
		return mouseX >= x && mouseX < x + width && row >= 0 && row < offered.size() ? offered.get(row) : null;
	}
}
