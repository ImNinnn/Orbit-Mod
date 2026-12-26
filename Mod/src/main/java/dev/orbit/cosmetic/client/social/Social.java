package dev.orbit.cosmetic.client.social;

import dev.orbit.cosmetic.common.util.Lists;
import dev.orbit.cosmetic.common.social.SocialCrypto;
import dev.orbit.cosmetic.client.gfx.OrbitTextures;
import dev.orbit.cosmetic.client.gfx.OrbitSkin;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.screenshot.ScreenshotLibrary;
import dev.orbit.cosmetic.client.video.VideoTools;
import dev.orbit.cosmetic.common.video.Ffmpeg;
import dev.orbit.cosmetic.common.video.VideoInfo;
import dev.orbit.cosmetic.common.video.VideoJobs;
import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Orbit's friends: the friend list, requests and blocked players (kept by Orbit Cloud), and messages, kept on this
 * computer as they arrive: Orbit Cloud deletes them 30 days after they were seen. A conversation's messages are
 * end-to-end encrypted (see {@link SocialCrypto}) when the player turns it on for it; otherwise they are sent as
 * they are, over HTTPS. Game thread only; network calls run in the background.
 */
public final class Social {
	/**
	 * Someone on the lists; {@code hosting} is the world a friend hosts (address, world, motd), or null;
	 * {@code activity} what they do while online ({"key": "server", "argument": "mc.hypixel.net"}), or null.
	 */
	public record Person(UUID uuid, String name, double lastSeen, boolean online, @Nullable JsonObject hosting, @Nullable JsonObject activity) {
		public Person(UUID uuid, String name, double lastSeen, boolean online, @Nullable JsonObject hosting) {
			this(uuid, name, lastSeen, online, hosting, null);
		}
	}

	/**
	 * One message of a conversation; {@code content} is what was sent (see {@link #send}), null if unreadable here;
	 * {@code encrypted} when it was end-to-end encrypted.
	 */
	public record Entry(String id, UUID from, double at, @Nullable JsonObject content, boolean encrypted, boolean edited, boolean deleted) {
		public Entry(String id, UUID from, double at, @Nullable JsonObject content, boolean encrypted) {
			this(id, from, at, content, encrypted, false, false);
		}

		public boolean mine(UUID me) {
			return from.equals(me);
		}
	}

	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
	private static final long FAST_POLL_MS = 4000;
	private static final long SLOW_POLL_MS = 30_000;
	/** While Orbit Cloud tells us about news at once (see {@link #tick}), checking now and then is only a fallback. */
	private static final long LIVE_POLL_MS = 60_000;
	private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;

	private List<Person> friends = List.of();
	private List<Person> incoming = List.of();
	private List<Person> outgoing = List.of();
	private List<Person> blocked = List.of();
	private final Set<UUID> blockedIds = new HashSet<>();
	private Map<UUID, Integer> unread = Map.of();
	/** Group chats the player is in, and the colours of friends' statistics pages (their chats are tinted with them). */
	private Map<UUID, Group> groups = Map.of();
	private Map<UUID, Integer> colors = Map.of();
	private double memberSince;
	private boolean loaded;
	private @Nullable String problem;
	private final Map<UUID, List<Entry>> chats = new HashMap<>();
	private List<Entry> broadcasts = new ArrayList<>();
	private final Set<String> seenBroadcasts = new HashSet<>();
	/** Conversations whose messages are end-to-end encrypted. */
	private final Set<UUID> encryptedChats = new HashSet<>();
	private final Map<UUID, Supplier<OrbitSkin>> skins = new HashMap<>();
	private final Set<UUID> skinsRequested = new HashSet<>();
	/** When a face's lookup may be tried again, and how many times it was tried. */
	private final Map<UUID, Long> skinRetryAt = new HashMap<>();
	private final Map<UUID, Integer> skinAttempts = new HashMap<>();
	/** The account this was loaded for (another account means other friends and keys). */
	private @Nullable UUID me;
	private SocialCrypto.@Nullable DeviceKey device;
	private boolean deviceRegistered;
	private double since;
	private long lastPoll;
	private long lastState;
	private boolean polling;
	/** The change cursor of Orbit Cloud's wait (-1 before the first), whether a wait is open, and when to retry. */
	private int cursor = -1;
	private boolean waiting;
	private boolean live;
	private long waitAgainAt;
	private long waitBackoff = 2000;
	private long lastStats;
	private boolean profilePulled;
	/** Account totals from Orbit Cloud (-1 before they are known), and what is not sent yet. */
	private long serverPlayed = -1;
	private long serverScreenshots = -1;
	private long pendingPlayed;
	private long pendingScreenshots;
	private boolean activitySeeded;
	private long lastActivity;
	private static final long ACTIVITY_EVERY_MS = 60_000;
	private final CloudWardrobe wardrobe = new CloudWardrobe();
	private static final long STATS_EVERY_MS = 10 * 60_000;
	/** The conversation shown on screen (its new messages are seen, not announced), or null. */
	private @Nullable UUID viewing;
	/** Changes whenever anything shown changed, so screens know to refresh. */
	private int version;

	public int version() {
		return version;
	}

	public boolean isLoaded() {
		return loaded;
	}

	public @Nullable String problem() {
		return problem;
	}

	public List<Person> friends() {
		return friends;
	}

	public List<Person> incoming() {
		return incoming;
	}

	public List<Person> outgoing() {
		return outgoing;
	}

	public List<Person> blocked() {
		return blocked;
	}

	public boolean isBlocked(UUID player) {
		return blockedIds.contains(player);
	}

	public int unread(UUID friend) {
		if (friend.equals(ORBIT)) {
			return (int) broadcasts.stream().filter(entry -> !seenBroadcasts.contains(entry.id())).count();
		}
		Group group = groups.get(friend);
		if (group != null) {
			return group.unread();
		}
		return unread.getOrDefault(friend, 0);
	}

	public int unreadTotal() {
		return unread.values().stream().mapToInt(Integer::intValue).sum() + groups.values().stream().mapToInt(Group::unread).sum() + unread(ORBIT);
	}

	public double memberSince() {
		return memberSince;
	}

	public @Nullable UUID me() {
		return me;
	}

	public @Nullable Person friend(UUID uuid) {
		if (uuid.equals(ORBIT)) {
			return broadcasts.isEmpty() ? null : ORBIT_PERSON;
		}
		Group group = groups.get(uuid);
		if (group != null) {
			return group.asPerson(me);
		}
		return friends.stream().filter(person -> person.uuid().equals(uuid)).findFirst().orElse(null);
	}

	public List<Entry> chat(UUID friend) {
		if (friend.equals(ORBIT)) {
			return broadcasts;
		}
		return chats.computeIfAbsent(friend, this::loadChat);
	}

	/**
	 * The last message with each friend, newest conversations first (friends without messages last); Orbit's
	 * messages to every player are one of them.
	 */
	public List<Person> conversations() {
		List<Person> list = new ArrayList<>(friends);
		groups.values().forEach(group -> list.add(group.asPerson(me)));
		if (!broadcasts.isEmpty()) {
			list.add(ORBIT_PERSON);
		}
		list.sort(Comparator.comparingDouble((Person person) -> {
			List<Entry> chat = chat(person.uuid());
			return chat.isEmpty() ? 0 : Lists.last(chat).at();
		}).reversed());
		return list;
	}

	public boolean isViewing(UUID friend) {
		return friend.equals(viewing);
	}

	/** Shows a conversation on screen: its messages are marked seen. */
	public void view(@Nullable UUID friend) {
		viewing = friend;
		if (ORBIT.equals(friend)) {
			boolean added = false;
			for (Entry entry : broadcasts) {
				added |= seenBroadcasts.add(entry.id());
			}
			if (added) {
				saveMeta();
				version++;
			}
			reportSeenBroadcasts();
			return;
		}
		if (friend != null) {
			markSeen(friend, false);
			lastPoll = 0;
		}
	}

	// ---------------------------------------------------------------- group chats

	/** A group chat: its leader, colour, picture (0: the members' heads), members and unread messages. */
	/** The party the player is in: its conversation (a group, or the friend) and members (it has no leader). */
	public record Party(UUID chat, boolean group, List<Person> members) {
	}

	/** A party the player could join: in one of their conversations, started by someone else. */
	public record OpenParty(UUID chat, UUID startedBy, String startedByName, int members, java.util.Set<UUID> memberIds) {
	}

	private @Nullable Party party;
	private Map<UUID, OpenParty> openParties = Map.of();
	/**
	 * The conversations with a party going as of the last state, the player's own included: one they leave goes on
	 * without them, and is no news then.
	 */
	private Set<UUID> partiesGoing = Set.of();
	/** Since when this game tells of parties that start (seconds). */
	private double partiesSince = Double.MAX_VALUE;

	public @Nullable Party party() {
		return party;
	}

	/** The party of a conversation the player could join, or null. */
	public @Nullable OpenParty openParty(UUID chat) {
		return openParties.get(chat);
	}

	/** The parties going in the player's conversations that they are not in. */
	public java.util.Collection<OpenParty> openParties() {
		return openParties.values();
	}

	/** Starts a conversation's party (or joins it, if it has one): a group's ID or a friend's UUID. */
	public void startParty(UUID chat) {
		boolean starting = openParties.get(chat) == null && (party == null || !party.chat().equals(chat));
		JsonObject body = new JsonObject();
		body.addProperty("chat", chat.toString());
		OrbitClient.get().backend().socialCall("POST", "/party", body, result -> {
			// The state answered: shown at once.
			applyParty(result, true);
			version++;
			if (starting && !lastIsPartyInvite(chat)) {
				// A party just started: the conversation gets an invitation to join it (one is enough in a row).
				JsonObject invitation = new JsonObject();
				invitation.addProperty("leader", Minecraft.getInstance().getUser().getName());
				JsonObject content = new JsonObject();
				content.add("party", invitation);
				send(List.of(chat), content, null, () -> {
				});
			}
			refresh();
		}, error -> Notifications.warning(Component.translatable("orbit_cosmetic.party.failed"), Component.literal(error)));
	}

