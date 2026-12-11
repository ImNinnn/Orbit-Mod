package dev.orbit.cosmetic.client.chat;

import com.google.gson.JsonObject;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.OrbitKeys;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.hud.HudComponent;
import dev.orbit.cosmetic.client.hud.HudLayout;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.client.social.ConversationView;
import dev.orbit.cosmetic.client.social.Social;
import dev.orbit.cosmetic.client.social.SocialPopups;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.common.util.Lists;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The game's chat with tabs, while the HUD has the chat tabs component: "Here" is the game's own chat as it is (with
 * Orbit's emojis), "Party" the party's conversation, and "Friends" the list of conversations, any of which opens in
 * the chat itself. It stands where the game's chat does, with its width, height and scale; with the chat open the
 * tabs show over it, and what is typed goes to the conversation shown (commands still go to the game; on the list,
 * it searches). While playing, the tab's new messages show and fade as the game's do.
 */
public final class ChatTabs {
	private enum Tab {
		HERE, PARTY, FRIENDS
	}

	/** The tab bar's height, and a row of the friends list. */
	private static final int TABS = 18;
	private static final int ROW = 26;
	private static final int HEADER = 18;
	/** The chat's background while it is open. */
	private static final int PANEL = 0xE8101013;
	/** How long a message shows while playing (as the game's: 10 seconds, then it fades). */
	private static final double SHOWN_SECONDS = 10;

	private static Tab tab = Tab.HERE;
	/** The conversation open in the Friends tab, or null for the list. */
	private static @Nullable UUID open;
	private static int scroll;
	/** The open tab glides as it scrolls. */
	private static final dev.orbit.cosmetic.client.gui.ui.SmoothScroll smooth = new dev.orbit.cosmetic.client.gui.ui.SmoothScroll(() -> scroll, v -> scroll = (int) Math.round(v), null);
	private static int maxScroll;
	/** Server messages that came while another tab was shown. */
	private static int unseenHere;
	/** The conversation marked as seen by the chat (shown while it is open), or null. */
	private static @Nullable UUID viewed;
	/** The hint the chat's text field was given last (so the game's own is not touched otherwise). */
	private static @Nullable String hinted;

	private ChatTabs() {
	}

	// ---------------------------------------------------------------- state

	/** The component that gives the chat its tabs, or null. */
	public static @Nullable HudComponent component() {
		if (HudLayout.allHidden() || Minecraft.getInstance().level == null) {
			return null;
		}
		for (HudComponent component : HudLayout.components()) {
			if (component.type == HudComponent.Type.CHAT_TABS) {
				return component.hidden ? null : component;
			}
		}
		return null;
	}

	public static boolean active() {
		return component() != null;
	}

	/** Whether the chat is open (or peeked at): the tabs show, and every message. */
	private static boolean focused() {
		return Compat.screen() instanceof ChatScreen || OrbitKeys.peekingChat();
	}

	private static Social social() {
		return OrbitClient.get().social();
	}

	/** The conversation the chat shows: the party's, or the one open in Friends; null for the game's chat or the list. */
	private static @Nullable UUID conversation() {
		if (tab == Tab.PARTY) {
			Social.Party party = social().party();
			return party == null ? null : party.chat();
		}
		return tab == Tab.FRIENDS ? open : null;
	}

	/** Whether Orbit draws the chat now, in place of the game (which then draws nothing and has nothing to click). */
	public static boolean replacesGame() {
		if (!active()) {
			return false;
		}
		return focused() ? tab != Tab.HERE : conversation() != null;
	}

	/** A message arrived in the game's chat. */
	public static void serverMessage() {
		if (tab != Tab.HERE && active()) {
			unseenHere++;
		}
	}

	private static void show(Tab to) {
		if (to == Tab.FRIENDS && tab == Tab.FRIENDS) {
			open = null;
		}
		tab = to;
		scroll = 0;
		if (to == Tab.HERE) {
			unseenHere = 0;
		}
		clearInput();
	}

	/** Every tick: the conversation shown in the open chat is seen; the text field says where it writes to. */
	public static void tick() {
		Screen screen = Compat.screen();
		boolean open = active() && screen instanceof ChatScreen;
		UUID shown = open ? conversation() : null;
		if (tab == Tab.HERE && active()) {
			unseenHere = 0;
		}
		Social social = social();
		if (!java.util.Objects.equals(shown, viewed)) {
			if (viewed != null && social.isViewing(viewed)) {
				social.view(null);
			}
			if (shown != null) {
				social.view(shown);
			}
			viewed = shown;
		}
		if (open) {
			EditBox box = input(screen);
			String hint = hint();
			if (box != null && !java.util.Objects.equals(hint, hinted)) {
				box.setHint(hint == null ? Component.empty() : Component.literal(hint).withStyle(ChatFormatting.DARK_GRAY));
				hinted = hint;
			}
		} else {
			hinted = null;
		}
	}

	/** What the text field says while it is empty, or null for the game's chat. */
	private static @Nullable String hint() {
		if (tab == Tab.HERE) {
			return null;
		}
		if (tab == Tab.FRIENDS && open == null) {
			return Component.translatable("orbit_cosmetic.chat_tabs.search").getString();
		}
		UUID chat = conversation();
		if (chat == null) {
			return Component.translatable("orbit_cosmetic.chat_tabs.no_party").getString();
		}
		if (tab == Tab.PARTY) {
			return Component.translatable("orbit_cosmetic.chat_tabs.message_party").getString();
		}
		return Component.translatable("orbit_cosmetic.social.message_to", social().nameOf(chat)).getString();
	}

	private static @Nullable EditBox input(@Nullable Screen screen) {
		if (screen == null) {
			return null;
		}
		for (var child : screen.children()) {
			if (child instanceof EditBox box) {
				return box;
			}
		}
		return null;
	}

	private static void clearInput() {
		EditBox box = input(Compat.screen());
		if (box != null && Compat.screen() instanceof ChatScreen) {
			box.setValue("");
		}
	}

	/**
	 * Enter in the chat: what is typed goes to the conversation shown (or opens the first friend found, on the list).
	 * True when it was used here; false leaves it to the game (its own chat, and commands).
	 */
	public static boolean enter(Screen screen) {
		if (!active() || tab == Tab.HERE) {
			return false;
		}
		EditBox box = input(screen);
		if (box == null) {
			return false;
		}
		String text = box.getValue().strip();
		if (text.startsWith("/")) {
			return false;
		}
		if (tab == Tab.FRIENDS && open == null) {
			List<Social.Person> found = listed(text);
			if (!found.isEmpty()) {
				openConversation(found.get(0).uuid());
			}
			return true;
		}
		UUID chat = conversation();
		if (chat == null || text.isEmpty() || Social.isOrbit(chat)) {
			return true;
		}
		JsonObject content = new JsonObject();
		content.addProperty("text", text);
		social().send(List.of(chat), content, null, () -> {
		});
		box.setValue("");
		scroll = 0;
		// As the game's chat does once a message is sent.
		Compat.setScreen(null);
		return true;
	}

	private static void openConversation(UUID chat) {
		open = chat;
		scroll = 0;
		clearInput();
	}

	/** The conversations the list shows, newest first, those matching what is typed (the party's is its own tab). */
	private static List<Social.Person> listed(String search) {
		String wanted = search.strip().toLowerCase(Locale.ROOT);
		List<Social.Person> list = new ArrayList<>();
		for (Social.Person person : social().conversations()) {
			if (wanted.isEmpty() || person.name().toLowerCase(Locale.ROOT).contains(wanted)) {
				list.add(person);
			}
		}
		return list;
	}

	private static String typed() {
		EditBox box = input(Compat.screen());
		return box == null ? "" : box.getValue();
	}

	// ---------------------------------------------------------------- where it is

	private static float chatScale() {
		return Minecraft.getInstance().options.chatScale().get().floatValue();
	}

	/** The game's chat, as last drawn (its lines decide where the tabs are over it). */
	private static @Nullable ChatComponent gameChat;

	/**
	 * Where the tab bar's top is: over the chat's area for Orbit's tabs; for the game's chat, just over its top line
	 * (as many lines as it shows, open).
	 */
	private static int tabsTop(int[] area) {
		int bottom = area[1] + area[3];
		if (tab != Tab.HERE) {
			return area[1] - TABS;
		}
		ChatComponent game = gameChat;
		int lines = 0;
		if (game != null) {
			lines = Math.min(((dev.orbit.cosmetic.client.mixin.ChatComponentAccessor) game).orbit$lines().size(), game.getLinesPerPage());
		}
		double spacing = Minecraft.getInstance().options.chatLineSpacing().get();
		int lineHeight = (int) (9.0 * (spacing + 1.0));
		return Math.max(0, bottom - Math.round(lines * lineHeight * chatScale()) - TABS);
	}

	/** The game's chat, open, on the screen: {left, top, width, height}. */
	private static int[] chatArea(int screenWidth, int screenHeight) {
		var options = Minecraft.getInstance().options;
		float scale = chatScale();
		// As wide as the game draws its lines' background: 4 before them and 8 after, in the chat's scale.
		int width = Math.round((float) (Math.ceil(ChatComponent.getWidth(options.chatWidth().get()) / scale) + 12) * scale);
		int height = Math.round(ChatComponent.getHeight(options.chatHeightFocused().get()) * scale);
		int bottom = screenHeight - 40;
		int top = Math.max(TABS + 2, bottom - height);
		return new int[] {0, top, Math.max(120, width), bottom - top};
	}

	/**
	 * The game's chat as it shows now: open, its whole area; closed, only its lines still showing (each for 10 seconds,
	 * as many as fit in the closed chat), none at its bottom. {left, top, width, height}.
	 */
	public static int[] shownArea(int screenWidth, int screenHeight) {
		int[] area = chatArea(screenWidth, screenHeight);
		if (Compat.screen() instanceof ChatScreen) {
			return area;
		}
		Minecraft minecraft = Minecraft.getInstance();
		double spacing = minecraft.options.chatLineSpacing().get();
		int lineHeight = (int) (9.0 * (spacing + 1.0));
		int most = ChatComponent.getHeight(minecraft.options.chatHeightUnfocused().get()) / Math.max(1, lineHeight);
		//? if >=26.2 {
		int now = minecraft.gui.hud.getGuiTicks();
		//?} else
		/*int now = minecraft.gui.getGuiTicks();*/
		int lines = 0;
		if (gameChat != null) {
			for (Object line : ((dev.orbit.cosmetic.client.mixin.ChatComponentAccessor) gameChat).orbit$lines()) {
				// Newest first: the first one gone means the rest are too.
				if (lines >= most || !(line instanceof net.minecraft.client.multiplayer.chat.GuiMessage.Line shown) || now - shown.addedTime() >= 200) {
					break;
				}
				lines++;
			}
		}
		int height = Math.min(area[3], Math.round(lines * lineHeight * chatScale()));
		return new int[] {area[0], area[1] + area[3] - height, area[2], height};
	}

	/** Where the component stands (the chat and its tabs over it): {left, top, width, height}. */
	public static int[] bounds(int screenWidth, int screenHeight) {
		int[] chat = chatArea(screenWidth, screenHeight);
		return new int[] {chat[0], chat[1] - TABS, chat[2], chat[3] + TABS};
	}

	// ---------------------------------------------------------------- drawing

	/**
	 * Draws the chat's tabs (and what Orbit shows in place of the game's chat) before the game draws its chat; true
	 * when the game's chat is not drawn now.
	 */
	public static boolean draw(OrbitGraphics graphics, ChatComponent game, int mouseX, int mouseY) {
		gameChat = game;
		smooth.step();
		HudComponent component = component();
		if (component == null) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		int screenW = minecraft.getWindow().getGuiScaledWidth();
		int screenH = minecraft.getWindow().getGuiScaledHeight();
		int[] area = chatArea(screenW, screenH);
		int x = area[0];
		int top = area[1];
		int w = area[2];
		int bottom = top + area[3];
		if (!focused()) {
			UUID chat = conversation();
			if (chat == null) {
				return false;
			}
			drawRecent(graphics, component, chat, x, top, w, bottom);
			return true;
		}
		if (tab == Tab.HERE) {
			// The game's own chat as it is, the tabs just over its top line.
			int tabsTop = tabsTop(area);
			if (component.background) {
				// As see-through as the game's lines under it (its text background opacity), not Orbit's darker panel.
				int opacity = Math.round(minecraft.options.textBackgroundOpacity().get().floatValue() * 255);
				graphics.fill(x, tabsTop, x + w, tabsTop + TABS, opacity << 24);
			}
			drawTabs(graphics, component, x, tabsTop, w, mouseX, mouseY);
			graphics.layer();
			return false;
		}
		if (component.background) {
			graphics.fill(x, top - TABS, x + w, bottom + 2, PANEL);
		}
		drawTabs(graphics, component, x, top - TABS, w, mouseX, mouseY);
		switch (tab) {
			case HERE -> {
				return false;
			}
			case PARTY -> {
				UUID chat = conversation();
				if (chat == null) {
					drawNoParty(graphics, x, top, w, bottom);
				} else {
					drawConversation(graphics, component, chat, x, top, w, bottom, false, mouseX, mouseY);
				}
			}
			case FRIENDS -> {
				if (open != null) {
					drawConversation(graphics, component, open, x, top, w, bottom, true, mouseX, mouseY);
				} else {
					drawList(graphics, component, x, top, w, bottom, mouseX, mouseY);
				}
			}
		}
		return true;
	}

	private static void drawTabs(OrbitGraphics graphics, HudComponent component, int x, int y, int w, int mouseX, int mouseY) {
		Font font = Minecraft.getInstance().font;
		Tab[] tabs = Tab.values();
		int each = w / tabs.length;
		graphics.fill(x, y + TABS - 1, x + w, y + TABS, Theme.BORDER);
		for (int i = 0; i < tabs.length; i++) {
			Tab one = tabs[i];
			int tx = x + i * each;
			int tw = i == tabs.length - 1 ? w - i * each : each;
			boolean selected = one == tab;
			boolean hot = Theme.inside(mouseX, mouseY, tx, y, tw, TABS);
			if (hot && !selected) {
				graphics.fill(tx, y, tx + tw, y + TABS - 1, 0x20FFFFFF);
			}
			if (i > 0) {
				graphics.fill(tx, y + 4, tx + 1, y + TABS - 5, Theme.BORDER);
			}
			Component label = Component.translatable("orbit_cosmetic.chat_tabs." + one.name().toLowerCase(Locale.ROOT));
			boolean news = !selected && news(one);
			int lw = font.width(label) + (news ? 7 : 0);
			int lx = tx + (tw - lw) / 2;
			if (news) {
				dot(graphics, lx, y + 6, 0xFFFFFFFF);
				lx += 7;
			}
			graphics.text(font, label, lx, y + 5, selected ? Theme.TEXT : Theme.MUTED, false);
			if (selected) {
				graphics.fill(tx + 2, y + TABS - 2, tx + tw - 2, y + TABS, 0xFF000000 | component.accent);
			}
		}
	}

	/** A round dot, 5 pixels across, for news. */
	private static void dot(OrbitGraphics graphics, int x, int y, int color) {
		graphics.fill(x + 1, y, x + 4, y + 5, color);
		graphics.fill(x, y + 1, x + 5, y + 4, color);
	}

	/** Whether a tab has messages not seen yet. */
	private static boolean news(Tab one) {
		Social social = social();
		Social.Party party = social.party();
		int partyUnread = party == null ? 0 : social.unread(party.chat());
		return switch (one) {
			case HERE -> unseenHere > 0;
			case PARTY -> partyUnread > 0;
			case FRIENDS -> social.unreadTotal() - partyUnread > 0;
		};
	}

	private static void drawNoParty(OrbitGraphics graphics, int x, int top, int w, int bottom) {
		Font font = Minecraft.getInstance().font;
		int middle = (top + bottom) / 2;
		graphics.centeredText(font, Component.translatable("orbit_cosmetic.chat_tabs.no_party"), x + w / 2, middle - 10, Theme.TEXT);
		graphics.centeredText(font, Component.translatable("orbit_cosmetic.chat_tabs.no_party.hint"), x + w / 2, middle + 2, Theme.MUTED);
	}

	private static void drawConversation(OrbitGraphics graphics, HudComponent component, UUID chat, int x, int top, int w, int bottom, boolean header, int mouseX,
		int mouseY) {
		Font font = Minecraft.getInstance().font;
		Social social = social();
		if (header) {
			// Back to the list, the face and the name.
			boolean hot = Theme.inside(mouseX, mouseY, x, top, 16, HEADER);
			Theme.icon(graphics, "chevron_left", x + 4, top + 4, hot ? Theme.TEXT : Theme.MUTED);
			String name = social.nameOf(chat);
			Social.Person person = social.friend(chat);
			if (person != null) {
				name = person.name();
			}
			SocialPopups.face(graphics, chat, name, x + 17, top + 4, 10);
			graphics.text(font, Theme.clip(font, Component.literal(name).withStyle(ChatFormatting.BOLD), w - 40), x + 31, top + 5, Theme.TEXT, false);
			graphics.fill(x, top + HEADER - 1, x + w, top + HEADER, Theme.BORDER);
			top += HEADER;
		}
		List<Social.Entry> entries = social.chat(chat);
		int height = ConversationView.draw(graphics, entries, social.isGroup(chat), x, top + 1, w, bottom, scroll, 0xFF000000 | component.accent, 0xFF000000 | component.color, 0, 0, 1);
		maxScroll = Math.max(0, height - (bottom - top) + 4);
		scroll = Clamp.clamp(scroll, 0, maxScroll);
		if (entries.isEmpty()) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.social.say_hi").withStyle(ChatFormatting.GRAY), x + w / 2, (top + bottom) / 2 - 4, Theme.TEXT);
		}
	}

	private static void drawList(OrbitGraphics graphics, HudComponent component, int x, int top, int w, int bottom, int mouseX, int mouseY) {
		Font font = Minecraft.getInstance().font;
		Social social = social();
		// What is typed searches (the field is the chat's own, under the list).
		String search = typed();
		Theme.panel(graphics, x + 4, top + 3, w - 8, 13, 0x40FFFFFF);
		Theme.icon(graphics, "search", x + 7, top + 5, Theme.MUTED);
		Component searchText = search.isEmpty() ? Component.translatable("orbit_cosmetic.chat_tabs.search") : Component.literal(search);
		graphics.text(font, Theme.clip(font, searchText, w - 30), x + 19, top + 6, search.isEmpty() ? Theme.FAINT : Theme.TEXT, false);
		int listTop = top + 19;
		List<Social.Person> people = listed(search);
		maxScroll = Math.max(0, people.size() * ROW - (bottom - listTop));
		scroll = Clamp.clamp(scroll, 0, maxScroll);
		if (people.isEmpty()) {
			Component empty = Component.translatable(!social.isLoaded() ? "orbit_cosmetic.chat_tabs.loading"
				: search.isEmpty() ? "orbit_cosmetic.chat_tabs.no_friends" : "orbit_cosmetic.chat_tabs.none_found");
			graphics.centeredText(font, empty, x + w / 2, (listTop + bottom) / 2 - 4, Theme.MUTED);
			return;
		}
		graphics.enableScissor(x, listTop, x + w, bottom);
		int y = listTop - scroll;
		for (Social.Person person : people) {
			if (y + ROW > listTop && y < bottom) {
				boolean hot = Theme.inside(mouseX, mouseY, x, Math.max(y, listTop), w, Math.min(ROW, bottom - y));
				if (hot) {
					graphics.fill(x + 2, y, x + w - 2, y + ROW - 1, 0x20FFFFFF);
				}
				SocialPopups.face(graphics, person.uuid(), person.name(), x + 6, y + 5, 16);
				int unread = social.unread(person.uuid());
				int textW = w - 32 - (unread > 0 ? 10 : 0);
				graphics.text(font, Theme.clip(font, Component.literal(person.name()).withStyle(ChatFormatting.BOLD), textW), x + 27, y + 4, Theme.TEXT, false);
				List<Social.Entry> chat = social.chat(person.uuid());
				if (!chat.isEmpty()) {
					Social.Entry last = Lists.last(chat);
					String line = ConversationView.preview(last) + " · " + ConversationView.ago(last.at());
					graphics.text(font, Theme.clip(font, Component.literal(line), textW), x + 27, y + 14, Theme.MUTED, false);
				}
				if (unread > 0) {
					dot(graphics, x + w - 11, y + 10, 0xFF000000 | component.accent);
				}
				graphics.fill(x + 27, y + ROW - 1, x + w - 4, y + ROW, 0x18FFFFFF);
			}
			y += ROW;
		}
		graphics.disableScissor();
	}

	/**
	 * While playing: the conversation's last messages as bubbles (the player's own on the right, the others' under their
	 * name), fading away as the game's chat lines do.
	 */
	private static void drawRecent(OrbitGraphics graphics, HudComponent component, UUID chat, int x, int top, int w, int bottom) {
		Minecraft minecraft = Minecraft.getInstance();
		Font font = minecraft.font;
		Social social = social();
		UUID me = social.me();
		List<Social.Entry> entries = social.chat(chat);
		double now = System.currentTimeMillis() / 1000.0;
		float opacity = minecraft.options.chatOpacity().get().floatValue() * 0.9F + 0.1F;
		int unfocused = Math.round(ChatComponent.getHeight(minecraft.options.chatHeightUnfocused().get()) * chatScale());
		int limit = Math.max(top, bottom - unfocused);
		int bubbleMax = Math.max(40, (w - 12) * 4 / 5);
		int y = bottom;
		for (int i = entries.size() - 1; i >= 0 && y > limit; i--) {
			Social.Entry entry = entries.get(i);
			double age = now - entry.at();
			if (age > SHOWN_SECONDS) {
				break;
			}
			// As the game's lines fade: the last second.
			float fade = (float) Clamp.clamp(SHOWN_SECONDS - age, 0, 1);
			int alpha = Math.round(fade * fade * opacity * 255);
			if (alpha <= 3) {
				continue;
			}
			boolean mine = me != null && entry.mine(me);
			List<FormattedCharSequence> lines = font.split(Component.literal(ConversationView.preview(entry)), bubbleMax - 8);
			int bw = 8;
			for (FormattedCharSequence line : lines) {
				bw = Math.max(bw, font.width(line) + 8);
			}
			int bh = lines.size() * 9 + 5;
			y -= bh + 3;
			int bx = mine ? x + w - 6 - bw : x + 6;
			int fill = (mine ? component.accent : 0x34343C) | alpha * 225 / 255 << 24;
			Theme.bubble(graphics, bx, y, bw, bh, fill, 1, mine);
			int ly = y + 3;
			for (FormattedCharSequence line : lines) {
				graphics.text(font, line, bx + 4, ly, component.color | alpha << 24, false);
				ly += 9;
			}
			Social.Entry before = i > 0 ? entries.get(i - 1) : null;
			if (!mine && (before == null || !before.from().equals(entry.from()) || entry.at() - before.at() > SHOWN_SECONDS)) {
				y -= 10;
				graphics.text(font, Theme.clip(font, Component.literal(social.nameOf(entry.from())), w - 12), bx + 1, y + 1, 0xA3A3AD | alpha << 24, true);
			}
		}
	}

	// ---------------------------------------------------------------- the mouse

	public static void register() {
		OrbitPlatform.onScreenOpened((screen, hooks) -> {
			if (!(screen instanceof ChatScreen)) {
				return;
			}
			hooks.onClick(ChatTabs::click);
			hooks.onScroll((x, y, amount) -> scroll(x, y, amount));
		});
	}

	private static boolean click(double mouseX, double mouseY) {
		HudComponent component = component();
		if (component == null) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		int[] area = chatArea(minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight());
		int x = area[0];
		int top = area[1];
		int w = area[2];
		int bottom = top + area[3];
		if (Theme.inside(mouseX, mouseY, x, tabsTop(area), w, TABS)) {
			Tab[] tabs = Tab.values();
			int i = Clamp.clamp((int) ((mouseX - x) / Math.max(1, w / tabs.length)), 0, tabs.length - 1);
			show(tabs[i]);
			return true;
		}
		if (tab == Tab.HERE || !Theme.inside(mouseX, mouseY, x, top, w, bottom - top)) {
			return false;
		}
		if (tab == Tab.FRIENDS && open != null && Theme.inside(mouseX, mouseY, x, top, 16, HEADER)) {
			open = null;
			scroll = 0;
			return true;
		}
		if (tab == Tab.FRIENDS && open == null) {
			int listTop = top + 19;
			if (mouseY >= listTop) {
				int index = (int) ((mouseY - listTop + scroll) / ROW);
				List<Social.Person> people = listed(typed());
				if (index >= 0 && index < people.size()) {
					openConversation(people.get(index).uuid());
				}
			}
		}
		// The rest of the area is Orbit's: the game's chat is not under it.
		return true;
	}

	private static boolean scroll(double mouseX, double mouseY, double amount) {
		if (!active() || tab == Tab.HERE) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		int[] area = chatArea(minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight());
		if (!Theme.inside(mouseX, mouseY, area[0], area[1], area[2], area[3])) {
			return false;
		}
		boolean list = tab == Tab.FRIENDS && open == null;
		// Up shows older messages (further up the list).
		smooth.by(amount * (list ? -ROW / 2.0 : 18), maxScroll);
		return true;
	}

	// ---------------------------------------------------------------- the HUD editor

	/** An example for the HUD editor: the tabs over a few lines of chat. */
	public static void drawSample(OrbitGraphics graphics, Font font, HudComponent component, int w, int h) {
		if (component.background) {
			graphics.fill(0, 0, w, h, PANEL);
		}
		String[] labels = {"here", "party", "friends"};
		int each = w / 3;
		for (int i = 0; i < 3; i++) {
			Component label = Component.translatable("orbit_cosmetic.chat_tabs." + labels[i]);
			graphics.centeredText(font, label, i * each + each / 2, 4, i == 0 ? Theme.TEXT : Theme.MUTED);
		}
		graphics.fill(2, 12, each - 2, 14, 0xFF000000 | component.accent);
		graphics.fill(0, 14, w, 15, Theme.BORDER);
		Component[] lines = {Component.literal("<Alex> ").append(Component.translatable("orbit_cosmetic.hud.sample.message")),
			Component.translatable("orbit_cosmetic.hud.sample.joined").withStyle(ChatFormatting.YELLOW)};
		int y = h - 12;
		for (Component line : lines) {
			graphics.text(font, Theme.clip(font, line, w - 8), 4, y, 0xFFFFFFFF, true);
			y -= 10;
		}
	}
}
