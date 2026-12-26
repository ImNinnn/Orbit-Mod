package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.client.social.Social;
import dev.orbit.cosmetic.client.social.SocialPopups;
import dev.orbit.cosmetic.client.social.SocialScreen;
import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The menu of a player clicked in the main menu (the normal one or the lobby): what one can do with them, or with
 * oneself, and whom to start a party with.
 */
public final class PlayerMenu {
	private static final int WIDTH = 150;
	private static final int ROW = 14;

	private record Open(Screen screen, Component title, int x, int y, List<Map.Entry<Component, Runnable>> lines, List<UUID> faces) {
		int height() {
			return lines.size() * ROW + 20;
		}
	}

	private static @Nullable Open open;

	private PlayerMenu() {
	}

	public static boolean isOpen(Screen screen) {
		return open != null && open.screen() == screen;
	}

	public static void close() {
		open = null;
	}

	/** Any menu of this look: its lines, with a head before each of the first ones when given. */
	public static void open(Screen screen, Component title, int x, int y, List<Map.Entry<Component, Runnable>> lines, List<UUID> faces) {
		int h = lines.size() * ROW + 20;
		open = new Open(screen, title, Clamp.clamp(x, 4, Math.max(4, screen.width - WIDTH - 4)), Clamp.clamp(y, 4, Math.max(4, screen.height - h - 4)), lines, faces);
	}

	/** One's own: an emote, the wardrobe, the page, and the party. */
	public static void openOwn(Screen screen, int x, int y) {
		OrbitClient orbit = OrbitClient.get();
		Social social = orbit.social();
		List<Map.Entry<Component, Runnable>> lines = new ArrayList<>();
		lines.add(Map.entry(Component.translatable("orbit_cosmetic.lobby.emote"), () -> Compat.setScreen(new EmoteWheelScreen(screen))));
		lines.add(Map.entry(Component.translatable("orbit_cosmetic.menu.wardrobe"), () -> Compat.setScreen(new OrbitMenuScreen(screen))));
		lines.add(Map.entry(Component.translatable("orbit_cosmetic.lobby.statistics"), () -> Compat.setScreen(new StatsScreen(screen))));
		if (orbit.config().cloudAllowed()) {
			if (canStart()) {
				lines.add(Map.entry(Component.translatable("orbit_cosmetic.lobby.start"), () -> openStart(screen, x, y)));
			}
			if (social.party() != null) {
				lines.add(Map.entry(Component.translatable("orbit_cosmetic.lobby.leave"), social::leaveParty));
			}
		}
		open(screen, Component.literal(Minecraft.getInstance().getUser().getName()), x, y, lines, List.of());
	}

	/** A party member's. */
	public static void openMember(Screen screen, UUID player, int x, int y) {
		Social social = OrbitClient.get().social();
		Social.Party party = social.party();
		Social.Person person = party == null ? null : party.members().stream().filter(member -> member.uuid().equals(player)).findFirst().orElse(null);
		if (person != null) {
			open(screen, Component.literal(person.name()), x, y, SocialScreen.memberActions(screen, social.group(party.chat()), person), List.of());
		}
	}

	/** Whether the player can start a party (or join a friend's or a group's): not while in one. */
	public static boolean canStart() {
		Social social = OrbitClient.get().social();
		return social.isLoaded() && social.party() == null;
	}

	/** Whom to start a party with: a friend who is online, or a group. */
	public static void openStart(Screen screen, int x, int y) {
		Social social = OrbitClient.get().social();
		List<Map.Entry<Component, Runnable>> lines = new ArrayList<>();
		List<UUID> faces = new ArrayList<>();
		for (Social.Person friend : social.friends()) {
			if (friend.online() && lines.size() < 10) {
				faces.add(friend.uuid());
				lines.add(Map.entry(Component.literal(friend.name()), () -> social.startParty(friend.uuid())));
			}
		}
		for (Social.Group group : social.groups()) {
			if (lines.size() < 14) {
				faces.add(group.id());
				lines.add(Map.entry(Component.literal(group.title(social.me())), () -> social.startParty(group.id())));
			}
		}
		if (lines.isEmpty()) {
			lines.add(Map.entry(Component.translatable("orbit_cosmetic.lobby.nobody"), () -> Compat.setScreen(new SocialScreen(screen))));
		}
		open(screen, Component.translatable("orbit_cosmetic.lobby.start"), x, y, lines, faces);
	}

	/** A click while a menu is open: a line does its action, anywhere else closes it. False when none is. */
	public static boolean click(Screen screen, double mouseX, double mouseY) {
		if (!isOpen(screen)) {
			open = null;
			return false;
		}
		Open menu = open;
		open = null;
		int line = (int) Math.floor((mouseY - menu.y() - 16) / ROW);
		if (Theme.inside(mouseX, mouseY, menu.x(), menu.y(), WIDTH, menu.height()) && line >= 0 && line < menu.lines().size()) {
			menu.lines().get(line).getValue().run();
		}
		return true;
	}

	public static void draw(Screen screen, OrbitGraphics graphics, int mouseX, int mouseY) {
		if (!isOpen(screen)) {
			return;
		}
		Open menu = open;
		Font font = Minecraft.getInstance().font;
		graphics.layer();
		Theme.panel(graphics, menu.x(), menu.y(), WIDTH, menu.height(), Theme.PANEL);
		graphics.fill(menu.x(), menu.y(), menu.x() + 2, menu.y() + menu.height(), Theme.RED);
		graphics.text(font, Theme.clip(font, menu.title(), WIDTH - 14), menu.x() + 8, menu.y() + 5, Theme.MUTED, false);
		for (int i = 0; i < menu.lines().size(); i++) {
			int y = menu.y() + 16 + i * ROW;
			if (Theme.inside(mouseX, mouseY, menu.x() + 2, y, WIDTH - 4, ROW)) {
				graphics.fill(menu.x() + 2, y, menu.x() + WIDTH - 1, y + ROW, Theme.PANEL_HOVER);
			}
			int x = menu.x() + 8;
			if (i < menu.faces().size()) {
				SocialPopups.face(graphics, menu.faces().get(i), menu.lines().get(i).getKey().getString(), x, y + 2, 10);
				x += 14;
			}
			graphics.text(font, Theme.clip(font, menu.lines().get(i).getKey(), menu.x() + WIDTH - 6 - x), x, y + 3, Theme.TEXT, false);
		}
	}
}