	/** Whether the conversation's last message is already a party invitation. */
	private boolean lastIsPartyInvite(UUID chat) {
		List<Entry> entries = chat(chat);
		return !entries.isEmpty() && Lists.last(entries).content() != null && Lists.last(entries).content().has("party") && !Lists.last(entries).deleted();
	}

	/** Nothing is shown to friends (they see "Online"). */
	private static final String[] HIDDEN_ACTIVITY = {"", ""};
	private String[] sharedActivity;
	private long activitySentAt;

	/** Tells Orbit Cloud what the player does, when it changes (friends see it under their name), unless they hide it. */
	private void shareActivity(long now) {
		boolean share = OrbitClient.get().config().shareActivity;
		String[] activity = !share ? HIDDEN_ACTIVITY : dev.orbit.cosmetic.client.DiscordPresence.activity(Minecraft.getInstance());
		if (java.util.Arrays.equals(activity, sharedActivity) || now - activitySentAt < 5_000) {
			return;
		}
		sharedActivity = activity;
		activitySentAt = now;
		if (!share) {
			OrbitClient.get().backend().socialCall("DELETE", "/activity", null, result -> {
			}, error -> {
				// Must not stay visible: asked again in a minute.
				if (sharedActivity == HIDDEN_ACTIVITY) {
					sharedActivity = null;
					activitySentAt = System.currentTimeMillis() + 55_000;
				}
				OrbitClient.LOGGER.debug("Friends: activity not hidden: {}", error);
			});
			return;
		}
		JsonObject body = new JsonObject();
		body.addProperty("key", activity[0]);
		body.addProperty("argument", activity[1]);
		// The game too, with its mod count: friends see "Minecraft Fabric 1.21.10 - 80 mods".
		body.addProperty("game", dev.orbit.cosmetic.client.DiscordPresence.gameLine());
		OrbitClient.get().backend().socialCall("PUT", "/activity", body, result -> {
		}, error -> OrbitClient.LOGGER.debug("Friends: activity not shared: {}", error));
	}

	/** The player changed whether friends see what they do. */
	public void activitySettingChanged() {
		sharedActivity = null;
		activitySentAt = 0;
	}

	private java.util.Optional<String> partyName(UUID player) {
		return party == null ? java.util.Optional.empty() : party.members().stream().filter(member -> member.uuid().equals(player)).map(Person::name).findFirst();
	}

	/** The name of someone in the party or among the friends ("" when not known). */
	public String nameOf(UUID player) {
		if (player.equals(me)) {
			return Minecraft.getInstance().getUser().getName();
		}
		return partyName(player).orElseGet(() -> friends.stream().filter(person -> person.uuid().equals(player)).map(Person::name).findFirst().orElse(""));
	}

	/** Whether a player is in the party the player is in. */
	public boolean inParty(UUID player) {
		return party != null && party.members().stream().anyMatch(member -> member.uuid().equals(player));
	}

	public void leaveParty() {
		if (party != null) {
			ServerParty.left(party, me);
			PartyVote.left();
		}
		party = null;
		version++;
		OrbitClient.get().backend().socialCall("POST", "/party/leave", new JsonObject(), result -> refresh(), error -> OrbitClient.LOGGER.warn("Party: {}", error));
	}

	/** The party and the parties to join, from the state. */
	private void applyParty(JsonObject state, boolean first) {
		Party now = null;
		if (state.get("party") instanceof JsonObject json) {
			now = new Party(UUID.fromString(json.get("chat").getAsString()), json.get("group").getAsBoolean(), people(json.getAsJsonArray("members")));
		}
		Map<UUID, OpenParty> open = new LinkedHashMap<>();
		if (state.get("open_parties") instanceof JsonArray list) {
			for (JsonElement element : list) {
				JsonObject json = element.getAsJsonObject();
				UUID chat = UUID.fromString(json.get("chat").getAsString());
				java.util.Set<UUID> ids = new java.util.HashSet<>();
				if (json.get("member_ids") instanceof JsonArray memberIds) {
					memberIds.forEach(id -> ids.add(UUID.fromString(id.getAsString())));
				}
				open.put(chat, new OpenParty(chat, UUID.fromString(json.get("started_by").getAsString()), json.get("started_by_name").getAsString(), json.get("members").getAsInt(),
					java.util.Set.copyOf(ids)));
			}
		}
		if (!first) {
			// A party just started in one of the player's conversations: they hear about it once (not of their own).
			for (OpenParty started : open.values()) {
				if (!partiesGoing.contains(started.chat()) && !started.startedBy().equals(me)) {
					Group group = group(started.chat());
					Component where = group != null ? Component.literal(group.name()) : Component.translatable("orbit_cosmetic.party.with_you");
					UUID chat = started.chat();
					// It goes once the player is in that party (joined from the chat, say) or the party is over.
					SocialPopups.action(started.startedBy(), started.startedByName(), Component.translatable("orbit_cosmetic.party.started", started.startedByName()),
						Component.translatable("orbit_cosmetic.party.join_hint", where), Component.translatable("orbit_cosmetic.party.join.short"), () -> startParty(chat),
						() -> openParties.containsKey(chat) && (party == null || !party.chat().equals(chat)));
				}
			}
		}
		party = now;
		openParties = open;
		Set<UUID> going = new HashSet<>(open.keySet());
		if (now != null) {
			going.add(now.chat());
		}
		partiesGoing = going;
	}

	public record Group(UUID id, String name, UUID owner, int color, int picture, List<Person> members, int unread) {
		public static final int MAX_MEMBERS = 10;

		/** Its name, or its members' names (one's own left out), "Alex, Sam, Kim". */
		public String title(@Nullable UUID me) {
			if (!name.isBlank()) {
				return name;
			}
			String names = String.join(", ", members.stream().filter(person -> !person.uuid().equals(me)).map(Person::name).toList());
			return names.isEmpty() ? "?" : names;
		}

		/** The others in the group. */
		public List<Person> others(@Nullable UUID me) {
			return members.stream().filter(person -> !person.uuid().equals(me)).toList();
		}

		/** As a conversation: online while any other member is, else last seen when the last one was. */
		Person asPerson(@Nullable UUID me) {
			List<Person> others = others(me);
			boolean online = others.stream().anyMatch(Person::online);
			double lastSeen = others.stream().mapToDouble(Person::lastSeen).max().orElse(0);
			return new Person(id, title(me), lastSeen, online, null);
		}

		public long onlineCount(@Nullable UUID me) {
			return others(me).stream().filter(Person::online).count();
		}

		Group withUnread(int value) {
			return new Group(id, name, owner, color, picture, members, value);
		}
	}

	public List<Group> groups() {
		return List.copyOf(groups.values());
	}

	public @Nullable Group group(@Nullable UUID id) {
		return id == null ? null : groups.get(id);
	}

	public boolean isGroup(@Nullable UUID id) {
		return id != null && groups.containsKey(id);
	}

	/** The colour a conversation is tinted with: the friend's statistics page, or the group's own; null for none. */
	public @Nullable Integer colorOf(UUID conversation) {
		Group group = groups.get(conversation);
		return group != null ? Integer.valueOf(group.color()) : colors.get(conversation);
	}

