package dev.orbit.cosmetic.client.chat;

import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.emoji.Emojis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.ChatScreen;

import java.util.List;

/**
 * Emoji names typed in a message box: ":sob:" becomes the emoji at once, and while a name is being typed the emojis it
 * may be are offered over the box (click one, or Tab for the first, which is marked).
 */
public final class EmojiInput {
	private static final int ROW = 11;
	private static final int MOST = 7;
	/** What is offered now, and where. */
	private static List<Emojis.Emoji> offered = List.of();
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
				Emojis.Emoji picked = box == null ? null : at(mouseX, mouseY);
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

	/** Tab in the game's chat: the first emoji offered. False when none is (Tab then does what it does in Minecraft). */
	public static boolean tab(net.minecraft.client.gui.screens.Screen screen) {
		EditBox box = box(screen);
		return box != null && takes(box.getValue()) && tab(box);
	}

	/** Tab in a message box: writes the first emoji offered for what is being typed, if any is. */
	public static boolean tab(EditBox box) {
		Emojis.Emoji first = first(box.getValue().substring(0, box.getCursorPosition()));
		if (first != null) {
			put(box, first);
		}
		return first != null;
	}

	/** The first emoji offered for what is typed, or null. */
	public static Emojis.Emoji first(String typed) {
		String start = EmojiText.on() ? Emojis.typing(typed) : null;
		List<Emojis.Emoji> found = start == null ? List.of() : Emojis.suggest(start, 1);
		return found.isEmpty() ? null : found.get(0);
	}

	/** What is typed, its unfinished name replaced by an emoji. */
	public static String finish(String typed, Emojis.Emoji emoji) {
		return typed.substring(0, typed.lastIndexOf(':')) + emoji.text();
	}

	public static void put(EditBox box, Emojis.Emoji emoji) {
		int cursor = box.getCursorPosition();
		String done = finish(box.getValue().substring(0, cursor), emoji);
		set(box, done + box.getValue().substring(cursor), done.length());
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

	/** Offers emojis for what is typed, in a list that ends at {@code bottom}. */
	public static void draw(OrbitGraphics graphics, String typed, int left, int bottomY, int mouseX, int mouseY) {
		String start = EmojiText.on() ? Emojis.typing(typed) : null;
		offered = start == null ? List.of() : Emojis.suggest(start, MOST);
		if (offered.isEmpty()) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		width = offered.stream().mapToInt(emoji -> font.width(emoji.name())).max().orElse(0) + 34;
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
			if (i == 0) {
				// What Tab writes.
				graphics.fill(x, y, x + 1, y + ROW, Theme.RED);
			}
			graphics.text(font, offered.get(i).shown(), x + 3, y + 2, 0xFFFFFFFF, false);
			graphics.text(font, ":" + offered.get(i).name() + ":", x + 17, y + 2, Theme.MUTED, false);
		}
	}

	/** The emoji offered at a place, or null. */
	public static Emojis.Emoji at(double mouseX, double mouseY) {
		if (offered.isEmpty() || System.currentTimeMillis() - shownAt > 250) {
			return null;
		}
		int top = bottom - offered.size() * ROW;
		int row = (int) Math.floor((mouseY - top) / ROW);
		return mouseX >= x && mouseX < x + width && row >= 0 && row < offered.size() ? offered.get(row) : null;
	}
}
