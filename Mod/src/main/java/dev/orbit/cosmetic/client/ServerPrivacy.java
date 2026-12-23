package dev.orbit.cosmetic.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.client.social.PartyLink;
import dev.orbit.cosmetic.client.social.ServerLinks;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Whether the Discord status, and what friends see in Orbit, name the server played on, or says "a private server". The player chooses for each
 * server; left automatic, only servers anyone could know are named: those of the Recommended tab, and those with an
 * address of words (not numbers) and enough players on them. What is not known yet counts as private. Game thread.
 */
public final class ServerPrivacy {
	public enum Choice {
		AUTOMATIC, PUBLIC, PRIVATE;

		public Component label() {
			return Component.translatable("orbit_cosmetic.settings.server_privacy." + name().toLowerCase(Locale.ROOT));
		}

		public Choice next() {
			return values()[(ordinal() + 1) % values().length];
		}
	}

	private static final int ENOUGH_PLAYERS = 15;
	/** Endings of names that only work inside a network. */
	private static final Set<String> LOCAL = Set.of("local", "localhost", "localdomain", "lan", "home", "internal", "arpa");
	private static final long PING_AGAIN_MS = 120_000;
	private static final long ASK_AGAIN_MS = 60_000;

	/** The networks of the Recommended tab's servers, or null until Orbit Cloud answered. */
	private static Set<String> recommended;
	private static long askedAt;

	/** Pings the server played on: its own count, as its player list can be made up or show one lobby only. */
	private static final ServerLinks PINGS = new ServerLinks();
	private static String pinged = "";
	private static long pingedAt;
	private static int players;

	private ServerPrivacy() {
	}

	/** Whether anyone is told where the player plays: on Discord, or friends in Orbit. */
	public static boolean matters() {
		return OrbitData.settings().discordPresence || OrbitClient.get().config().useBackend && OrbitClient.get().config().shareActivity;
	}

	public static Choice choice(String address) {
		return OrbitData.settings().serverPrivacy.getOrDefault(key(address), Choice.AUTOMATIC);
	}

	public static void choose(String address, Choice choice) {
		String key = key(address);
		if (key.isEmpty()) {
			return;
		}
		if (choice == Choice.AUTOMATIC) {
			OrbitData.settings().serverPrivacy.remove(key);
		} else {
			OrbitData.settings().serverPrivacy.put(key, choice);
		}
		OrbitData.settings().save();
	}

	/** An address as it is kept: however it was typed, the same server is the same one. */
	private static String key(String address) {
		return address.trim().toLowerCase(Locale.ROOT).replaceAll(":25565$", "").replaceAll("\\.+$", "");
	}

	/** Whether Discord and friends may be told this server now (asked again and again while on it). */
	static boolean isPublic(String address) {
		Choice choice = choice(address);
		if (choice != Choice.AUTOMATIC) {
			return choice == Choice.PUBLIC;
		}
		return hasDomain(address) && (isRecommended(address) || players(address) >= ENOUGH_PLAYERS);
	}

	/** Whether it is a name of the internet ("play.example.net"), not numbers or a name of a home network. */
	static boolean hasDomain(String address) {
		String host = key(address).replaceAll(":\\d+$", "");
		int dot = host.lastIndexOf('.');
		if (dot <= 0 || host.contains(":")) {
			return false;
		}
		String ending = host.substring(dot + 1);
		return !LOCAL.contains(ending) && ending.chars().anyMatch(Character::isLetter);
	}

	/** By network: mc.hypixel.net is recommended, so hypixel.net is too. */
	private static boolean isRecommended(String address) {
		long now = System.currentTimeMillis();
		if (recommended == null && now - askedAt > ASK_AGAIN_MS && OrbitClient.get().config().useBackend) {
			askedAt = now;
			OrbitClient.get().backend().recommendedServers(servers -> {
				Set<String> found = new HashSet<>();
				for (JsonElement element : servers) {
					if (element instanceof JsonObject server && server.has("address")) {
						found.add(PartyLink.network(server.get("address").getAsString()));
					}
				}
				recommended = found;
			}, error -> {
			});
		}
		return recommended != null && recommended.contains(PartyLink.network(address));
	}

	/** How many play there, as its last ping said (0 until one answered). */
	private static int players(String address) {
		long now = System.currentTimeMillis();
		if (!address.equals(pinged) || now - pingedAt > PING_AGAIN_MS) {
			if (!address.equals(pinged)) {
				players = 0;
			}
			PINGS.close();
			pinged = address;
			pingedAt = now;
		}
		ServerData data = PINGS.status(address, null);
		PINGS.tick();
		if (ServerLinks.ping(data) == ServerLinks.Ping.ANSWERED) {
			players = data.players == null ? 0 : data.players.online();
		} else if (ServerLinks.ping(data) == ServerLinks.Ping.UNREACHABLE) {
			players = 0;
		}
		return players;
	}
}
