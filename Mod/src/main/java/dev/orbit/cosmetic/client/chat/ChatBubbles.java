package dev.orbit.cosmetic.client.chat;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.chat.ChatLine;
import dev.orbit.cosmetic.common.emoji.Emojis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What players write in the game's chat, in a bubble over their head for a few seconds (the own one in third person).
 * Only over players who are near and can be seen. Messages with nothing but emojis have no bubble and are larger.
 */
public final class ChatBubbles {
	private static final int WIDTH = 120;
	private static final double FAR = 32;
	private static final int MOST = 3;

	private record Bubble(Component text, int emojis, long until) {
	}

	private record Placed(WorldView.Spot spot, List<Bubble> bubbles, double distance) {
	}

	/** By player name. */
	private static final Map<String, List<Bubble>> BUBBLES = new HashMap<>();

	private ChatBubbles() {
	}

	public static void register() {
		OrbitPlatform.hudUnderChat(Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "chat_bubbles"), (graphics, partialTick) -> {
			if (!Compat.hudHidden()) {
				draw(graphics, partialTick);
			}
		});
		OrbitPlatform.onLeave(BUBBLES::clear);
	}

	/** Whether a name is a player's on this server. */
	public static boolean online(String name) {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.getConnection() != null && minecraft.getConnection().getPlayerInfo(name) != null;
	}

	public static @Nullable PlayerInfo info(String name) {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(name);
	}

	/** A line arrived in the chat (with its emojis as they are shown). */
	public static void arrived(Component message) {
		ChatLines.arrived(message);
		if (!OrbitClient.get().config().chatBubbles || Minecraft.getInstance().level == null) {
			return;
		}
		String line = EmojiText.plain(message);
		ChatLine read = ChatLine.parse(line, ChatBubbles::online);
		if (read == null || read.relayed()) {
			return;
		}
		String text = line.substring(read.textStart()).strip();
		List<Bubble> mine = BUBBLES.computeIfAbsent(read.name(), name -> new ArrayList<>());
		mine.add(new Bubble(EmojiText.part(message, read.textStart(), line.length()), Emojis.onlyEmojis(text),
			System.currentTimeMillis() + Math.min(10_000, 4_000 + text.length() * 50L)));
		while (mine.size() > MOST) {
			mine.remove(0);
		}
	}

	private static void draw(OrbitGraphics graphics, float partialTick) {
		Minecraft minecraft = Minecraft.getInstance();
		long now = System.currentTimeMillis();
		BUBBLES.values().forEach(bubbles -> bubbles.removeIf(bubble -> bubble.until() < now));
		BUBBLES.values().removeIf(List::isEmpty);
		if (BUBBLES.isEmpty() || minecraft.level == null || minecraft.player == null) {
			return;
		}
		List<Placed> placed = new ArrayList<>();
		for (AbstractClientPlayer player : minecraft.level.players()) {
			List<Bubble> bubbles = BUBBLES.get(player.getGameProfile().name());
			if (bubbles == null || player == minecraft.player && minecraft.options.getCameraType().isFirstPerson() || player.isInvisibleTo(minecraft.player)) {
				continue;
			}
			double distance = player.distanceTo(minecraft.player);
			if (distance > FAR || player != minecraft.player && (player.isDiscrete() || !minecraft.player.hasLineOfSight(player))) {
				continue;
			}
			// Over the nameplate.
			WorldView.Spot spot = WorldView.project(player.getPosition(partialTick).add(0, player.getBbHeight() + (player == minecraft.player && !OrbitClient.get().config().showOwnNameplate ? 0.35 : 0.8), 0));
			if (spot != null) {
				placed.add(new Placed(spot, bubbles, distance));
			}
		}
		// The farthest first: nearer ones go over them.
		placed.sort(Comparator.comparingDouble(Placed::distance).reversed());
		for (Placed one : placed) {
			float scale = (float) Math.max(0.45, Math.min(1, 7 / one.spot().depth()));
			graphics.push();
			graphics.translate(one.spot().x(), one.spot().y());
			graphics.scale(scale, scale);
			int y = 0;
			for (int i = one.bubbles().size() - 1; i >= 0; i--) {
				y -= drawBubble(graphics, minecraft.font, one.bubbles().get(i), y, i == one.bubbles().size() - 1, now) + 2;
			}
			graphics.pop();
		}
	}

	/** Draws a bubble that ends at {@code bottom}; returns its height. */
	private static int drawBubble(OrbitGraphics graphics, Font font, Bubble bubble, int bottom, boolean last, long now) {
		int alpha = (int) Math.max(8, Math.min(255, (bubble.until() - now) / 2));
		if (bubble.emojis() > 0 && bubble.emojis() <= 8) {
			int w = font.width(bubble.text());
			graphics.push();
			graphics.translate(-w, bottom - 20);
			graphics.scale(2, 2);
			graphics.text(font, bubble.text(), 0, 1, 0xFFFFFF | alpha << 24, false);
			graphics.pop();
			return 20;
		}
		List<FormattedCharSequence> lines = font.split(bubble.text(), WIDTH);
		if (lines.size() > 5) {
			lines = lines.subList(0, 5);
		}
		int w = lines.stream().mapToInt(font::width).max().orElse(0) + 10;
		int h = lines.size() * 10 + 5;
		int x = -w / 2;
		int y = bottom - h;
		Theme.round(graphics, x, y, w, h, 0x1C1C20 | alpha * 220 / 255 << 24);
		if (last) {
			// Pointing at who said it.
			graphics.fill(-2, bottom, 2, bottom + 1, 0x1C1C20 | alpha * 220 / 255 << 24);
			graphics.fill(-1, bottom + 1, 1, bottom + 2, 0x1C1C20 | alpha * 220 / 255 << 24);
		}
		int ly = y + 3;
		for (FormattedCharSequence line : lines) {
			graphics.text(font, line, x + 5, ly, 0xECECEF | alpha << 24, false);
			ly += 10;
		}
		return h;
	}
}
