package dev.orbit.cosmetic.client.waypoint;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.social.PartyLink;
import dev.orbit.cosmetic.client.social.Social;
import dev.orbit.cosmetic.common.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The waypoints of the party: each member's game sends the ones they share over the party's live link, and the
 * others show them (with the member's head) while they play on the same server. Nothing is kept: they go with the
 * member, or the party.
 */
public final class PartyWaypoints {
	/** As many as Orbit Cloud passes on. */
	private static final int MOST = 100;
	private static final long SEND_EVERY_MS = 1000;

	private static final Map<UUID, List<Waypoint>> THEIRS = new HashMap<>();
	/** Members' waypoints the player hid for themselves. */
	private static final Set<UUID> HIDDEN = new HashSet<>();
	/** What the others have ("" for nothing), or null when it must be sent (asked for from the link's thread too). */
	private static volatile @Nullable String sent;
	private static long sentAt;

	private PartyWaypoints() {
	}

	/** Someone does not have this player's waypoints: the link is new, or a member is. */
	public static void sendAgain() {
		sent = null;
	}

	/** The party is over for this player. */
	public static void clear() {
		THEIRS.clear();
		sent = null;
	}

	public static void gone(UUID member) {
		THEIRS.remove(member);
	}

	/** Whether a member is on this very server: its player list has them (their game may go by another ID there). */
	private static boolean isHere(UUID member, String name) {
		var connection = Minecraft.getInstance().getConnection();
		return connection != null && (connection.getPlayerInfo(member) != null || !name.isEmpty() && connection.getPlayerInfo(name) != null);
	}

	/** Called every tick while Orbit Cloud is used: sends this player's when they changed. */
	public static void tick(Social social) {
		long now = System.currentTimeMillis();
		if (social.party() == null || !PartyLink.get().connected() || now - sentAt < SEND_EVERY_MS) {
			return;
		}
		sentAt = now;
		JsonArray list = new JsonArray();
		// Only while a member plays here: nobody else has a use for them.
		if (OrbitClient.get().config().shareWaypoints && social.party().members().stream().anyMatch(member -> !member.uuid().equals(social.me()) && isHere(member.uuid(), member.name()))) {
			List<Waypoint> shared = Waypoints.here().stream().filter(waypoint -> waypoint.shared).toList();
			for (Waypoint waypoint : shared.subList(Math.max(0, shared.size() - MOST), shared.size())) {
				JsonObject json = waypoint.toJson();
				json.remove("shown");
				json.remove("shared");
				json.addProperty("temporary", waypoint.temporary);
				if (waypoint.floating) {
					// (It goes up and down with this player: not worth telling each time.)
					json.addProperty("y", 64);
				}
				list.add(json);
			}
		}
		String text = list.isEmpty() ? "" : list.toString();
		if (text.equals(sent)) {
			return;
		}
		sent = text;
		JsonObject fields = new JsonObject();
		fields.add("waypoints", list);
		PartyLink.get().signal("waypoints", fields);
	}

	/** All the waypoints a member shares now. */
	public static void received(UUID member, String name, JsonObject message) {
		List<Waypoint> list = new ArrayList<>();
		if (message.get("waypoints") instanceof JsonArray array) {
			for (JsonElement element : array) {
				Waypoint waypoint = element instanceof JsonObject json ? Waypoint.fromJson(json) : null;
				if (waypoint != null && list.size() < MOST) {
					waypoint.owner = member;
					waypoint.ownerName = name;
					waypoint.temporary = element.getAsJsonObject().has("temporary") && element.getAsJsonObject().get("temporary").getAsBoolean();
					waypoint.shown = !HIDDEN.contains(waypoint.id);
					list.add(waypoint);
				}
			}
		}
		THEIRS.put(member, list);
	}

	/** The members' who play here now. */
	public static List<Waypoint> here() {
		Social social = OrbitClient.get().social();
		if (THEIRS.isEmpty() || social.party() == null) {
			return List.of();
		}
		List<Waypoint> here = new ArrayList<>();
		THEIRS.forEach((member, list) -> {
			if (!list.isEmpty() && social.inParty(member) && isHere(member, list.get(0).ownerName)) {
				here.addAll(list);
			}
		});
		return here;
	}

	/** Shows or hides a member's waypoint for this player only. */
	public static void show(Waypoint waypoint, boolean shown) {
		waypoint.shown = shown;
		if (shown) {
			HIDDEN.remove(waypoint.id);
		} else {
			HIDDEN.add(waypoint.id);
		}
	}
}
