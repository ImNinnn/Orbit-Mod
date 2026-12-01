package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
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
 * oneself, and whom to bring into the party.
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

	private static void open(Screen screen, Component title, int x, int y, List<Map.Entry<Component, Runnable>> lines, List<UUID> faces) {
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
			if (canInvite()) {
				lines.add(Map.entry(Component.translatable(social.party() == null ? "orbit_cosmetic.lobby.start" : "orbit_cosmetic.lobby.invite"), () -> openInvite(screen, x, y)));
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

	/** Whether the player can bring someone in: a party of their own to come, their group's, or a friend's made a group. */
	public static boolean canInvite() {
		Social social = OrbitClient.get().social();
		Social.Party party = social.party();
		if (!social.isLoaded()) {
			return false;
		}
		Social.Group group = party == null ? null : social.group(party.chat());
		return group == null || group.owner().equals(social.me()) && group.members().size() < Social.Group.MAX_MEMBERS;
	}

	/** Whom to start a party with, or to bring into it: the friends who are online (and the groups, for a new one). */
	public static void openInvite(Screen screen, int x, int y) {
		Social social = OrbitClient.get().social();
		boolean starting = social.party() == null;
		List<Map.Entry<Component, Runnable>> lines = new ArrayList<>();
		List<UUID> faces = new ArrayList<>();
		for (Social.Person friend : social.friends()) {
			if (!friend.online() || social.inParty(friend.uuid()) || lines.size() >= 10) {
				continue;
			}
			faces.add(friend.uuid());
			lines.add(Map.entry(Component.literal(friend.name()), () -> invite(friend.uuid())));
		}
		if (starting) {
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
		open(screen, Component.translatable(starting ? "orbit_cosmetic.lobby.start" : "orbit_cosmetic.lobby.invite"), x, y, lines, faces);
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
