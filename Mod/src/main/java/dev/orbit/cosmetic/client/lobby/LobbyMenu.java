package dev.orbit.cosmetic.client.lobby;

import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.util.List;
//? if >=26.1 {
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.chat.EmojiInput;
import dev.orbit.cosmetic.client.chat.EmojiText;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.EmoteWheelScreen;
import dev.orbit.cosmetic.client.gui.OrbitMenuScreen;
import dev.orbit.cosmetic.client.gui.StatsScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.social.PartyLink;
import dev.orbit.cosmetic.client.social.PartyVote;
import dev.orbit.cosmetic.client.social.Social;
import dev.orbit.cosmetic.client.social.SocialPopups;
import dev.orbit.cosmetic.client.social.SocialScreen;
import dev.orbit.cosmetic.common.emoji.Emojis;
import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
//?}

/**
 * The lobby's main menu over its scene: the buttons along the edges, the players' names and what they say, the party's
 * chat, and the menus of the players that are clicked.
 */
public final class LobbyMenu {
	private LobbyMenu() {
	}

	//? if >=26.1 {
	private static final Identifier LOGO = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "textures/gui/lobby/logo.png");
	private static final int EDGE = 5;
	private static final int ROW = 20;
	private static final int MENU_W = 150;
	private static final int MENU_ROW = 14;
	private static final int FIELD_W = 220;
	/** How long a line of the party's chat shows over the field (milliseconds). */
	private static final long LINE_MS = 12_000;

	/** The text field the party's chat is written in. */
	private static final class Field extends EditBox {
		Field(Font font) {
			super(font, 0, 0, FIELD_W - 8, 10, Component.translatable("orbit_cosmetic.social.message"));
			setBordered(false);
			setMaxLength(1000);
			setTextColor(Theme.TEXT);
			setHint(Component.translatable("orbit_cosmetic.lobby.chat").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
		}

		@Override
		public boolean keyPressed(KeyEvent event) {
			if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
				send(this);
				return true;
			}
			if (event.key() == InputConstants.KEY_TAB && EmojiInput.tab(this)) {
				return true;
			}
			return super.keyPressed(event);
		}

		@Override
		public void extractWidgetRenderState(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float partialTick) {
			OrbitGraphics graphics = OrbitGraphics.of(extractor);
			EmojiInput.replace(this);
			graphics.fill(getX() - 5, getY() - 5, getX() + getWidth() + 3, getY() + 13, 0xE0141416);
			graphics.outline(getX() - 5, getY() - 5, getWidth() + 8, 18, isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
			super.extractWidgetRenderState(extractor, mouseX, mouseY, partialTick);
		}
	}

	/** A menu of lines: what one can do with a player, or the friends to invite. */
	private record Menu(Component title, int x, int y, List<Map.Entry<Component, Runnable>> lines, List<UUID> faces) {
		int height() {
			return lines.size() * MENU_ROW + 20;
		}
	}

	/** Where a player's server is written, to join them by it. */
	private record Link(UUID player, int x, int y, int w, int h) {
	}

	private static final Map<Screen, Field> FIELDS = new WeakHashMap<>();
	private static final List<Link> LINKS = new ArrayList<>();
	/** When each message of the party was first seen here. */
	private static final Map<String, Long> SEEN = new HashMap<>();
	/** Where names and bubbles are this frame (x, y, width, height), so the next ones stand clear of them. */
	private static final List<int[]> TAKEN = new ArrayList<>();
	private static @Nullable Menu menu;
	private static String typed = "";

	static boolean here() {
		return Compat.screen() instanceof TitleScreen && Lobby.on();
	}

	public static void opened(Screen screen, List<AbstractWidget> widgets) {
		menu = null;
		Field field = new Field(Minecraft.getInstance().font);
		field.setValue(typed);
		field.setResponder(text -> typed = text);
		FIELDS.put(screen, field);
		widgets.add(field);
		place(screen, widgets, null, null, null);
	}

	private static String key(AbstractWidget widget) {
		return widget.getMessage().getContents() instanceof TranslatableContents text ? text.getKey() : "";
	}

	private static int natural(AbstractWidget widget, int least) {
		return Math.max(least, Minecraft.getInstance().font.width(widget.getMessage()) + (widget instanceof FlatButton ? 24 : 14));
	}

	private static void put(AbstractWidget widget, int x, int y, int width) {
		widget.setPosition(x, y);
		widget.setWidth(width);
	}

	/**
	 * Puts every button where the lobby has it: options and extras along the top, games on the right, the player's
	 * things at the bottom left, the wardrobe in the middle. Other mods may move or add buttons, so every frame.
	 */
	public static void place(Screen screen, List<AbstractWidget> widgets, @Nullable List<FlatButton> stack, @Nullable List<FlatButton> under, @Nullable FlatButton update) {
		int w = screen.width;
		int h = screen.height;
		int bottom = h - 12 - ROW;
		Map<String, AbstractWidget> vanilla = new HashMap<>();
		AbstractWidget copyright = null;
		List<AbstractWidget> others = new ArrayList<>();
		for (AbstractWidget widget : widgets) {
			String key = key(widget);
			switch (key) {
				case "menu.singleplayer", "menu.multiplayer", "menu.online", "menu.options", "menu.quit", "menu.playdemo", "menu.resetdemo" -> vanilla.put(key, widget);
				default -> {
					if (widget instanceof PlainTextButton && widget.getHeight() <= 10) {
						copyright = widget;
					} else if (widget instanceof Field || widget.getWidth() <= 0 || !widget.visible || stack != null && stack.contains(widget)
						|| under != null && under.contains(widget) || widget == update) {
						continue;
					} else {
						others.add(widget);
					}
				}
			}
		}
		int right = w;
		if (copyright != null) {
			put(copyright, w - copyright.getWidth() - 2, 3, copyright.getWidth());
			right = w - copyright.getWidth() - 4;
		}
		// The stack: host, social, HUD, content, media, settings, account (see MenuPlayer).
		boolean names = w >= 560;
		List<AbstractWidget> top = new ArrayList<>();
		if (vanilla.containsKey("menu.options")) {
			vanilla.get("menu.options").setWidth(natural(vanilla.get("menu.options"), 59));
			top.add(vanilla.get("menu.options"));
		}
		if (stack != null && stack.size() == 7) {
			for (int i : new int[] {2, 3}) {
				stack.get(i).setWidth(names ? natural(stack.get(i), 60) : ROW);
				top.add(stack.get(i));
			}
			top.add(stack.get(5));
		}
		if (update != null) {
			top.add(update);
		}
		others.sort(java.util.Comparator.comparingInt(widget -> widget.getWidth() > 24 ? 1 : 0));
		top.addAll(others);
		int x = EDGE;
		int y = EDGE + 1;
		for (AbstractWidget widget : top) {
			boolean other = others.contains(widget);
			int width = other && widget.getWidth() > 24 ? Math.min(natural(widget, 40), 90) : widget.getWidth();
			if (x > EDGE && x + width > (y < 20 ? right : w - EDGE)) {
				x = EDGE;
				y += ROW + EDGE;
			}
			put(widget, x, y, width);
			x += width + EDGE;
		}
		// Bottom left: quit, account, social, media.
		x = EDGE * 2;
		AbstractWidget quit = vanilla.get("menu.quit");
		if (quit != null) {
			int width = natural(quit, 59);
			put(quit, x, bottom, width);
			x += width + EDGE;
		}
		if (stack != null && stack.size() == 7) {
			for (int i : new int[] {6, 1, 4}) {
				int width = names ? natural(stack.get(i), 60) : ROW;
				put(stack.get(i), x, bottom, width);
				x += width + EDGE;
			}
		}
		// Right: the games.
		int gamesW = w >= 420 ? 120 : 90;
		int gx = w - EDGE * 2 - gamesW;
		int gy = bottom;
		for (String key : new String[] {"menu.online", "menu.resetdemo", "menu.multiplayer", "menu.playdemo", "menu.singleplayer"}) {
			AbstractWidget game = vanilla.get(key);
			if (game != null) {
				put(game, gx, gy, gamesW);
				gy -= ROW + EDGE;
			}
		}
		if (stack != null && stack.size() == 7) {
			int width = names ? natural(stack.get(0), 60) : ROW;
			put(stack.get(0), gx - EDGE - width, gy + ROW + EDGE, width);
		}
		if (under != null && !under.isEmpty()) {
			int room = gx - EDGE - x;
			int width = room >= 90 ? Math.min(120, room) : ROW;
			put(under.get(0), Clamp.clamp((w - width) / 2, x, Math.max(x, gx - EDGE - width)), bottom, width);
		}
		Field field = FIELDS.get(screen);
		if (field != null) {
			boolean party = OrbitClient.get().social().party() != null;
			field.visible = party;
			field.active = party;
			int width = Clamp.clamp(w - 2 * (w - gx + 70), 120, FIELD_W);
			put(field, (w - width) / 2 + 4, bottom - 24 + 4, width - 8);
		}
	}

	// ---------------------------------------------------------------- the party's chat

	private static void send(Field field) {
		Social.Party party = OrbitClient.get().social().party();
		String text = field.getValue().strip();
		if (party == null || text.isEmpty()) {
			return;
		}
		JsonObject content = new JsonObject();
		content.addProperty("text", text);
		OrbitClient.get().social().send(List.of(party.chat()), content, null, () -> {
		});
		field.setValue("");
	}

	private static String text(Social.Entry entry) {
		JsonObject content = entry.content();
		return content == null || entry.deleted() ? "" : content.has("text") ? content.get("text").getAsString() : Social.preview(content);
	}

	/** The party's messages of the last seconds, the oldest first, with how old each is here. */
	private static List<Map.Entry<Social.Entry, Long>> recent() {
		Social.Party party = OrbitClient.get().social().party();
		if (party == null) {
			SEEN.clear();
			return List.of();
		}
		long now = System.currentTimeMillis();
		List<Social.Entry> chat = OrbitClient.get().social().chat(party.chat());
		List<Map.Entry<Social.Entry, Long>> out = new ArrayList<>();
		for (Social.Entry entry : chat.subList(Math.max(0, chat.size() - 8), chat.size())) {
			// Seen first long after it was sent: from before.
			long at = SEEN.computeIfAbsent(entry.id(), id -> Math.abs(now - entry.at() * 1000) > 30_000 ? 0 : now);
			if (now - at < LINE_MS && !text(entry).isEmpty()) {
				out.add(Map.entry(entry, now - at));
			}
		}
		return out;
	}

	// ---------------------------------------------------------------- drawing

	/** The logo in place of Minecraft's. */
	public static void logo(OrbitGraphics graphics, int width, int y) {
		// Smaller on small windows, where the players need the room.
		boolean small = Minecraft.getInstance().getWindow().getGuiScaledHeight() < 300;
		int half = small ? 72 : 128;
		graphics.image(LOGO, width / 2 - half, y, width / 2 + half, y + half * 44 / 128, 0, 1, 0, 1);
	}

	public static void draw(Screen screen, OrbitGraphics graphics, int mouseX, int mouseY) {
		Font font = Minecraft.getInstance().font;
		graphics.layer();
		announcement(screen, graphics, font);
		List<LobbyScene.Spot> spots = LobbyScene.spots(screen.width, screen.height);
		List<Map.Entry<Social.Entry, Long>> recent = recent();
		LINKS.clear();
		UUID me = Minecraft.getInstance().getUser().getProfileId();
		Social social = OrbitClient.get().social();
		TAKEN.clear();
		LobbyScene.Spot hovered = menu == null ? spotAt(spots, screen, mouseX, mouseY) : null;
		for (LobbyScene.Spot spot : spots) {
			if (spot.id() == null) {
				drawInvite(graphics, font, spot, spot == hovered);
				continue;
			}
			PartyLink.Status status = spot.id().equals(me) ? null : PartyLink.get().status(spot.id());
			boolean playing = status != null && status.playing();
			Component line = null;
			int lw = 0;
			if (playing) {
				String place = !status.server().isEmpty() ? status.server() : status.world();
				line = Component.translatable("orbit_cosmetic.lobby.playing", place.isEmpty() ? "?" : place);
				lw = Math.min(150, font.width(line));
			}
			int nw = font.width(spot.name());
			int block = Math.max(nw, lw) + 6;
			// Names stand clear of each other.
			int y = clear(spot.x() - block / 2, spot.headY() - 1, block, playing ? 23 : 11) - 10;
			if (playing) {
				boolean join = PartyVote.place(spot.id()) != null;
				boolean hot = join && menu == null && Theme.inside(mouseX, mouseY, spot.x() - lw / 2 - 3, y - 1, lw + 6, 11);
				graphics.fill(spot.x() - lw / 2 - 3, y - 1, spot.x() + lw / 2 + 3, y + 10, hot ? 0xF02B2B31 : 0xB0141416);
				graphics.text(font, Theme.clip(font, line, lw), spot.x() - lw / 2, y + 1, hot ? Theme.TEXT : Theme.GREEN, false);
				if (join) {
					LINKS.add(new Link(spot.id(), spot.x() - lw / 2 - 3, y - 1, lw + 6, 11));
				}
				y -= 12;
			}
			graphics.fill(spot.x() - nw / 2 - 3, y - 1, spot.x() + nw / 2 + 3, y + 10, spot == hovered ? 0xF02B2B31 : 0xB0141416);
			graphics.fill(spot.x() - nw / 2 - 3, y - 1, spot.x() - nw / 2 - 2, y + 10, Theme.RED);
			graphics.text(font, spot.name(), spot.x() - nw / 2, y + 1, Theme.TEXT, false);
		}
		for (LobbyScene.Spot spot : spots) {
			if (spot.id() != null) {
				bubbles(graphics, font, spot, spot.headY() - 16, recent, spot.id().equals(social.me()) || spot.id().equals(me));
			}
		}
		chat(screen, graphics, font, recent, mouseX, mouseY);
		drawMenu(graphics, font, mouseX, mouseY);
	}

	/** The lowest place for something over a player where nothing else is. */
	private static int clear(int x, int bottom, int w, int h) {
		for (int tries = 0; tries < 12; tries++) {
			int y = bottom - h;
			int[] hit = TAKEN.stream().filter(taken -> x < taken[0] + taken[2] + 2 && x + w + 2 > taken[0] && y < taken[1] + taken[3] + 2 && y + h + 2 > taken[1]).findFirst().orElse(null);
			if (hit == null) {
				break;
			}
			bottom = hit[1] - 3;
		}
		TAKEN.add(new int[] {x, bottom - h, w, h});
		return bottom;
	}

	/** What a player just said, over their name. */
	private static void bubbles(OrbitGraphics graphics, Font font, LobbyScene.Spot spot, int bottom, List<Map.Entry<Social.Entry, Long>> recent, boolean mine) {
		int shown = 0;
		for (int i = recent.size() - 1; i >= 0 && shown < 2; i--) {
			Social.Entry entry = recent.get(i).getKey();
			String text = text(entry);
			if (!entry.from().equals(spot.id()) && !(mine && entry.mine(OrbitClient.get().social().me())) || recent.get(i).getValue() > Math.min(10_000, 4_000 + text.length() * 50L)) {
				continue;
			}
			shown++;
			Component body = EmojiText.display(Component.literal(text));
			int emojis = Emojis.onlyEmojis(EmojiText.plain(body));
			if (emojis > 0 && emojis <= 4) {
				int w = font.width(body) * 2;
				bottom = clear(spot.x() - w / 2, bottom, w, 18);
				graphics.push();
				graphics.translate(spot.x() - w / 2F, bottom - 18);
				graphics.scale(2, 2);
				graphics.text(font, body, 0, 0, 0xFFFFFFFF, false);
				graphics.pop();
				bottom -= 22;
				continue;
			}
			List<FormattedCharSequence> lines = font.split(body, 120);
			lines = lines.subList(0, Math.min(4, lines.size()));
			int w = lines.stream().mapToInt(font::width).max().orElse(0) + 10;
			int h = lines.size() * 10 + 5;
			int x = spot.x() - w / 2;
			bottom = clear(x, bottom, w, h);
			if (bottom - h < 28) {
				return; // no room over the player: the lines over the field show it
			}
			Theme.bubble(graphics, x, bottom - h, w, h, mine ? Theme.RED_DARK : 0xF034343C, 1, mine);
			for (int line = 0; line < lines.size(); line++) {
				graphics.text(font, lines.get(line), x + 5, bottom - h + 3 + line * 10, Theme.TEXT, false);
			}
			bottom -= h + 3;
		}
	}

	private static void chat(Screen screen, OrbitGraphics graphics, Font font, List<Map.Entry<Social.Entry, Long>> recent, int mouseX, int mouseY) {
		Field field = FIELDS.get(screen);
		if (field == null || !field.visible) {
			return;
		}
		int y = field.getY() - 18;
		int w = field.getWidth() + 8;
		int x = field.getX() - 5;
		int shown = 0;
		for (int i = recent.size() - 1; i >= 0 && shown < 5; i--, shown++) {
			Social.Entry entry = recent.get(i).getKey();
			float left = Clamp.clamp((LINE_MS - recent.get(i).getValue()) / 1500F, 0F, 1F);
			int alpha = Math.max(8, Math.round(left * 255));
			Component line = Component.literal(OrbitClient.get().social().nameOf(entry.from()) + ": ").withStyle(style -> style.withColor(0xA3A3AD))
				.append(EmojiText.display(Component.literal(text(entry))).copy().withStyle(style -> style.withColor(0xECECEF)));
			graphics.fill(x, y - 1, x + w, y + 10, alpha * 130 / 255 << 24 | 0x141416);
			graphics.text(font, Theme.clip(font, line, w - 8), x + 4, y + 1, alpha << 24 | 0xFFFFFF, false);
			y -= 11;
		}
		if (field.isFocused()) {
			graphics.layer();
			EmojiInput.draw(graphics, field.getValue().substring(0, field.getCursorPosition()), field.getX(), field.getY() - 8, mouseX, mouseY);
		}
	}

	private static void announcement(Screen screen, OrbitGraphics graphics, Font font) {
		String text = OrbitClient.get().backend().announcement();
		if (text == null) {
			return;
		}
		List<FormattedCharSequence> lines = font.split(Component.literal(text), 200);
		lines = lines.subList(0, Math.min(3, lines.size()));
		int w = lines.stream().mapToInt(font::width).max().orElse(0) + 14;
		int h = lines.size() * 10 + 8;
		int x = (screen.width - w) / 2;
		Theme.panel(graphics, x, 84, w, h);
		graphics.fill(x, 84, x + 2, 84 + h, Theme.RED);
		for (int i = 0; i < lines.size(); i++) {
			graphics.centeredText(font, lines.get(i), x + 1 + w / 2, 89 + i * 10, Theme.TEXT);
		}
	}

	private static void drawInvite(OrbitGraphics graphics, Font font, LobbyScene.Spot spot, boolean hot) {
		int size = 18;
		int y = spot.headY() + (spot.feetY() - spot.headY()) / 2 - size / 2;
		Theme.round(graphics, spot.x() - size / 2, y, size, size, hot ? 0xF02B2B31 : 0xA0141416);
		Theme.dashed(graphics, spot.x() - size / 2, y, size, size, hot ? Theme.TEXT : Theme.FAINT);
		Theme.icon(graphics, "plus", spot.x() - 4, y + 5, hot ? Theme.TEXT : Theme.MUTED);
		if (hot) {
			Component label = Component.translatable("orbit_cosmetic.lobby.invite");
			int w = font.width(label);
			graphics.fill(spot.x() - w / 2 - 3, y - 14, spot.x() + w / 2 + 3, y - 3, 0xF0141416);
			graphics.text(font, label, spot.x() - w / 2, y - 12, Theme.TEXT, false);
		}
	}

	// ---------------------------------------------------------------- clicks

	private static LobbyScene.@Nullable Spot spotAt(List<LobbyScene.Spot> spots, Screen screen, double mouseX, double mouseY) {
		if (screen.children().stream().anyMatch(child -> child instanceof AbstractWidget widget && widget.visible && widget.isMouseOver(mouseX, mouseY))) {
			return null;
		}
		for (int i = spots.size() - 1; i >= 0; i--) {
			LobbyScene.Spot spot = spots.get(i);
			int half = Math.max(8, (spot.feetY() - spot.headY()) / 4);
			if (Theme.inside(mouseX, mouseY, spot.x() - half, spot.headY() - 14, half * 2, spot.feetY() - spot.headY() + 16)) {
				return spot;
			}
		}
		return null;
	}

	/** True when the lobby took the click. */
	public static boolean click(Screen screen, double mouseX, double mouseY) {
		Field field = FIELDS.get(screen);
		var emoji = field != null && field.visible ? EmojiInput.at(mouseX, mouseY) : null;
		if (emoji != null) {
			EmojiInput.put(field, emoji);
			return true;
		}
		Menu open = menu;
		if (open != null) {
			menu = null;
			int line = (int) Math.floor((mouseY - open.y() - 16) / MENU_ROW);
			if (Theme.inside(mouseX, mouseY, open.x(), open.y(), MENU_W, open.height()) && line >= 0 && line < open.lines().size()) {
				open.lines().get(line).getValue().run();
			}
			return true;
		}
		for (Link link : LINKS) {
			if (Theme.inside(mouseX, mouseY, link.x(), link.y(), link.w(), link.h())) {
				PartyVote.joinMember(screen, link.player());
				return true;
			}
		}
		LobbyScene.Spot spot = spotAt(LobbyScene.spots(screen.width, screen.height), screen, mouseX, mouseY);
		if (spot == null) {
			return false;
		}
		if (spot.id() == null) {
			openInvite(screen, (int) mouseX, (int) mouseY);
		} else {
			openPlayer(screen, spot, (int) mouseX, (int) mouseY);
		}
		return true;
	}

	private static void open(Screen screen, Component title, int x, int y, List<Map.Entry<Component, Runnable>> lines, List<UUID> faces) {
		int h = lines.size() * MENU_ROW + 20;
		menu = new Menu(title, Clamp.clamp(x, 4, Math.max(4, screen.width - MENU_W - 4)), Clamp.clamp(y, 4, Math.max(4, screen.height - h - 4)), lines, faces);
	}

	private static void openPlayer(Screen screen, LobbyScene.Spot spot, int x, int y) {
		Social social = OrbitClient.get().social();
		List<Map.Entry<Component, Runnable>> lines = new ArrayList<>();
		if (spot.id().equals(Minecraft.getInstance().getUser().getProfileId())) {
			lines.add(Map.entry(Component.translatable("orbit_cosmetic.lobby.emote"), () -> Compat.setScreen(new EmoteWheelScreen(screen))));
			lines.add(Map.entry(Component.translatable("orbit_cosmetic.menu.wardrobe"), () -> Compat.setScreen(new OrbitMenuScreen(screen))));
			lines.add(Map.entry(Component.translatable("orbit_cosmetic.lobby.statistics"), () -> Compat.setScreen(new StatsScreen(screen))));
			if (social.party() != null) {
				lines.add(Map.entry(Component.translatable("orbit_cosmetic.lobby.leave"), social::leaveParty));
			}
		} else {
			Social.Party party = social.party();
			Social.Group group = party == null ? null : social.group(party.chat());
			Social.Person person = party == null ? null : party.members().stream().filter(member -> member.uuid().equals(spot.id())).findFirst().orElse(null);
			if (person == null) {
				return;
			}
			lines.addAll(SocialScreen.memberActions(screen, group, person));
		}
		open(screen, Component.literal(spot.name()), x, y, lines, List.of());
	}

	/** Whether the player can bring someone in: a party of their own to come, their group's, or a friend's made a group. */
	static boolean canInvite() {
		Social social = OrbitClient.get().social();
		Social.Party party = social.party();
		if (!social.isLoaded()) {
			return false;
		}
		Social.Group group = party == null ? null : social.group(party.chat());
		return group == null || group.owner().equals(social.me()) && group.members().size() < Social.Group.MAX_MEMBERS;
	}

	private static void openInvite(Screen screen, int x, int y) {
		Social social = OrbitClient.get().social();
		Social.Party party = social.party();
		List<Map.Entry<Component, Runnable>> lines = new ArrayList<>();
		List<UUID> faces = new ArrayList<>();
		for (Social.Person friend : social.friends()) {
			if (!friend.online() || social.inParty(friend.uuid()) || lines.size() >= 10) {
				continue;
			}
			faces.add(friend.uuid());
			lines.add(Map.entry(Component.literal(friend.name()), () -> invite(friend.uuid())));
		}
		if (party == null) {
			for (Social.Group group : social.groups()) {
				if (lines.size() < 14) {
					faces.add(group.id());
					lines.add(Map.entry(Component.literal(group.title(social.me())), () -> social.startParty(group.id())));
				}
			}
		}
		if (lines.isEmpty()) {
			lines.add(Map.entry(Component.translatable("orbit_cosmetic.lobby.nobody"), () -> Compat.setScreen(new SocialScreen(screen))));
		}
		open(screen, Component.translatable("orbit_cosmetic.lobby.invite"), x, y, lines, faces);
	}

	private static void invite(UUID friend) {
		Social social = OrbitClient.get().social();
		Social.Party party = social.party();
		if (party == null) {
			// The friend's chat gets an invitation to the party.
			social.startParty(friend);
			return;
		}
		Social.Group group = social.group(party.chat());
		if (group != null) {
			social.addGroupMember(group.id(), friend);
			return;
		}
		// A party of two becomes a group's.
		List<UUID> members = new ArrayList<>(List.of(friend));
		party.members().stream().map(Social.Person::uuid).filter(id -> !id.equals(social.me())).forEach(members::add);
		social.createGroup(members, "", social::startParty);
	}

	private static void drawMenu(OrbitGraphics graphics, Font font, int mouseX, int mouseY) {
		Menu open = menu;
		if (open == null) {
			return;
		}
		graphics.layer();
		Theme.panel(graphics, open.x(), open.y(), MENU_W, open.height(), Theme.PANEL);
		graphics.fill(open.x(), open.y(), open.x() + 2, open.y() + open.height(), Theme.RED);
		graphics.text(font, Theme.clip(font, open.title(), MENU_W - 14), open.x() + 8, open.y() + 5, Theme.MUTED, false);
		for (int i = 0; i < open.lines().size(); i++) {
			int y = open.y() + 16 + i * MENU_ROW;
			if (Theme.inside(mouseX, mouseY, open.x() + 2, y, MENU_W - 4, MENU_ROW)) {
				graphics.fill(open.x() + 2, y, open.x() + MENU_W - 1, y + MENU_ROW, Theme.PANEL_HOVER);
			}
			int x = open.x() + 8;
			if (i < open.faces().size()) {
				SocialPopups.face(graphics, open.faces().get(i), open.lines().get(i).getKey().getString(), x, y + 2, 10);
				x += 14;
			}
			graphics.text(font, Theme.clip(font, open.lines().get(i).getKey(), open.x() + MENU_W - 6 - x), x, y + 3, Theme.TEXT, false);
		}
	}
	//?} else {
	/*public static void opened(Screen screen, List<AbstractWidget> widgets) {
	}

	public static void place(Screen screen, List<AbstractWidget> widgets, @Nullable List<FlatButton> stack, @Nullable List<FlatButton> under, @Nullable FlatButton update) {
	}

	public static void draw(Screen screen, OrbitGraphics graphics, int mouseX, int mouseY) {
	}

	public static boolean click(Screen screen, double mouseX, double mouseY) {
		return false;
	}
	*///?}
}
