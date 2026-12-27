package dev.orbit.cosmetic.client.map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.social.PartyLink;
import dev.orbit.cosmetic.client.social.Social;
import dev.orbit.cosmetic.client.social.SocialPopups;
import dev.orbit.cosmetic.client.waypoint.Waypoints;
import dev.orbit.cosmetic.common.map.MapChunk;
import dev.orbit.cosmetic.common.map.MapCodec;
import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The party on the map: where its members are, and the parts of the map they have and this player does not. Both go
 * over the party's live link, between members on the same server only. Each game asks for one part at a time, the
 * nearest first, and answers no faster than {@link #PACE}: it takes as long as it takes, and nobody notices it.
 */
public final class PartyMap {
	/** Bytes a second sent to the others, at most (Orbit Cloud allows no more either). */
	private static final int PACE = 45_000;
	/** A part's bytes, before they are made text for the link. */
	private static final int PART = 45_000;
	private static final int REGIONS_A_PAGE = 1500;
	private static final long SEND_EVERY_MS = 1000;
	private static final long SEND_ANYWAY_MS = 10_000;
	private static final long STALE_MS = 30_000;
	private static final long ANSWER_IN_MS = 30_000;
	private static final long ROUND_EVERY_MS = 20_000;
	/** One who did not answer is left alone for a while. */
	private static final long SILENT_MS = 180_000;

	/** Where a member was last heard to be. */
	static final class Member {
		final UUID uuid;
		String name = "";
		String dimension = "";
		/** The world's seed as the server tells it (hashed), or empty. */
		String world = "";
		/** Whether they have a map to share. */
		boolean map;
		private double x;
		double y;
		private double z;
		private double fromX;
		private double fromZ;
		private long at;

		Member(UUID uuid) {
			this.uuid = uuid;
		}

		/** Gliding from one place heard of to the next; exactly where they are when the game sees them. */
		double[] place(float partialTick) {
			var level = Minecraft.getInstance().level;
			Player seen = level == null ? null : level.getPlayerByUUID(uuid);
			if (seen != null) {
				return new double[] {seen.xo + (seen.getX() - seen.xo) * partialTick, seen.zo + (seen.getZ() - seen.zo) * partialTick};
			}
			double part = Math.min(1, (System.currentTimeMillis() - at) / (double) SEND_EVERY_MS);
			return new double[] {fromX + (x - fromX) * part, fromZ + (z - fromZ) * part};
		}
	}

	private static final Map<UUID, Member> MEMBERS = new HashMap<>();
	/** The position the others have, or null when it must be sent (asked for from the link's thread too). */
	private static volatile @Nullable String sent;
	private static long sentAt;

	private PartyMap() {
	}

	// ---------------------------------------------------------------- where the members are

	/** Someone does not have this player's position: the link is new, or a member is. */
	public static void sendAgain() {
		sent = null;
	}

	/** The party is over for this player. */
	public static void clear() {
		MEMBERS.clear();
		sent = null;
		forgetAsked();
		ANSWERS.clear();
	}

	public static void gone(UUID member) {
		MEMBERS.remove(member);
		forget(member);
	}

	/** Called every tick while Orbit Cloud is used. */
	public static void tick(Social social) {
		if (social.party() == null || !PartyLink.get().connected()) {
			return;
		}
		sendPosition(social);
		sendAnswers();
		ask(social);
	}

	private static void sendPosition(Social social) {
		long now = System.currentTimeMillis();
		if (now - sentAt < SEND_EVERY_MS) {
			return;
		}
		LocalPlayer player = Minecraft.getInstance().player;
		JsonObject json = new JsonObject();
		// (No dimension: they are not shown.)
		boolean shown = player != null && OrbitClient.get().config().shareMap
			&& social.party().members().stream().anyMatch(member -> !member.uuid().equals(social.me()) && PartyLink.playsHere(member.uuid(), PartyLink.get().status(member.uuid())));
		json.addProperty("dimension", shown ? Waypoints.dimension() : "");
		json.addProperty("world", shown ? WorldMap.seed() : "");
		json.addProperty("map", shown && WorldMap.enabled());
		json.addProperty("x", shown ? player.getBlockX() : 0);
		json.addProperty("y", shown ? player.getBlockY() : 0);
		json.addProperty("z", shown ? player.getBlockZ() : 0);
		String text = json.toString();
		if (text.equals(sent) && (!shown || now - sentAt < SEND_ANYWAY_MS)) {
			return;
		}
		sentAt = now;
		sent = text;
		PartyLink.get().signal("position", json);
	}

	public static void received(UUID uuid, String name, JsonObject message) {
		String dimension = message.get("dimension").getAsString();
		if (dimension.isEmpty()) {
			gone(uuid);
			return;
		}
		Member member = MEMBERS.computeIfAbsent(uuid, Member::new);
		double x = message.get("x").getAsInt() + 0.5;
		double z = message.get("z").getAsInt() + 0.5;
		double[] was = member.place(1);
		boolean jumped = !member.dimension.equals(dimension) || Math.hypot(was[0] - x, was[1] - z) > 100;
		member.fromX = jumped ? x : was[0];
		member.fromZ = jumped ? z : was[1];
		member.x = x;
		member.y = message.get("y").getAsInt();
		member.z = z;
		member.name = name;
		member.dimension = dimension;
		member.world = message.get("world").getAsString();
		member.map = message.get("map").getAsBoolean();
		member.at = System.currentTimeMillis();
	}

	/** The members who play on this server now and show where they are. */
	static List<Member> members() {
		Social social = OrbitClient.get().social();
		if (MEMBERS.isEmpty() || social.party() == null) {
			return List.of();
		}
		long now = System.currentTimeMillis();
		return MEMBERS.values().stream().filter(member -> now - member.at < STALE_MS && social.inParty(member.uuid)
			&& PartyLink.playsHere(member.uuid, PartyLink.get().status(member.uuid))).sorted(Comparator.comparing((Member member) -> member.name)).toList();
	}

	/** Those in a dimension (and in that world of the server's, where it has several). */
	static List<Member> in(WorldMap.Dimension dimension) {
		List<Member> members = members();
		if (members.isEmpty()) {
			return members;
		}
		List<String> seeds = dimension == WorldMap.here() ? List.of(WorldMap.seed()) : WorldMap.seedsOf(dimension);
		return members.stream().filter(member -> member.dimension.equals(dimension.id)
			&& (member.world.isEmpty() || seeds.isEmpty() || seeds.contains("") || seeds.contains(member.world))).toList();
	}

	/** Their head with their health under it, around a place of the screen. */
	static void draw(OrbitGraphics graphics, Member member, int x, int y, int size) {
		int left = x - size / 2;
		int top = y - size / 2;
		PartyLink.Status status = PartyLink.get().status(member.uuid);
		boolean health = status != null && status.showsHealth();
		graphics.fill(left - 1, top - 1, left + size + 1, top + size + (health ? 4 : 1), 0xFF141416);
		SocialPopups.face(graphics, member.uuid, member.name, left, top, size);
		if (health) {
			float part = Math.max(0, Math.min(1, status.health() / Math.max(1, status.maxHealth())));
			int color = part > 0.6F ? 0xFF4CD964 : part > 0.3F ? 0xFFFFC83D : 0xFFFF3B3B;
			graphics.fill(left, top + size + 1, left + size, top + size + 3, 0xFF3A3A42);
			graphics.fill(left, top + size + 1, left + (part <= 0 ? 0 : Math.max(1, Math.round(size * part))), top + size + 3, color);
		}
	}

	/** "Name · 14/20". */
	static String describe(Member member) {
		PartyLink.Status status = PartyLink.get().status(member.uuid);
		return status == null || !status.showsHealth() ? member.name
			: member.name + " · " + Math.round(status.health()) + "/" + Math.round(status.maxHealth());
	}

	// ---------------------------------------------------------------- asking for what is missing

	/** One of a member's sheets, and the folder here it goes into. */
	private record Sheet(UUID member, String theirs, String sheet, String ours) {
	}

	/** A region of it; {@code changed}: when theirs last did (seconds). */
	private record Part(Sheet sheet, int x, int z, long changed) {
	}

	/** A question: about their sheets ({@code sheet} null), a sheet's regions ({@code part} null) or a part. */
	private record Ask(UUID member, @Nullable Sheet sheet, @Nullable Part part, int from) {
	}

	private static final Deque<Ask> ASKS = new ArrayDeque<>();
	private static List<Part> parts = new ArrayList<>();
	private static boolean sort;
	/** What was asked for already, and how new theirs was then. */
	private static final Map<Part, Long> DONE = new HashMap<>();
	/** Up to when each sheet's changes are known (seconds, by their clock): the next round asks for newer ones only. */
	private static final Map<Sheet, Long> SINCE = new HashMap<>();
	private static final Map<UUID, Long> NEXT_ROUND = new HashMap<>();
	private static @Nullable Ask waiting;
	private static int waitingId;
	private static long waitingSince;
	private static long nextAsk;
	private static java.nio.file.@Nullable Path askedFor;

	private static void forgetAsked() {
		ASKS.clear();
		parts = new ArrayList<>();
		DONE.clear();
		SINCE.clear();
		NEXT_ROUND.clear();
		waiting = null;
	}

	private static void forget(UUID member) {
		ASKS.removeIf(ask -> ask.member.equals(member));
		parts.removeIf(part -> part.sheet.member.equals(member));
		SINCE.keySet().removeIf(sheet -> sheet.member.equals(member));
		NEXT_ROUND.remove(member);
		if (waiting != null && waiting.member.equals(member)) {
			waiting = null;
		}
	}

	private static Part key(Part part) {
		return new Part(part.sheet, part.x, part.z, 0);
	}

	private static void ask(Social social) {
		WorldMap.Dimension here = WorldMap.here();
		if (here == null || here.folder == null) {
			return;
		}
		if (!java.util.Objects.equals(askedFor, WorldMap.root())) {
			// Another server.
			forgetAsked();
			askedFor = WorldMap.root();
		}
		long now = System.currentTimeMillis();
		if (waiting != null) {
			if (now - waitingSince > ANSWER_IN_MS) {
				UUID silent = waiting.member;
				forget(silent);
				NEXT_ROUND.put(silent, now + SILENT_MS);
			}
			return;
		}
		if (now < nextAsk) {
			return;
		}
		for (Member member : members()) {
			if (member.map && parts.size() < 5000 && ASKS.stream().noneMatch(ask -> ask.member.equals(member.uuid)) && now >= NEXT_ROUND.getOrDefault(member.uuid, 0L)) {
				NEXT_ROUND.put(member.uuid, now + ROUND_EVERY_MS);
				ASKS.add(new Ask(member.uuid, null, null, 0));
			}
		}
		Ask next = ASKS.poll();
		if (next == null && !parts.isEmpty()) {
			if (sort) {
				sort = false;
				sort(here);
			}
			Part part = parts.remove(parts.size() - 1);
			next = new Ask(part.sheet.member, part.sheet, part, 0);
		}
		if (next == null) {
			return;
		}
		waiting = next;
		waitingSince = now;
		int id = ++waitingId;
		JsonObject question = new JsonObject();
		question.addProperty("what", next.part != null ? "part" : next.sheet != null ? "regions" : "sheets");
		if (next.sheet == null) {
			send(next.member, "ask", id, question.toString());
			return;
		}
		question.addProperty("folder", next.sheet.theirs);
		question.addProperty("sheet", next.sheet.sheet);
		if (next.part == null) {
			LocalPlayer player = Minecraft.getInstance().player;
			question.addProperty("x", player == null ? 0 : player.getBlockX() >> 8);
			question.addProperty("z", player == null ? 0 : player.getBlockZ() >> 8);
			question.addProperty("from", next.from);
			question.addProperty("since", SINCE.getOrDefault(next.sheet, 0L));
			send(next.member, "ask", id, question.toString());
			return;
		}
		Part part = next.part;
		MapLayerOf ours = layer(part.sheet.ours, part.sheet.sheet);
		WorldMap.later(() -> {
			BitSet have = have(ours.get(), part.x, part.z);
			Minecraft.getInstance().execute(() -> {
				if (waiting == null || waitingId != id) {
					return;
				}
				if (have.cardinality() == MapLayer.REGION * MapLayer.REGION) {
					DONE.put(key(part), part.changed);
					waiting = null;
					return;
				}
				question.addProperty("x", part.x);
				question.addProperty("z", part.z);
				question.addProperty("have", Base64.getEncoder().encodeToString(have.toByteArray()));
				send(part.sheet.member, "ask", id, question.toString());
			});
		});
	}

	/** The nearest last (they are taken from the end): the sheet being played, then its caves, then the others. */
	private static void sort(WorldMap.Dimension here) {
		LocalPlayer player = Minecraft.getInstance().player;
		int px = player == null ? 0 : player.getBlockX() >> 8;
		int pz = player == null ? 0 : player.getBlockZ() >> 8;
		String folder = here.folder == null ? "" : here.folder.getFileName().toString();
		parts.sort(Comparator.<Part>comparingInt(part -> !part.sheet.ours.equals(folder) ? 2 : part.sheet.sheet.isEmpty() ? 0 : 1)
			.thenComparingDouble(part -> Math.hypot(part.x - px, part.z - pz)).reversed());
	}

	/** Opened on the map's own thread: it lists a folder. */
	private interface MapLayerOf {
		MapLayer get();
	}

	private static MapLayerOf layer(String folder, String sheet) {
		WorldMap.Dimension dimension = WorldMap.open(folder);
		return () -> sheet.isEmpty() ? dimension.surface : dimension.cave(Integer.parseInt(sheet.substring(4)));
	}

	private static BitSet have(MapLayer layer, int x, int z) {
		BitSet have = new BitSet(MapLayer.REGION * MapLayer.REGION);
		if (layer.hasRegion(x, z)) {
			for (int i = 0; i < MapLayer.REGION * MapLayer.REGION; i++) {
				have.set(i, layer.chunk((x << 4) + (i & 15), (z << 4) + (i >> 4)) != null);
			}
		}
		return have;
	}

	private static void answered(UUID from, int id, String data) {
		Ask ask = waiting;
		if (ask == null || id != waitingId || !ask.member.equals(from)) {
			return;
		}
		JsonObject answer = JsonParser.parseString(data).getAsJsonObject();
		boolean more = answer.has("more") && answer.get("more").getAsBoolean();
		if (ask.sheet == null) {
			waiting = null;
			if (answer.get("sheets") instanceof JsonArray sheets) {
				boolean sameServer = PartyLink.tabEntry(from) != null;
				for (JsonElement element : sheets) {
					JsonObject sheet = element.getAsJsonObject();
					String theirs = sheet.get("folder").getAsString();
					List<String> seeds = new ArrayList<>();
					sheet.getAsJsonArray("seeds").forEach(seed -> seeds.add(seed.getAsString()));
					String ours = theirs.length() > 150 ? null : WorldMap.match(theirs, seeds, sheet.get("only").getAsBoolean(), sameServer);
					if (ours == null) {
						continue;
					}
					for (JsonElement name : sheet.getAsJsonArray("sheets")) {
						if (isSheet(name.getAsString()) && (name.getAsString().isEmpty() || MapRules.caves())) {
							ASKS.add(new Ask(from, new Sheet(from, theirs, name.getAsString(), ours), null, 0));
						}
					}
				}
			}
		} else if (ask.part == null) {
			waiting = null;
			if (answer.get("regions") instanceof JsonArray regions) {
				boolean first = parts.stream().noneMatch(part -> part.sheet.equals(ask.sheet));
				for (int i = 0; i + 2 < regions.size(); i += 3) {
					Part part = new Part(ask.sheet, regions.get(i).getAsInt(), regions.get(i + 1).getAsInt(), regions.get(i + 2).getAsLong());
					if (Math.abs(part.x) < 120_000 && Math.abs(part.z) < 120_000 && DONE.getOrDefault(key(part), -1L) != part.changed ) {
						if (!first) {
							parts.removeIf(old -> key(old).equals(key(part)));
						}
						parts.add(part);
					}
				}
				sort = true;
				if (more && ask.from < 200_000) {
					ASKS.addFirst(new Ask(from, ask.sheet, null, ask.from + REGIONS_A_PAGE));
				} else {
					// (Pages take a moment, and so does saving: a little is told twice.)
					SINCE.put(ask.sheet, answer.get("now").getAsLong() - 60);
				}
			}
		} else {
			Part part = ask.part;
			byte[] chunks = answer.has("chunks") ? Base64.getDecoder().decode(answer.get("chunks").getAsString()) : new byte[0];
			MapLayerOf ours = layer(part.sheet.ours, part.sheet.sheet);
			WorldMap.later(() -> {
				int kept = 0;
				try {
					for (MapCodec.Placed placed : chunks.length == 0 ? List.<MapCodec.Placed>of() : MapCodec.readSent(new ByteArrayInputStream(chunks))) {
						// Only what is missing: what this player saw themselves stays.
						if (placed.x() >> 4 == part.x && placed.z() >> 4 == part.z && WorldMap.keepMissing(ours.get(), placed.x(), placed.z(), placed.chunk())) {
							kept++;
						}
					}
				} catch (IOException | RuntimeException e) {
					OrbitClient.LOGGER.debug("Map: a part from the party cannot be read", e);
				}
				boolean again = more && kept > 0;
				Minecraft.getInstance().execute(() -> {
					if (waiting != ask) {
						return;
					}
					waiting = null;
					if (again) {
						parts.add(part);
					} else {
						DONE.put(key(part), part.changed);
					}
				});
			});
		}
	}

	private static boolean isSheet(String name) {
		return name.isEmpty() || name.matches("cave-?\\d{1,3}");
	}

	// ---------------------------------------------------------------- answering

	private record Answer(UUID to, int id, String data) {
	}

	private static final Deque<Answer> ANSWERS = new ArrayDeque<>();
	private static int preparing;
	private static long nextAnswer;

	private static void sendAnswers() {
		long now = System.currentTimeMillis();
		if (now >= nextAnswer && !ANSWERS.isEmpty()) {
			Answer answer = ANSWERS.poll();
			nextAnswer = now + answer.data.length() * 1000L / PACE;
			send(answer.to, "answer", answer.id, answer.data);
		}
	}

	private static void send(UUID to, String kind, int id, String data) {
		JsonObject json = new JsonObject();
		json.addProperty("to", to.toString());
		json.addProperty("kind", kind);
		json.addProperty("id", id);
		json.addProperty("data", data);
		PartyLink.get().signal("map", json);
	}

	/** A message about the map from a member. */
	public static void message(UUID from, JsonObject message) {
		int id = message.get("id").getAsInt();
		try {
			switch (message.get("kind").getAsString()) {
				case "ask" -> asked(from, id, JsonParser.parseString(message.get("data").getAsString()).getAsJsonObject());
				case "answer" -> answered(from, id, message.get("data").getAsString());
				case "busy" -> {
					// Orbit Cloud passed enough on for now: the same again in a while.
					if (waiting != null && id == waitingId && waiting.member.equals(from)) {
						ASKS.addFirst(waiting);
						waiting = null;
						nextAsk = System.currentTimeMillis() + 5_000;
					}
				}
				default -> {
				}
			}
		} catch (RuntimeException e) {
			OrbitClient.LOGGER.debug("Map: an unreadable message from the party", e);
		}
	}

	private static void asked(UUID from, int id, JsonObject question) {
		if (ANSWERS.size() + preparing >= 16) {
			return;
		}
		if (!OrbitClient.get().config().shareMap || WorldMap.here() == null || !OrbitClient.get().social().inParty(from)
			|| !PartyLink.playsHere(from, PartyLink.get().status(from))) {
			ANSWERS.add(new Answer(from, id, "{}"));
			return;
		}
		String what = question.get("what").getAsString();
		List<String> folders = WorldMap.dimensions();
		if (what.equals("sheets")) {
			JsonArray sheets = new JsonArray();
			for (String folder : folders) {
				JsonObject sheet = new JsonObject();
				sheet.addProperty("folder", folder);
				JsonArray seeds = new JsonArray();
				WorldMap.seedsOf(WorldMap.open(folder)).forEach(seeds::add);
				sheet.add("seeds", seeds);
				sheet.addProperty("only", folders.stream().filter(other -> WorldMap.id(other).equals(WorldMap.id(folder))).count() == 1);
				JsonArray names = new JsonArray();
				names.add("");
				WorldMap.caves(folder).stream().filter(PartyMap::isSheet).forEach(names::add);
				sheet.add("sheets", names);
				sheets.add(sheet);
			}
			JsonObject answer = new JsonObject();
			answer.add("sheets", sheets);
			ANSWERS.add(new Answer(from, id, answer.toString()));
			return;
		}
		String folder = question.get("folder").getAsString();
		String sheet = question.get("sheet").getAsString();
		if (!folders.contains(folder) || !isSheet(sheet)) {
			ANSWERS.add(new Answer(from, id, "{}"));
			return;
		}
		MapLayerOf layer = layer(folder, sheet);
		preparing++;
		WorldMap.later(() -> {
			String data = "{}";
			try {
				data = (what.equals("regions") ? regions(layer.get(), question) : part(layer.get(), question)).toString();
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.debug("Map: a part cannot be sent to the party", e);
			}
			String answer = data;
			Minecraft.getInstance().execute(() -> {
				preparing--;
				ANSWERS.add(new Answer(from, id, answer));
			});
		});
	}

	/** Three numbers a region: x, z and when it changed; the nearest to where they are first. */
	private static JsonObject regions(MapLayer layer, JsonObject question) {
		int px = question.get("x").getAsInt();
		int pz = question.get("z").getAsInt();
		int from = Math.max(0, question.get("from").getAsInt());
		long since = question.get("since").getAsLong();
		List<Long> known = layer.known().stream().filter(key -> since <= 0 || layer.changedAt((int) (key >> 32), (int) (long) key) >= since).sorted(Comparator.<Long>comparingDouble(key -> Math.hypot((int) (key >> 32) - (double) px, (int) (long) key - (double) pz))
			.thenComparing(Comparator.naturalOrder())).toList();
		JsonArray regions = new JsonArray();
		for (long key : known.subList(Math.min(from, known.size()), Math.min(from + REGIONS_A_PAGE, known.size()))) {
			int x = (int) (key >> 32);
			int z = (int) key;
			regions.add(x);
			regions.add(z);
			regions.add(layer.changedAt(x, z));
		}
		JsonObject answer = new JsonObject();
		answer.add("regions", regions);
		answer.addProperty("now", System.currentTimeMillis() / 1000);
		answer.addProperty("more", from + REGIONS_A_PAGE < known.size());
		return answer;
	}

	private static JsonObject part(MapLayer layer, JsonObject question) throws IOException {
		int x = question.get("x").getAsInt();
		int z = question.get("z").getAsInt();
		BitSet have = BitSet.valueOf(Base64.getDecoder().decode(question.get("have").getAsString()));
		List<MapCodec.Placed> chunks = new ArrayList<>();
		if (layer.hasRegion(x, z)) {
			for (int i = 0; i < MapLayer.REGION * MapLayer.REGION; i++) {
				int cx = (x << 4) + (i & 15);
				int cz = (z << 4) + (i >> 4);
				MapChunk chunk = have.get(i) ? null : layer.chunk(cx, cz);
				if (chunk != null && !chunk.isEmpty()) {
					chunks.add(new MapCodec.Placed(cx, cz, chunk));
				}
			}
		}
		JsonObject answer = new JsonObject();
		if (!chunks.isEmpty()) {
			int count = Math.min(128, chunks.size());
			byte[] packed;
			while (true) {
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				MapCodec.write(out, chunks.subList(0, count));
				packed = out.toByteArray();
				if (packed.length <= PART || count == 1) {
					break;
				}
				count = Math.max(1, (int) Math.min(count - 1, count * (long) PART / packed.length));
			}
			answer.addProperty("chunks", Base64.getEncoder().encodeToString(packed));
			answer.addProperty("more", count < chunks.size());
		}
		return answer;
	}
}