	/** Makes a group with these friends (and the player, who leads it). {@code done} gets its ID. */
	public void createGroup(List<UUID> members, String name, Consumer<UUID> done) {
		JsonObject body = new JsonObject();
		JsonArray list = new JsonArray();
		members.forEach(member -> list.add(member.toString()));
		body.add("members", list);
		body.addProperty("name", name);
		OrbitClient.get().backend().socialCall("POST", "/groups", body, created -> {
			refresh();
			done.accept(UUID.fromString(created.get("id").getAsString()));
		}, error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error)));
	}

	private void groupCall(String method, String path, @Nullable JsonObject body) {
		OrbitClient.get().backend().socialCall(method, path, body, ok -> refresh(),
			error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error)));
	}

	public void renameGroup(UUID group, String name) {
		JsonObject body = new JsonObject();
		body.addProperty("name", name);
		groupCall("PATCH", "/groups/" + group, body);
	}

	public void setGroupColor(UUID group, int color) {
		JsonObject body = new JsonObject();
		body.addProperty("color", color & 0xFFFFFF);
		groupCall("PATCH", "/groups/" + group, body);
	}

	public void addGroupMember(UUID group, UUID player) {
		JsonObject body = new JsonObject();
		body.addProperty("player", player.toString());
		groupCall("POST", "/groups/" + group + "/members", body);
	}

	/** Removes a member (the leader), or leaves the group (one's own UUID). */
	public void removeGroupMember(UUID group, UUID player) {
		groupCall("DELETE", "/groups/" + group + "/members/" + player, null);
	}

	public void makeGroupLeader(UUID group, UUID player) {
		JsonObject body = new JsonObject();
		body.addProperty("player", player.toString());
		groupCall("POST", "/groups/" + group + "/leader", body);
	}

	/** The group's picture from an edited image (the screenshot editor's result, which this closes). */
	public void setGroupPicture(UUID group, OrbitImage image) {
		Path file = OrbitClient.get().paths().cache().resolve("group-picture.png");
		Util.ioPool().execute(() -> {
			try (image) {
				Files.createDirectories(file.getParent());
				image.writePng(file);
				Minecraft.getInstance().execute(() -> setGroupPicture(group, file));
			} catch (IOException e) {
				Minecraft.getInstance().execute(() -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(String.valueOf(e.getMessage()))));
			}
		});
	}

	/** The group's picture from a screenshot (the middle square, made small), or back to the heads with null. */
	public void setGroupPicture(UUID group, @Nullable Path screenshot) {
		if (screenshot == null) {
			groupCall("DELETE", "/groups/" + group + "/picture", null);
			return;
		}
		Util.ioPool().execute(() -> {
			try {
				java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(screenshot.toFile());
				int side = Math.min(image.getWidth(), image.getHeight());
				java.awt.image.BufferedImage square = new java.awt.image.BufferedImage(128, 128, java.awt.image.BufferedImage.TYPE_INT_RGB);
				java.awt.Graphics2D g = square.createGraphics();
				g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
				g.drawImage(image, 0, 0, 128, 128, (image.getWidth() - side) / 2, (image.getHeight() - side) / 2,
					(image.getWidth() + side) / 2, (image.getHeight() + side) / 2, null);
				g.dispose();
				java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
				javax.imageio.ImageIO.write(square, "png", out);
				Minecraft.getInstance().execute(() -> OrbitClient.get().backend().socialPutRaw("/groups/" + group + "/picture", out.toByteArray(), ok -> refresh(),
					error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error))));
			} catch (IOException | RuntimeException e) {
				Minecraft.getInstance().execute(() -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(String.valueOf(e.getMessage()))));
			}
		});
	}

	private final Map<String, net.minecraft.resources.Identifier> groupPictures = new HashMap<>();
	private final Set<String> loadingPictures = new HashSet<>();

	/** The group's picture as a texture (downloaded the first time), or null while it has none or it loads. */
	public net.minecraft.resources.@Nullable Identifier groupPicture(Group group) {
		if (group.picture() == 0) {
			return null;
		}
		String key = group.id() + "/" + group.picture();
		net.minecraft.resources.Identifier known = groupPictures.get(key);
		if (known != null || !loadingPictures.add(key)) {
			return known;
		}
		OrbitClient.get().backend().socialDownloadPath("/v1/social/groups/" + group.id() + "/picture", png -> Minecraft.getInstance().execute(() -> {
			try {
				OrbitImage image = OrbitImage.read(png);
				Identifier id = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "group/" + group.id() + "/" + group.picture());
				OrbitTextures.register(id, "Orbit group " + group.id(), image);
				groupPictures.put(key, id);
			} catch (IOException | RuntimeException e) {
				OrbitClient.LOGGER.debug("Friends: group picture not shown: {}", e.toString());
			}
		}), error -> {
		});
		return null;
	}

	// ---------------------------------------------------------------- Orbit's messages to every player

	/** The conversation with Orbit: messages the Orbit team sends to every player (o!sendall). */
	public static final UUID ORBIT = UUID.fromString("00000000-0000-4000-8000-0000000000b1");
	private static final Person ORBIT_PERSON = new Person(ORBIT, "Orbit", 0, false, null);

	public static boolean isOrbit(@Nullable UUID player) {
		return ORBIT.equals(player);
	}

	/** Orbit Cloud has Orbit's messages sent up to then as read by this player (in any of their games). */
	private double broadcastsSeenUntil;

	/** Tells Orbit Cloud up to which of Orbit's messages the player has read, unless it knows. */
	private void reportSeenBroadcasts() {
		double until = 0;
		for (Entry entry : broadcasts) {
			if (!seenBroadcasts.contains(entry.id())) {
				break;
			}
			until = entry.at();
		}
		if (until <= broadcastsSeenUntil) {
			return;
		}
		double before = broadcastsSeenUntil;
		broadcastsSeenUntil = until;
		JsonObject body = new JsonObject();
		body.addProperty("until", until);
		OrbitClient.get().backend().socialCall("POST", "/broadcasts/seen", body, ok -> {
		}, error -> {
			// Told again with the next look at them.
			broadcastsSeenUntil = before;
			OrbitClient.LOGGER.debug("Friends: Orbit's messages not marked read: {}", error);
		});
	}

	/**
	 * Orbit's messages as Orbit Cloud has them now (a taken-back one disappears); new ones pop up. Those sent up to
	 * {@code seenUntil} were read in one of the player's games, maybe not this one.
	 */
	private void applyBroadcasts(JsonArray list, double seenUntil) {
		broadcastsSeenUntil = Math.max(broadcastsSeenUntil, seenUntil);
		List<Entry> entries = new ArrayList<>();
		for (JsonElement element : list) {
			JsonObject broadcast = element.getAsJsonObject();
			String id = broadcast.get("id").getAsString();
			JsonObject content = new JsonObject();
			content.addProperty("text", broadcast.has("text") ? broadcast.get("text").getAsString() : "");
			if (broadcast.has("picture") && broadcast.get("picture").getAsBoolean()) {
				JsonObject picture = new JsonObject();
				picture.addProperty("id", id);
				picture.addProperty("broadcast", true);
				content.add("image", picture);
			}
			entries.add(new Entry(id, ORBIT, broadcast.get("at").getAsDouble(), content, false));
		}
		entries.sort(Comparator.comparingDouble(Entry::at));
		boolean read = false;
		for (Entry entry : entries) {
			if (entry.at() <= broadcastsSeenUntil) {
				read |= seenBroadcasts.add(entry.id());
			}
		}
		if (entries.equals(broadcasts)) {
			if (read) {
				saveMeta();
				version++;
			}
			reportSeenBroadcasts();
			return;
		}
		// One popup: the newest message not seen yet, if it is recent (not the history of a new computer).
		Entry newest = null;
		for (Entry entry : entries) {
			if (!seenBroadcasts.contains(entry.id()) && broadcasts.stream().noneMatch(old -> old.id().equals(entry.id()))) {
				if (ORBIT.equals(viewing)) {
					seenBroadcasts.add(entry.id());
				} else {
					newest = entry;
				}
			}
		}
		if (newest != null && newest.at() > System.currentTimeMillis() / 1000.0 - 3 * 86400) {
			SocialPopups.message(ORBIT, "Orbit", newest.content());
		}
		broadcasts = entries;
		saveMeta();
		version++;
		reportSeenBroadcasts();
	}

	// ---------------------------------------------------------------- the account

	private Path folder() {
		return OrbitClient.get().paths().root().resolve(".social").resolve(String.valueOf(me));
	}

	/**
	 * Follows the signed-in account; called every tick. From launch on, a wait is always open on Orbit Cloud: it
	 * answers as soon as a message or a friend request arrives, which is then fetched at once. Orbit Cloud is also
	 * checked now and then, more often while the wait does not work.
	 */
	public void tick() {
		Minecraft minecraft = Minecraft.getInstance();
		UUID account = minecraft.getUser().getProfileId();
		if (account == null || !OrbitClient.get().config().cloudAllowed()) {
			PartyLink.get().stop();
			// Orbit Cloud may forget it meanwhile: told again when it is back on.
			sharedActivity = null;
			return;
		}
		if (!account.equals(me)) {
			switchAccount(account);
		}
		long now = System.currentTimeMillis();
		PartyLink.get().tick(this);
		dev.orbit.cosmetic.client.waypoint.PartyWaypoints.tick(this);
		dev.orbit.cosmetic.client.map.PartyMap.tick(this);
		ServerParty.tick(this);
		PartyVote.tick(this);
		if (loaded) {
			shareActivity(System.currentTimeMillis());
		}
		if (!waiting && device != null && now >= waitAgainAt) {
			waitForNews(account);
		}
		if (loaded && now - lastStats > STATS_EVERY_MS) {
			shareStats();
		}
		if (loaded) {
			wardrobe.tick();
			if (now - lastActivity > ACTIVITY_EVERY_MS && (pendingPlayed > 0 || pendingScreenshots > 0 || !activitySeeded)) {
				reportActivity();
			}
		}
		if (now - lastState > SLOW_POLL_MS) {
			lastState = now;
			refresh();
		}
		long interval = live ? LIVE_POLL_MS : viewing != null || dev.orbit.cosmetic.client.compat.Compat.screen() instanceof SocialScreen ? FAST_POLL_MS : SLOW_POLL_MS;
		if (!polling && now - lastPoll > interval && device != null) {
			lastPoll = now;
			poll();
		}
	}

	private void waitForNews(UUID account) {
		waiting = true;
		OrbitClient.get().backend().socialWait(cursor, answer -> {
			waiting = false;
			if (!account.equals(me)) {
				return;
			}
			int next = answer.get("cursor").getAsInt();
			OrbitClient.get().backend().signals(answer.get("signals") instanceof JsonObject signals ? signals : null);
			live = true;
			waitBackoff = 2000;
			if (next != cursor) {
				cursor = next;
				// Fetched on the next tick (after the check under way, if there is one).
				lastPoll = 0;
				lastState = 0;
			}
		}, error -> {
			waiting = false;
			live = false;
			waitAgainAt = System.currentTimeMillis() + waitBackoff;
			waitBackoff = Math.min(60_000, waitBackoff * 2);
		});
	}

	private void switchAccount(UUID account) {
		me = account;
		friends = incoming = outgoing = blocked = List.of();
		party = null;
		openParties = Map.of();
		partiesGoing = Set.of();
		partiesSince = Double.MAX_VALUE;
		blockedIds.clear();
		unread = Map.of();
		chats.clear();
		loaded = false;
		sharedActivity = null;
		activitySentAt = 0;
		deviceRegistered = false;
		lastState = 0;
		lastPoll = 0;
		cursor = -1;
		live = false;
		waitAgainAt = 0;
		profilePulled = false;
		serverPlayed = -1;
		serverScreenshots = -1;
		activitySeeded = false;
		wardrobe.reset();
		try {
			// In gg.orbit.mod: every instance of this computer user reads the same messages.
			device = SocialCrypto.deviceKey(dev.orbit.cosmetic.client.OrbitData.deviceKey(me));
			JsonObject meta = readJson(folder().resolve("meta.json"));
			since = meta != null && meta.has("since") ? meta.get("since").getAsDouble() : 0;
			encryptedChats.clear();
			seenBroadcasts.clear();
			broadcastsSeenUntil = 0;
			broadcasts = new ArrayList<>();
			if (meta != null && meta.get("broadcasts_seen") instanceof JsonArray seen) {
				seen.forEach(id -> seenBroadcasts.add(id.getAsString()));
			}
			if (meta != null && meta.get("encrypted") instanceof JsonArray encrypted) {
				encrypted.forEach(friend -> encryptedChats.add(UUID.fromString(friend.getAsString())));
			}
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Friends: no key for this computer", e);
			device = null;
		}
		version++;
	}

	/** Reloads friends, requests and blocked players now. */
	public void refresh() {
		lastState = System.currentTimeMillis();
		if (me != null && mergeSeenBroadcasts()) {
			version++;
		}
		OrbitClient.get().backend().socialCall("GET", "/state", null, this::applyState, error -> {
			problem = error;
			version++;
		});
		UUID account = me;
		OrbitClient.get().backend().socialCall("GET", "/broadcasts", null, result -> {
			if (java.util.Objects.equals(account, me) && result.get("broadcasts") instanceof JsonArray list) {
				applyBroadcasts(list, result.has("seen_until") ? result.get("seen_until").getAsDouble() : 0);
			}
		}, error -> {
		});
		if (device != null && !deviceRegistered) {
			JsonObject body = new JsonObject();
			body.addProperty("id", device.id());
			body.addProperty("public_key", device.publicKey());
			OrbitClient.get().backend().socialCall("PUT", "/devices", body, ok -> deviceRegistered = true, error -> OrbitClient.LOGGER.warn("Friends: {}", error));
		}
	}

	private void applyState(JsonObject state) {
		boolean first = !loaded;
		problem = null;
		loaded = true;
		if (first) {
			// The connection made at launch: Orbit Cloud is there.
			OrbitClient.get().backend().announceConnected();
			pullProfile();
			syncHidden();
		}
		Set<UUID> known = new HashSet<>();
		incoming.forEach(person -> known.add(person.uuid()));
		Set<UUID> wasOnline = new HashSet<>();
		friends.forEach(person -> {
			if (person.online()) {
				wasOnline.add(person.uuid());
			}
		});
		List<Person> before = friends;
		friends = people(state.getAsJsonArray("friends"));
		if (!first && OrbitClient.get().config().friendOnlineNotifications) {
			for (Person person : friends) {
				boolean knownBefore = before.stream().anyMatch(p -> p.uuid().equals(person.uuid()));
				if (person.online() && knownBefore && !wasOnline.contains(person.uuid())) {
					OrbitClient.LOGGER.info("Friends: {} is online", person.name());
					SocialPopups.online(person.uuid(), person.name());
				}
			}
		}
		incoming = people(state.getAsJsonArray("incoming"));
		for (Person person : incoming) {
			if (!first && !known.contains(person.uuid())) {
				SocialPopups.request(person.uuid(), person.name());
			}
		}
		outgoing = people(state.getAsJsonArray("outgoing"));
		blocked = people(state.getAsJsonArray("blocked"));
		Map<UUID, Integer> pageColors = new HashMap<>();
		if (state.get("friends") instanceof JsonArray list) {
			for (JsonElement element : list) {
				JsonObject json = element.getAsJsonObject();
				JsonElement color = json.get("color");
				if (color != null && color.isJsonPrimitive()) {
					pageColors.put(UUID.fromString(json.get("uuid").getAsString()), color.getAsInt() & 0xFFFFFF);
				}
			}
		}
		colors = pageColors;
		Map<UUID, Group> found = new LinkedHashMap<>();
		if (state.get("groups") instanceof JsonArray list) {
			for (JsonElement element : list) {
				JsonObject json = element.getAsJsonObject();
				UUID id = UUID.fromString(json.get("id").getAsString());
				found.put(id, new Group(id, json.get("name").getAsString(), UUID.fromString(json.get("owner").getAsString()), json.get("color").getAsInt() & 0xFFFFFF,
					json.get("picture").getAsInt(), people(json.getAsJsonArray("members")), json.get("unread").getAsInt()));
			}
		}
		groups = found;
		blockedIds.clear();
		blocked.forEach(person -> blockedIds.add(person.uuid()));
		Map<UUID, Integer> counts = new HashMap<>();
		if (state.get("unread") instanceof JsonObject unreadJson) {
			for (Map.Entry<String, JsonElement> entry : unreadJson.entrySet()) {
				counts.put(UUID.fromString(entry.getKey()), entry.getValue().getAsInt());
			}
		}
		unread = counts;
		// The conversation on screen is read: Orbit Cloud may have counted messages before it heard so.
		if (viewing != null && !ORBIT.equals(viewing) && unread(viewing) > 0) {
			markSeen(viewing, true);
		}
		applyParty(state, first);
		if (first) {
			partiesSince = System.currentTimeMillis() / 1000.0;
		}
		if (state.get("me") instanceof JsonObject meJson && meJson.has("first_seen") && !meJson.get("first_seen").isJsonNull()) {
			memberSince = meJson.get("first_seen").getAsDouble();
		}
		version++;
	}

	private static List<Person> people(JsonArray array) {
		List<Person> list = new ArrayList<>();
		if (array == null) {
			return list;
		}
		for (JsonElement element : array) {
			JsonObject json = element.getAsJsonObject();
			double lastSeen = json.has("last_seen") && !json.get("last_seen").isJsonNull() ? json.get("last_seen").getAsDouble() : 0;
			boolean online = json.has("online") && json.get("online").getAsBoolean();
			JsonObject hosting = json.get("hosting") instanceof JsonObject world && world.has("address") ? world : null;
			list.add(new Person(UUID.fromString(json.get("uuid").getAsString()), json.get("name").getAsString(), lastSeen, online, hosting,
				json.get("activity") instanceof JsonObject activity && activity.has("key") ? activity : null));
		}
		return list;
	}

	// ---------------------------------------------------------------- statistics

	/**
	 * Shares this player's statistics page with their friends (or takes it off Orbit Cloud when they turned sharing
	 * off). Done when Orbit Cloud is first reached, every 10 minutes, and when the page's colour changes.
	 */
	public void shareStats() {
		if (!loaded || me == null) {
			return;
		}
		if (!profilePulled) {
			// Orbit Cloud's profile comes first: this computer's settings may be older.
			return;
		}
		lastStats = System.currentTimeMillis();
		OrbitClient orbit = OrbitClient.get();
		JsonObject body = new JsonObject();
		StatsCounts counts = counts();
		body.addProperty("shared", orbit.config().shareStatistics);
		dev.orbit.cosmetic.client.OrbitData.Account account = dev.orbit.cosmetic.client.OrbitData.account(me);
		body.addProperty("outfit_name", account.outfit);
		body.addProperty("cosmetics", counts.cosmetics());
		body.addProperty("emotes", counts.emotes());
		body.addProperty("color", account.statsColor);
		body.addProperty("description", account.description);
		body.addProperty("pronouns", account.pronouns);
		body.add("outfit", Profile.outfitJson());
		// The outfit's files first, so friends can download them.
		Profile.uploadOutfit(() -> orbit.backend().socialCall("PUT", "/stats", body, ok -> {
			if (account.profileChanged) {
				// Orbit Cloud has it now.
				account.profileChanged = false;
				account.save();
			}
		}, error -> OrbitClient.LOGGER.debug("Friends: statistics not shared: {}", error)));
	}

	/**
	 * The profile as Orbit Cloud keeps it (the same on every computer of the account): into this computer's settings.
	 * Without one there yet, this computer's is shared.
	 */
	private void pullProfile() {
		UUID account = me;
		if (account == null) {
			return;
		}
		statsOf(account, page -> {
			if (!account.equals(me)) {
				return;
			}
			var config = OrbitClient.get().config();
			dev.orbit.cosmetic.client.OrbitData.Account cached = dev.orbit.cosmetic.client.OrbitData.account(account);
			// Orbit Cloud's page, unless it was changed here while Orbit Cloud could not be reached (then this is sent).
			if (!cached.profileChanged && page.get("stats") instanceof JsonObject stats && stats.has("description")) {
				cached.description = text(stats, "description");
				cached.pronouns = text(stats, "pronouns");
				cached.outfit = text(stats, "outfit_name");
				config.shareStatistics = !stats.has("shared") || stats.get("shared").getAsBoolean();
				JsonElement pageColor = page.get("color");
				if (pageColor != null && pageColor.isJsonPrimitive()) {
					cached.statsColor = pageColor.getAsInt() & 0xFFFFFF;
				}
				cached.save();
				config.save();
			}
			if (page.get("stats") instanceof JsonObject stats) {
				serverPlayed = stats.has("played_seconds") ? stats.get("played_seconds").getAsLong() : -1;
				serverScreenshots = stats.has("screenshots") ? stats.get("screenshots").getAsLong() : -1;
			}
			profilePulled = true;
			shareStats();
		}, error -> OrbitClient.LOGGER.debug("Friends: profile not loaded: {}", error));
	}

	// ---------------------------------------------------------------- hidden players

	/** Hides (or shows again) a player's cosmetics: kept by Orbit Cloud for the account, a copy here. */
	public void setHidden(UUID player, boolean hidden) {
		dev.orbit.cosmetic.client.OrbitData.Account account = OrbitClient.get().account();
		account.hiddenPlayers.remove(player.toString());
		if (hidden) {
			account.hiddenPlayers.add(player.toString());
		}
		account.hiddenChanged = true;
		account.save();
		pushHidden(account);
	}

	/** On connecting: Orbit Cloud's list, unless it was changed here meanwhile (then this one is sent). */
	private void syncHidden() {
		UUID account = me;
		if (account == null) {
			return;
		}
		dev.orbit.cosmetic.client.OrbitData.Account cached = dev.orbit.cosmetic.client.OrbitData.account(account);
		if (cached.hiddenChanged) {
			pushHidden(cached);
			return;
		}
		OrbitClient.get().backend().socialCall("GET", "/hidden", null, result -> {
			if (cached.hiddenChanged || !(result.get("players") instanceof JsonArray players)) {
				return;
			}
			cached.hiddenPlayers = new ArrayList<>();
			players.forEach(element -> cached.hiddenPlayers.add(element.getAsString()));
			cached.save();
		}, error -> OrbitClient.LOGGER.debug("Friends: hidden players not loaded: {}", error));
	}

	private void pushHidden(dev.orbit.cosmetic.client.OrbitData.Account account) {
		if (!loaded) {
			// Sent when Orbit Cloud is reached.
			return;
		}
		JsonObject body = new JsonObject();
		JsonArray players = new JsonArray();
		account.hiddenPlayers.forEach(players::add);
		body.add("players", players);
		OrbitClient.get().backend().socialCall("PUT", "/hidden", body, ok -> {
			account.hiddenChanged = false;
			account.save();
		}, error -> OrbitClient.LOGGER.debug("Friends: hidden players not saved: {}", error));
	}

	private static String text(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
	}

	/** Time played in a world, counted by the game (sent to Orbit Cloud, which adds it up for the account). */
	public void addPlayed(long seconds) {
		pendingPlayed += seconds;
	}

	/** A screenshot was taken. */
	public void addScreenshot() {
		pendingScreenshots++;
	}

	/** The account's time played: Orbit Cloud's total (with what is not sent yet), or this computer's before that. */
	public long playedSeconds() {
		return serverPlayed >= 0 ? serverPlayed + pendingPlayed : OrbitClient.get().state().playedSeconds();
	}

	/** The account's screenshots taken, like {@link #playedSeconds}; this computer's screenshots before that. */
	public long screenshotsTaken() {
		return serverScreenshots >= 0 ? serverScreenshots + pendingScreenshots : counts().screenshots();
	}

	/**
	 * Sends the time played and screenshots taken since the last report. The first report of a game also offers this
	 * computer's totals, which Orbit Cloud takes only while it has none for the account.
	 */
	private void reportActivity() {
		lastActivity = System.currentTimeMillis();
		long played = Math.min(pendingPlayed, 300);
		int shots = (int) Math.min(pendingScreenshots, 50);
		JsonObject body = new JsonObject();
		body.addProperty("played_seconds", played);
		body.addProperty("screenshots", shots);
		if (!activitySeeded) {
			body.addProperty("seed_played_seconds", OrbitClient.get().state().playedSeconds());
			body.addProperty("seed_screenshots", counts().screenshots());
		}
		UUID account = me;
		OrbitClient.get().backend().socialCall("POST", "/stats/activity", body, totals -> {
			if (!java.util.Objects.equals(account, me)) {
				return;
			}
			activitySeeded = true;
			pendingPlayed -= played;
			pendingScreenshots -= shots;
			serverPlayed = totals.get("played_seconds").getAsLong();
			serverScreenshots = totals.get("screenshots").getAsLong();
		}, error -> OrbitClient.LOGGER.debug("Friends: activity not sent: {}", error));
	}

	/** What is in this player's folders. */
	public record StatsCounts(int screenshots, int cosmetics, int emotes) {
	}

	public static StatsCounts counts() {
		OrbitClient orbit = OrbitClient.get();
		return new StatsCounts(orbit.screenshots().pictures().size(), orbit.library().entries().size(), orbit.emotes().emotes().size());
	}

	/** A friend's statistics page (or one's own) from Orbit Cloud. */
	public void statsOf(UUID player, Consumer<JsonObject> done, Consumer<String> failed) {
		OrbitClient.get().backend().socialCall("GET", "/stats/" + player, null, page -> {
			if (player.equals(me)) {
				applyRestrictions(page);
			}
			done.accept(page);
		}, failed);
	}

	private Set<String> restricted = Set.of();

	/**
	 * What the player's ban does not let them put on their statistics page ("description", "pronouns", "outfit"):
	 * Orbit Cloud wiped it and refuses it until the ban ends.
	 */
	public Set<String> restricted() {
		return restricted;
	}

	/** One's own page says what a ban takes away: this computer forgets it too, so it is not sent again later. */
	private void applyRestrictions(JsonObject page) {
		Set<String> now = new HashSet<>();
		if (page.get("restricted") instanceof JsonArray list) {
			list.forEach(element -> now.add(element.getAsString()));
		}
		var config = me == null ? null : dev.orbit.cosmetic.client.OrbitData.account(me);
		boolean changed = false;
		if (config != null && now.contains("description") && !config.description.isEmpty()) {
			config.description = "";
			changed = true;
		}
		if (config != null && now.contains("pronouns") && !config.pronouns.isEmpty()) {
			config.pronouns = "";
			changed = true;
		}
		if (config != null && now.contains("outfit") && !config.outfit.isEmpty()) {
			config.outfit = "";
			changed = true;
		}
		if (changed) {
			config.save();
		}
		restricted = Set.copyOf(now);
	}

	// ---------------------------------------------------------------- friend requests and blocks

	public void request(String player, Runnable done) {
		JsonObject body = new JsonObject();
		body.addProperty("player", player.trim());
		OrbitClient.get().backend().socialCall("POST", "/requests", body, result -> {
			String outcome = result.get("result").getAsString();
			String name = result.getAsJsonObject("player").get("name").getAsString();
			Notifications.success(Component.translatable("orbit_cosmetic.social.request." + outcome, name), Component.empty());
			refresh();
			done.run();
		}, error -> Notifications.error(Component.translatable("orbit_cosmetic.social.request.failed"), Component.literal(error)));
	}

	public void accept(UUID player) {
		call("POST", "/requests/" + player + "/accept", null);
	}

	/** Declines or cancels a request, or removes a friend. */
	public void remove(UUID player) {
		call("DELETE", "/friends/" + player, null);
	}

	public void block(UUID player) {
		call("PUT", "/blocks/" + player, null);
	}

	public void unblock(UUID player) {
		call("DELETE", "/blocks/" + player, null);
	}

	private void call(String method, String path, @Nullable JsonElement body) {
		OrbitClient.get().backend().socialCall(method, path, body, ok -> refresh(),
			error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error)));
	}

	/**
	 * The Minecraft friend list of this account (Minecraft 26.2 and later), or null where Minecraft has none.
	 * Read from the game's own friend service.
	 */
	public static @Nullable List<UUID> minecraftFriends() {
		try {
			Minecraft minecraft = Minecraft.getInstance();
			java.lang.reflect.Field field = Minecraft.class.getDeclaredField("remoteFriendListUpdateHandler");
			field.setAccessible(true);
			Object handler = field.get(minecraft);
			Object data = handler.getClass().getMethod("getLatestFriendData").invoke(handler);
			List<?> list = (List<?>) data.getClass().getMethod("friends").invoke(data);
			List<UUID> result = new ArrayList<>();
			for (Object friend : list) {
				result.add((UUID) friend.getClass().getMethod("profileId").invoke(friend));
			}
			return result;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** Sends friend requests to the Orbit players among the Minecraft friend list. */
	public void importMinecraftFriends() {
		List<UUID> list = minecraftFriends();
		if (list == null || list.isEmpty()) {
			Notifications.warning(Component.translatable("orbit_cosmetic.social.import.none"), Component.empty());
			return;
		}
		JsonObject body = new JsonObject();
		JsonArray players = new JsonArray();
		list.forEach(uuid -> players.add(uuid.toString()));
		body.add("players", players);
		OrbitClient.get().backend().socialCall("POST", "/import", body, result -> {
			Notifications.success(Component.translatable("orbit_cosmetic.social.import.done", result.get("requested").getAsInt() + result.get("accepted").getAsInt(),
				result.get("not_orbit").getAsInt()), Component.empty());
			refresh();
		}, error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error)));
	}

	// ---------------------------------------------------------------- messages

	private void poll() {
		if (device == null || me == null) {
			return;
		}
		polling = true;
		UUID account = me;
		OrbitClient.get().backend().socialCall("GET", "/messages?device=" + device.id() + "&since=" + since, null, result -> {
			polling = false;
			if (!account.equals(me)) {
				return;
			}
			receive(result.getAsJsonArray("messages"));
		}, error -> polling = false);
	}

	private void receive(JsonArray messages) {
		if (messages == null || messages.isEmpty()) {
			return;
		}
		Set<UUID> changed = new HashSet<>();
		// The first sync of this computer brings the history: no notifications for it.
		boolean history = since == 0;
		Map<UUID, UUID> senders = new HashMap<>();
		Map<UUID, JsonObject> news = new LinkedHashMap<>();
		for (JsonElement element : messages) {
			JsonObject message = element.getAsJsonObject();
			UUID from = UUID.fromString(message.get("from").getAsString());
			UUID to = UUID.fromString(message.get("to").getAsString());
			// A message to a group has the group as recipient; to or from a friend, the friend is the conversation.
			UUID friend = from.equals(me) || !to.equals(me) ? to : from;
			double at = message.get("at").getAsDouble();
			// Sent, edited or deleted since the last look: the next look starts after the latest change.
			since = Math.max(since, message.has("changed") && !message.get("changed").isJsonNull() ? message.get("changed").getAsDouble() : at);
			String id = message.get("id").getAsString();
			List<Entry> chat = chat(friend);
			boolean deleted = message.has("deleted") && !message.get("deleted").isJsonNull();
			boolean edited = message.has("edited") && !message.get("edited").isJsonNull();
			boolean plain = message.has("plain") && !message.get("plain").isJsonNull();
			JsonObject content = deleted ? null : sanitize(plain ? parsePlain(message.get("plain").getAsString()) : decrypt(message));
			Entry entry = new Entry(id, from, at, content, !plain && !deleted, edited && !deleted, deleted);
			int known = indexOf(chat, id);
			if (known >= 0) {
				// An edit or a deletion of a message this computer has.
				Entry old = chat.get(known);
				chat.set(known, deleted ? new Entry(id, from, at, null, old.encrypted(), false, true) : new Entry(id, from, at, content, old.encrypted(), edited, false));
				changed.add(friend);
				continue;
			}
			chat.add(entry);
			chat.sort(Comparator.comparingDouble(Entry::at));
			changed.add(friend);
			boolean seen = message.has("seen") && !message.get("seen").isJsonNull();
			// (A party's invitation has its own notice, with a button to join: see applyParty.)
			// One sent before this game followed the parties has only this one.
			boolean invitation = content != null && content.has("party") && at > partiesSince;
			if (!history && !seen && !deleted && content != null && !invitation && !from.equals(me) && !friend.equals(viewing)) {
				news.put(friend, content);
				senders.put(friend, from);
			}
		}
		// One notification per friend: their latest message.
		news.forEach((friend, content) -> {
			Person person = friend(friend);
			Group group = groups.get(friend);
			UUID sender = senders.get(friend);
			String name = person == null ? "?" : person.name();
			if (group != null && sender != null) {
				// "Sam in Builders"
				String who = group.members().stream().filter(member -> member.uuid().equals(sender)).map(Person::name).findFirst().orElse("?");
				name = Component.translatable("orbit_cosmetic.social.group.from", who, group.title(me)).getString();
			}
			SocialPopups.message(friend, name, content);
		});
		for (UUID friend : changed) {
			saveChat(friend);
		}
		saveMeta();
		if (viewing != null && changed.contains(viewing)) {
			markSeen(viewing, true);
		}
		lastState = 0;
		version++;
	}

	private static final java.util.regex.Pattern HEX32 = java.util.regex.Pattern.compile("[0-9a-f]{32}");
	private static final java.util.regex.Pattern HEX64 = java.util.regex.Pattern.compile("[0-9a-f]{64}");
	private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,16}");

	/**
	 * A friend's message as the game reads it: only the parts it knows (text, picture, cosmetic, invite), each with
	 * the fields it needs and of the right type, so nothing a friend sends can trip the screens up. Null when
	 * nothing usable is left (shown as unreadable).
	 */
	static @Nullable JsonObject sanitize(@Nullable JsonObject content) {
		if (content == null) {
			return null;
		}
		JsonObject clean = new JsonObject();
		String text = string(content, "text", 4000);
		if (text != null) {
			clean.addProperty("text", text);
		}
		if (content.get("image") instanceof JsonObject image) {
			String id = string(image, "id", 32);
			String key = string(image, "key", 200);
			if (id != null && HEX32.matcher(id).matches() && key != null && isBase64(key)) {
				JsonObject picture = new JsonObject();
				picture.addProperty("id", id);
				picture.addProperty("key", key);
				clean.add("image", picture);
			}
		}
		if (content.get("video") instanceof JsonObject video) {
			String id = string(video, "id", 32);
			String key = string(video, "key", 200);
			String name = string(video, "name", 255);
			Long bytes = number(video, "bytes", MAX_VIDEO_BYTES);
			Long millis = number(video, "millis", 24L * 3600 * 1000);
			if (id != null && HEX32.matcher(id).matches() && key != null && isBase64(key) && name != null && bytes != null && millis != null) {
				JsonObject item = new JsonObject();
				item.addProperty("id", id);
				item.addProperty("key", key);
				item.addProperty("name", ScreenshotLibrary.cleanName(name) + ".mp4");
				item.addProperty("bytes", bytes);
				item.addProperty("millis", millis);
				String poster = string(video, "poster", MAX_POSTER_BYTES * 4 / 3 + 8);
				if (poster != null && isBase64(poster)) {
					item.addProperty("poster", poster);
				}
				clean.add("video", item);
				if ((VIDEO_TEXT + name).equals(text)) {
					// What older versions show instead of the video.
					clean.remove("text");
				}
			}
		}
		if (content.get("cosmetic") instanceof JsonObject cosmetic) {
			String name = string(cosmetic, "name", 128);
			String kind = string(cosmetic, "kind", 16);
			String sha = string(cosmetic, "sha256", 64);
			if (name != null && sha != null && HEX64.matcher(sha).matches()) {
				JsonObject item = new JsonObject();
				item.addProperty("name", name);
				item.addProperty("kind", kind != null && List.of("cosmetic", "emote", "bodypart").contains(kind) ? kind : "cosmetic");
				item.addProperty("sha256", sha);
				String settings = string(cosmetic, "settings", 48 * 1024);
				if (settings != null) {
					item.addProperty("settings", settings);
				}
				clean.add("cosmetic", item);
			}
		}
		if (content.get("invite") instanceof JsonObject invite) {
			String address = string(invite, "address", 255);
			if (address != null && !address.isBlank()) {
				JsonObject world = new JsonObject();
				world.addProperty("address", address);
				for (String key : List.of("world", "motd")) {
					String value = string(invite, key, 512);
					if (value != null) {
						world.addProperty(key, value);
					}
				}
				String icon = string(invite, "icon", 64 * 1024);
				if (icon != null && isBase64(icon)) {
					world.addProperty("icon", icon);
				}
				clean.add("invite", world);
			}
		}
		if (content.get("party") instanceof JsonObject party) {
			// An invitation to the conversation's party: who started it.
			String leader = string(party, "leader", 16);
			if (leader != null && NAME.matcher(leader).matches()) {
				JsonObject invitation = new JsonObject();
				invitation.addProperty("leader", leader);
				clean.add("party", invitation);
			}
		}
		return clean.size() == 0 ? null : clean;
	}

	private static @Nullable String string(JsonObject json, String key, int maxLength) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
			&& value.getAsString().length() <= maxLength ? value.getAsString() : null;
	}

	private static boolean isBase64(String text) {
		try {
			Base64.getDecoder().decode(text);
			return !text.isEmpty();
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	private static @Nullable JsonObject parsePlain(String json) {
		try {
			return JsonParser.parseString(json).getAsJsonObject();
		} catch (RuntimeException e) {
			return null;
		}
	}

	// ---------------------------------------------------------------- end-to-end encryption, per conversation

	/** Whether messages to this friend are end-to-end encrypted (off unless the player turned it on). */
	public boolean isEncrypted(UUID friend) {
		// Group chats are never end-to-end encrypted.
		return encryptedChats.contains(friend) && !groups.containsKey(friend);
	}

	public void setEncrypted(UUID friend, boolean encrypted) {
		if (encrypted) {
			encryptedChats.add(friend);
		} else {
			encryptedChats.remove(friend);
		}
		saveMeta();
		version++;
	}

	private @Nullable JsonObject decrypt(JsonObject message) {
		if (device == null || !message.has("key") || message.get("key").isJsonNull()) {
			return null;
		}
		try {
			byte[] key = SocialCrypto.unwrap(message.get("key").getAsString(), device);
			byte[] plain = SocialCrypto.open(Base64.getDecoder().decode(message.get("ciphertext").getAsString()), key);
			return JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (GeneralSecurityException | RuntimeException e) {
			OrbitClient.LOGGER.warn("Friends: could not decrypt message {}", message.get("id"));
			return null;
		}
	}

	/** One line about a message, for notifications and the conversation list. */
	public static String preview(JsonObject content) {
		String text = content.has("text") ? content.get("text").getAsString().strip() : "";
		if (!text.isEmpty()) {
			text = dev.orbit.cosmetic.client.chat.EmojiText.display(text);
			return text.length() > 80 ? text.substring(0, 80) + "…" : text;
		}
		if (content.has("image")) {
			return Component.translatable("orbit_cosmetic.social.preview.image").getString();
		}
		if (content.has("video")) {
			return Component.translatable("orbit_cosmetic.social.preview.video").getString();
		}
		if (content.has("cosmetic")) {
			return Component.translatable("orbit_cosmetic.social.preview.cosmetic", content.getAsJsonObject("cosmetic").get("name").getAsString()).getString();
		}
		if (content.has("invite")) {
			return Component.translatable("orbit_cosmetic.social.preview.invite").getString();
		}
		if (content.has("party")) {
			return Component.translatable("orbit_cosmetic.social.preview.party").getString();
		}
		return "";
	}

	/**
	 * Marks a conversation seen, here and on Orbit Cloud. Orbit Cloud is told when this computer counts unread
	 * messages, or always ({@code always}) when messages came in while the conversation was on screen: this computer
	 * only learns Orbit Cloud's count later, and Orbit Cloud would otherwise count them unread for good.
	 */
	private void markSeen(UUID friend, boolean always) {
		Group group = groups.get(friend);
		if (group != null) {
			if (group.unread() > 0 || always) {
				Map<UUID, Group> updated = new LinkedHashMap<>(groups);
				updated.put(friend, group.withUnread(0));
				groups = updated;
				JsonObject body = new JsonObject();
				// Up to the newest message Orbit Cloud gave (its own clock: this computer's may be behind).
				body.addProperty("until", since + 1);
				OrbitClient.get().backend().socialCall("POST", "/groups/" + friend + "/seen", body, ok -> {
				}, error -> {
				});
				version++;
			}
			return;
		}
		if (unread.getOrDefault(friend, 0) == 0 && !always) {
			return;
		}
		Map<UUID, Integer> counts = new HashMap<>(unread);
		counts.remove(friend);
		unread = counts;
		JsonObject body = new JsonObject();
		body.addProperty("friend", friend.toString());
		body.addProperty("until", since + 1);
		OrbitClient.get().backend().socialCall("POST", "/messages/seen", body, ok -> {
		}, error -> {
		});
		version++;
	}

	/**
	 * Sends a message to friends: {@code content} holds "text" and maybe "image" (filled in here from
	 * {@code image}), "cosmetic" or "invite". Encrypted for every computer of the sender and of each friend.
	 */
	public void send(List<UUID> to, JsonObject content, @Nullable Path image, Runnable done) {
		if (device == null || me == null) {
			Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.translatable("orbit_cosmetic.social.sign_in"));
			return;
		}
		// A ban keeps friends and messages, but limits sharing: no cosmetics (any ban), no pictures (a complete ban).
		var backend = OrbitClient.get().backend();
		boolean hasPicture = image != null || content.has("image") || content.has("video");
		if (content.has("cosmetic") && backend.isBanned() || hasPicture && backend.isFullBan()) {
			Notifications.warning(Component.translatable("orbit_cosmetic.social.banned_sharing"),
				Component.translatable(hasPicture ? "orbit_cosmetic.social.banned_sharing.pictures" : "orbit_cosmetic.social.banned_sharing.cosmetics"));
			return;
		}
		if (image == null) {
			for (UUID friend : to) {
				sendTo(friend, content, null, done);
			}
			return;
		}
		if (ScreenshotLibrary.isVideoName(image.getFileName().toString())) {
			sendVideo(to, content, image, done);
			return;
		}
		Util.ioPool().execute(() -> {
			try {
				byte[] png = Files.readAllBytes(image);
				if (png.length > MAX_IMAGE_BYTES) {
					throw new IOException("The picture is larger than 8 MiB");
				}
				byte[] key = SocialCrypto.randomKey();
				byte[] sealed = SocialCrypto.seal(png, key);
				Minecraft.getInstance().execute(() -> OrbitClient.get().backend().socialUpload(sealed, attachment -> {
					JsonObject picture = new JsonObject();
					picture.addProperty("id", attachment);
					picture.addProperty("key", Base64.getEncoder().encodeToString(key));
					picture.addProperty("name", image.getFileName().toString());
					content.add("image", picture);
					// The picture is kept here as sent, so it shows without downloading it back.
					try {
						Files.createDirectories(folder().resolve("pictures"));
						Files.copy(image, folder().resolve("pictures").resolve(attachment + ".png"), StandardCopyOption.REPLACE_EXISTING);
					} catch (IOException ignored) {
						// it is downloaded when shown
					}
					for (UUID friend : to) {
						sendTo(friend, content, attachment, done);
					}
				}, error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error))));
			} catch (IOException | GeneralSecurityException e) {
				Minecraft.getInstance().execute(() -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(e.getMessage())));
			}
		});
	}

	// ---------------------------------------------------------------- videos

	/** What an Orbit from before videos shows instead of one. */
	private static final String VIDEO_TEXT = "[video] ";
	private static final long MAX_VIDEO_BYTES = dev.orbit.cosmetic.client.gui.VideoFitScreen.MAX_BYTES;

	/** The message as it is sent: a video without words says what it is, for an Orbit that does not know videos. */
	private static JsonObject wire(JsonObject content) {
		if (!(content.get("video") instanceof JsonObject video) || content.has("text")) {
			return content;
		}
		JsonObject copy = content.deepCopy();
		copy.addProperty("text", VIDEO_TEXT + video.get("name").getAsString());
		return copy;
	}

	private void sendVideo(List<UUID> to, JsonObject content, Path file, Runnable done) {
		Notifications.info(Component.translatable("orbit_cosmetic.video.sending"), Component.literal(file.getFileName().toString()));
		Util.ioPool().execute(() -> {
			try {
				long size = Files.size(file);
				if (size > MAX_VIDEO_BYTES) {
					throw new IOException("The video is larger than 20 MB");
				}
				Ffmpeg ffmpeg = VideoTools.required();
				VideoInfo info = ffmpeg.info(file);
				if (info == null) {
					throw new IOException(Component.translatable("orbit_cosmetic.video.unreadable").getString());
				}
				byte[] poster = VideoJobs.poster(ffmpeg, file);
				byte[] key = SocialCrypto.randomKey();
				byte[] sealed = SocialCrypto.seal(Files.readAllBytes(file), key);
				Minecraft.getInstance().execute(() -> OrbitClient.get().backend().socialUploadLarge(sealed, attachment -> {
					JsonObject video = new JsonObject();
					video.addProperty("id", attachment);
					video.addProperty("key", Base64.getEncoder().encodeToString(key));
					video.addProperty("name", file.getFileName().toString());
					video.addProperty("bytes", size);
					video.addProperty("millis", info.millis());
					if (poster.length <= MAX_POSTER_BYTES) {
						video.addProperty("poster", Base64.getEncoder().encodeToString(poster));
					}
					content.add("video", video);
					// Kept here as sent, so it plays without downloading it back.
					try {
						Path kept = videoPath(video);
						Files.createDirectories(kept.getParent());
						Files.copy(file, kept, StandardCopyOption.REPLACE_EXISTING);
					} catch (IOException ignored) {
						// it is downloaded when played
					}
					for (UUID friend : to) {
						sendTo(friend, content, attachment, done);
					}
				}, error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error))));
			} catch (IOException | GeneralSecurityException | RuntimeException e) {
				Minecraft.getInstance().execute(() -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(String.valueOf(e.getMessage()))));
			}
		});
	}

	private static final int MAX_POSTER_BYTES = 20 * 1024;

	private Path videoPath(JsonObject video) {
		return folder().resolve("videos").resolve(video.get("id").getAsString() + ".mp4");
	}

	/** A message's video on this computer, or null when it has not been downloaded. */
	@Nullable Path videoFile(JsonObject video) {
		Path file = videoPath(video);
		return Files.isRegularFile(file) ? file : null;
	}

	/** Downloads and decrypts a message's video. */
	void downloadVideo(JsonObject video, Consumer<Path> done, Runnable failed) {
		byte[] key;
		try {
			key = Base64.getDecoder().decode(video.get("key").getAsString());
		} catch (RuntimeException e) {
			failed.run();
			return;
		}
		Path file = videoPath(video);
		OrbitClient.get().backend().socialDownloadLarge(video.get("id").getAsString(), sealed -> Util.ioPool().execute(() -> {
			try {
				byte[] mp4 = SocialCrypto.open(sealed, key);
				// Only an MP4 is ever given to ffmpeg (a playlist could name other files).
				if (!VideoJobs.isMp4(mp4)) {
					throw new IOException("not an MP4");
				}
				Files.createDirectories(file.getParent());
				Path part = file.resolveSibling(file.getFileName() + ".part");
				Files.write(part, mp4);
				Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
				Minecraft.getInstance().execute(() -> done.accept(file));
			} catch (IOException | GeneralSecurityException | RuntimeException e) {
				OrbitClient.LOGGER.warn("Friends: could not open video: {}", e.toString());
				Minecraft.getInstance().execute(failed);
			}
		}), error -> failed.run());
	}

	/** A picture a friend sent with a message, as a small PNG whatever it was. */
	static byte[] smallPicture(byte[] bytes) throws IOException {
		try (var in = javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
			var readers = javax.imageio.ImageIO.getImageReaders(in);
			if (!readers.hasNext()) {
				throw new IOException("not a picture");
			}
			var reader = readers.next();
			try {
				reader.setInput(in);
				// Its size is looked at first: a tiny file can claim to be enormous.
				if (reader.getWidth(0) > 512 || reader.getHeight(0) > 512) {
					throw new IOException("too large");
				}
				java.awt.image.BufferedImage read = reader.read(0);
				java.awt.image.BufferedImage argb = new java.awt.image.BufferedImage(read.getWidth(), read.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
				argb.createGraphics().drawImage(read, 0, 0, null);
				java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
				javax.imageio.ImageIO.write(argb, "png", out);
				return out.toByteArray();
			} finally {
				reader.dispose();
			}
		}
	}

	private static @Nullable Long number(JsonObject json, String key, long max) {
		JsonElement value = json.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			return null;
		}
		long number = value.getAsLong();
		return number >= 0 && number <= max ? number : null;
	}

	private void sendTo(UUID friend, JsonObject content, @Nullable String attachment, Runnable done) {
		UUID account = me;
		boolean encrypted = isEncrypted(friend);
		envelope(friend, wire(content), attachment, encrypted, body -> OrbitClient.get().backend().socialCall("POST", "/messages", body,
			sent -> added(friend, account, sent, content, encrypted, done),
			error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error))));
	}

	/**
	 * The request body of a message: as it is (over HTTPS, readable on any computer of the two players), or end-to-end
	 * encrypted with a key for every computer of both players. {@code ready} gets it (on the main thread).
	 */
	private void envelope(UUID friend, JsonObject content, @Nullable String attachment, boolean encrypted, Consumer<JsonObject> ready) {
		UUID account = me;
		if (!encrypted) {
			JsonObject body = new JsonObject();
			body.addProperty("to", friend.toString());
			body.addProperty("plain", true);
			body.addProperty("ciphertext", Base64.getEncoder().encodeToString(GSON.toJson(content).getBytes(StandardCharsets.UTF_8)));
			if (attachment != null) {
				body.addProperty("attachment", attachment);
			}
			ready.accept(body);
			return;
		}
		// Every computer of both players gets the message key.
		OrbitClient.get().backend().socialCall("GET", "/devices/" + friend, null, theirs -> OrbitClient.get().backend().socialCall("GET", "/devices/" + account, null, mine -> {
			try {
				byte[] key = SocialCrypto.randomKey();
				JsonObject keys = new JsonObject();
				for (JsonArray devices : List.of(theirs.getAsJsonArray("devices"), mine.getAsJsonArray("devices"))) {
					for (JsonElement element : devices) {
						JsonObject deviceJson = element.getAsJsonObject();
						PublicKey publicKey = SocialCrypto.publicKey(deviceJson.get("public_key").getAsString());
						keys.addProperty(deviceJson.get("id").getAsString(), SocialCrypto.wrap(key, publicKey));
					}
				}
				if (theirs.getAsJsonArray("devices").isEmpty()) {
					Notifications.warning(Component.translatable("orbit_cosmetic.social.no_devices"), Component.empty());
					return;
				}
				JsonObject body = new JsonObject();
				body.addProperty("to", friend.toString());
				body.addProperty("ciphertext", Base64.getEncoder().encodeToString(SocialCrypto.seal(GSON.toJson(content).getBytes(StandardCharsets.UTF_8), key)));
				body.add("keys", keys);
				if (attachment != null) {
					body.addProperty("attachment", attachment);
				}
				ready.accept(body);
			} catch (GeneralSecurityException | RuntimeException e) {
				Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(e.getMessage()));
			}
		}, error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error))),
			error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error)));
	}

	/** A message sent: into the conversation. */
	private void added(UUID friend, UUID account, JsonObject sent, JsonObject content, boolean encrypted, Runnable done) {
		List<Entry> chat = chat(friend);
		chat.add(new Entry(sent.get("id").getAsString(), account, sent.get("at").getAsDouble(), content.deepCopy(), encrypted));
		saveChat(friend);
		version++;
		done.run();
	}

	// ---------------------------------------------------------------- editing and deleting

	private static int indexOf(List<Entry> chat, String id) {
		for (int i = 0; i < chat.size(); i++) {
			if (chat.get(i).id().equals(id)) {
				return i;
			}
		}
		return -1;
	}

	/** Replaces this computer's copy of a message (after Orbit Cloud took the change). */
	private void replace(UUID friend, Entry entry) {
		List<Entry> chat = chat(friend);
		int index = indexOf(chat, entry.id());
		if (index >= 0) {
			chat.set(index, entry);
			saveChat(friend);
			version++;
		}
	}

	/**
	 * Changes the text of one of the player's own messages. Orbit Cloud keeps the new content in place of the old (as
	 * encrypted as the message was), so every computer of both players shows it edited, also one added later.
	 */
	public void edit(UUID friend, String id, String text) {
		List<Entry> chat = chat(friend);
		int index = indexOf(chat, id);
		if (index < 0 || chat.get(index).content() == null || chat.get(index).deleted()) {
			return;
		}
		Entry old = chat.get(index);
		JsonObject content = old.content().deepCopy();
		content.addProperty("text", text);
		envelope(friend, content, null, old.encrypted(), body -> OrbitClient.get().backend().socialCall("PUT", "/messages/" + id, body,
			ok -> replace(friend, new Entry(id, old.from(), old.at(), content, old.encrypted(), true, false)),
			error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error))));
	}

	/**
	 * Deletes one of the player's own messages: Orbit Cloud forgets its content and keeps it as deleted, so every
	 * computer of both players shows it deleted.
	 */
	public void delete(UUID friend, Entry entry) {
		OrbitClient.get().backend().socialCall("DELETE", "/messages/" + entry.id(), null,
			ok -> replace(friend, new Entry(entry.id(), entry.from(), entry.at(), null, entry.encrypted(), false, true)),
			error -> Notifications.error(Component.translatable("orbit_cosmetic.social.failed"), Component.literal(error)));
	}

	/**
	 * A picture of a message, decrypted on this computer (downloaded the first time). {@code done} gets its file;
	 * {@code failed} runs if it cannot be had now.
	 */
	public void picture(JsonObject image, Consumer<Path> done, Runnable failed) {
		JsonElement idValue = image.get("id");
		String id = idValue != null && idValue.isJsonPrimitive() ? idValue.getAsString() : "";
		if (!id.matches("[0-9a-f]{32}")) {
			return;
		}
		if (image.has("broadcast")) {
			// A picture of Orbit's message to every player: not encrypted.
			Path file = folder().resolve("pictures").resolve("orbit-" + id + ".png");
			if (Files.isRegularFile(file)) {
				done.accept(file);
				return;
			}
			OrbitClient.get().backend().socialDownloadPath("/v1/social/broadcasts/" + id + "/picture", png -> Util.ioPool().execute(() -> {
				try {
					Files.createDirectories(file.getParent());
					Files.write(file, png);
					Minecraft.getInstance().execute(() -> done.accept(file));
				} catch (IOException e) {
					Minecraft.getInstance().execute(failed);
				}
			}), error -> failed.run());
			return;
		}
		Path file = folder().resolve("pictures").resolve(id + ".png");
		if (Files.isRegularFile(file)) {
			done.accept(file);
			return;
		}
		byte[] key;
		try {
			key = Base64.getDecoder().decode(image.get("key").getAsString());
		} catch (RuntimeException e) {
			failed.run();
			return;
		}
		OrbitClient.get().backend().socialDownload(id, sealed -> Util.ioPool().execute(() -> {
			try {
				byte[] png = SocialCrypto.open(sealed, key);
				Files.createDirectories(file.getParent());
				Files.write(file, png);
				Minecraft.getInstance().execute(() -> done.accept(file));
			} catch (IOException | GeneralSecurityException | RuntimeException e) {
				OrbitClient.LOGGER.warn("Friends: could not open picture {}", id);
				Minecraft.getInstance().execute(failed);
			}
		}), error -> failed.run());
	}

	// ---------------------------------------------------------------- local history

	private List<Entry> loadChat(UUID friend) {
		List<Entry> chat = new ArrayList<>();
		if (me == null) {
			return chat;
		}
		JsonObject json = readJson(folder().resolve("chats").resolve(friend + ".json"));
		if (json != null && json.get("messages") instanceof JsonArray array) {
			for (JsonElement element : array) {
				JsonObject entry = element.getAsJsonObject();
				JsonObject content = entry.get("content") instanceof JsonObject object ? object : null;
				boolean encrypted = !entry.has("encrypted") || entry.get("encrypted").getAsBoolean();
				chat.add(new Entry(entry.get("id").getAsString(), UUID.fromString(entry.get("from").getAsString()), entry.get("at").getAsDouble(), content, encrypted,
					entry.has("edited") && entry.get("edited").getAsBoolean(), entry.has("deleted") && entry.get("deleted").getAsBoolean()));
			}
		}
		return chat;
	}

	private void saveChat(UUID friend) {
		JsonArray array = new JsonArray();
		for (Entry entry : chat(friend)) {
			JsonObject json = new JsonObject();
			json.addProperty("id", entry.id());
			json.addProperty("from", entry.from().toString());
			json.addProperty("at", entry.at());
			json.addProperty("encrypted", entry.encrypted());
			json.addProperty("edited", entry.edited());
			json.addProperty("deleted", entry.deleted());
			if (entry.content() != null) {
				json.add("content", entry.content());
			}
			array.add(json);
		}
		JsonObject root = new JsonObject();
		root.add("messages", array);
		writeJson(folder().resolve("chats").resolve(friend + ".json"), root);
	}

	/**
	 * Orbit's messages seen in another game on this computer (every instance shares the folder): without this, a game
	 * still running would write its older list back and they would be unread again.
	 */
	private boolean mergeSeenBroadcasts() {
		JsonObject meta = readJson(folder().resolve("meta.json"));
		boolean added = false;
		if (meta != null && meta.get("broadcasts_seen") instanceof JsonArray seen) {
			for (JsonElement id : seen) {
				added |= seenBroadcasts.add(id.getAsString());
			}
		}
		return added;
	}

	private void saveMeta() {
		mergeSeenBroadcasts();
		JsonObject meta = new JsonObject();
		meta.addProperty("since", since);
		JsonArray encrypted = new JsonArray();
		encryptedChats.forEach(friend -> encrypted.add(friend.toString()));
		meta.add("encrypted", encrypted);
		JsonArray seen = new JsonArray();
		seenBroadcasts.forEach(seen::add);
		meta.add("broadcasts_seen", seen);
		writeJson(folder().resolve("meta.json"), meta);
	}

	private static @Nullable JsonObject readJson(Path file) {
		try {
			return Files.isRegularFile(file) ? JsonParser.parseString(Files.readString(file)).getAsJsonObject() : null;
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	private static void writeJson(Path file, JsonObject json) {
		try {
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temp, GSON.toJson(json));
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Friends: could not save {}", file, e);
		}
	}

	// ---------------------------------------------------------------- faces

	/**
	 * The skin of a player on this server as the tab list has it (a server may give players other skins, or other IDs
	 * than their account's, which Mojang does not know). Null when they are not here, or have the default skin.
	 */
	private static @Nullable OrbitSkin skinHere(UUID player) {
		Minecraft minecraft = Minecraft.getInstance();
		PlayerInfo info = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(player);
		if (info == null) {
			return null;
		}
		//? if >=1.20.2 {
		OrbitSkin skin = OrbitSkin.of(info.getSkin());
		//?} else {
		/*OrbitSkin skin = OrbitSkin.of(info.getSkinLocation(), "slim".equals(info.getModelName()), info.getCapeLocation(), info.getElytraLocation());
		*///?}
		return skin.texture().equals(OrbitSkin.fallback(player).texture()) ? null : skin;
	}

	/**
	 * A player's skin, for their face in lists (the default skin until it is loaded). One's own is the skin worn in
	 * Orbit. Mojang's profile service refuses requests that come too fast: a lookup that failed, or whose skin did
	 * not load, is tried again a little later.
	 */
	public OrbitSkin skin(UUID player, String name) {
		Minecraft minecraft = Minecraft.getInstance();
		if (player.equals(minecraft.getUser().getProfileId())) {
			return OrbitClient.get().menuSkin();
		}
		OrbitSkin here = skinHere(player);
		if (here != null) {
			return here;
		}
		long now = System.currentTimeMillis();
		Supplier<OrbitSkin> known = skins.get(player);
		if (known != null) {
			OrbitSkin skin = known.get();
			if (!skin.equals(OrbitSkin.fallback(player)) || now < skinRetryAt.getOrDefault(player, Long.MAX_VALUE)) {
				return skin;
			}
			// Still the default skin a while after the profile arrived: the skin's download may have failed.
			skins.remove(player);
		}
		if (!skinsRequested.contains(player) && now >= skinRetryAt.getOrDefault(player, 0L)) {
			skinsRequested.add(player);
			Util.backgroundExecutor().execute(() -> {
				GameProfile profile = null;
				try {
					//? if >=1.20.2 {
					var result = minecraft.services().sessionService().fetchProfile(player, false);
					profile = result == null ? null : result.profile();
					//?} else {
					/*// Before 1.20.2 the profile is filled in from its id.
					profile = minecraft.services().sessionService().fillProfileProperties(new GameProfile(player, null), false);
					if (profile.getProperties().isEmpty()) {
						profile = null;
					}
					*///?}
				} catch (RuntimeException e) {
					OrbitClient.LOGGER.debug("Friends: no profile for {} yet", name);
				}
				GameProfile found = profile;
				minecraft.execute(() -> {
					skinsRequested.remove(player);
					int attempt = skinAttempts.merge(player, 1, Integer::sum);
					// 15 s, 30 s, 1 min… up to 10 minutes between attempts.
					long wait = Math.min(600_000L, 15_000L << Math.min(attempt - 1, 6));
					if (found == null) {
						skinRetryAt.put(player, System.currentTimeMillis() + wait);
						return;
					}
					skins.put(player, OrbitSkin.lookup(found));
					//? if >=1.21.9 {
					boolean textured = !found.properties().get("textures").isEmpty();
					//?} else {
					/*boolean textured = !found.getProperties().get("textures").isEmpty();
					*///?}
					// A player without a skin of their own keeps the default one.
					skinRetryAt.put(player, textured ? System.currentTimeMillis() + Math.max(20_000L, wait) : Long.MAX_VALUE);
				});
			});
		}
		return known != null ? known.get() : OrbitSkin.fallback(player);
	}

	/** Every conversation partner seen, by name (for screens). */
	public Map<UUID, String> names() {
		Map<UUID, String> names = new LinkedHashMap<>();
		for (List<Person> list : List.of(friends, incoming, outgoing, blocked)) {
			list.forEach(person -> names.put(person.uuid(), person.name()));
		}
		return names;
	}
}
