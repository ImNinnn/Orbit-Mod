package dev.orbit.cosmetic.common.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who is in the player's Discord call and who is talking, as the Discord client on this computer says once the player
 * allowed it (Discord asks them itself). Only listens. The official client does this; modified clients that stand in
 * for its socket (Vesktop's arRPC) do not.
 */
public final class DiscordCall {
	public enum State {
		/** Not asked for. */
		OFF,
		/** No Discord client is running here. */
		NO_CLIENT,
		/** The client that runs does not share calls. */
		UNSUPPORTED,
		/** Discord is asking the player. */
		ASKING,
		/** The player (or Discord) said no. */
		DENIED,
		/** Discord does not let Orbit ask this account (it is not among the application's testers). */
		NOT_TESTER,
		/** The permission could not be completed (Orbit Cloud, or the connection). */
		FAILED,
		CONNECTED
	}

	/** Someone in the call. */
	public record Member(String id, String name, @Nullable String avatar, boolean muted, boolean deafened, boolean talking) {
	}

	/** Discord's permission for Orbit, kept between games. */
	public record Token(String access, String refresh, long expiresAt) {
	}

	/** What needs the rest of Orbit. Called on this class's thread; may block. */
	public interface Host {
		/** The application asked with. */
		String application();

		/** The application has no secret: the permission is asked for with a one-time proof. */
		boolean publicClient();

		@Nullable Token token();

		void save(@Nullable Token token);

		/** The token for a code Discord gave (with its proof, if there was one), or a new one for a refresh token. */
		Token exchange(@Nullable String code, @Nullable String refresh, @Nullable String verifier) throws IOException;

		long now();
	}

	private static final String[] CALL_EVENTS = {"VOICE_STATE_CREATE", "VOICE_STATE_UPDATE", "VOICE_STATE_DELETE", "SPEAKING_START", "SPEAKING_STOP"};
	private static final long RETRY_MS = 15_000;
	private static final long POLL_MS = 3_000;
	/**
	 * What is asked for, the least first: Discord refuses (before asking the player) what the application may not have.
	 * "rpc" is for the application's testers only.
	 */
	private static final String[][] SCOPES = {{"rpc.voice.read"}, {"rpc"}, {"rpc", "rpc.voice.read"}};

	private final Host host;
	private volatile boolean wanted;
	private volatile State state = State.OFF;
	private volatile String detail = "";
	private volatile List<Member> members = List.of();
	private volatile boolean inCall;
	private @Nullable Thread thread;
	private volatile @Nullable DiscordPipe pipe;

	// The call, on the reading thread.
	private final Map<String, JsonObject> people = new LinkedHashMap<>();
	private final Set<String> talking = new LinkedHashSet<>();
	private @Nullable String channel;

	public DiscordCall(Host host) {
		this.host = host;
	}

	public State state() {
		return state;
	}

	/** Why it failed, as Discord or Orbit Cloud said. */
	public String detail() {
		return detail;
	}

	public boolean inCall() {
		return inCall;
	}

	/** Who is in the call now. */
	public List<Member> members() {
		return members;
	}

	/** Connects (and keeps trying), or lets go. Any thread. */
	public synchronized void want(boolean value) {
		if (value == wanted) {
			return;
		}
		wanted = value;
		if (value) {
			thread = new Thread(this::run, "Orbit Discord call");
			thread.setDaemon(true);
			thread.start();
		} else {
			DiscordPipe open = pipe;
			if (open != null) {
				close(open);
			}
			if (thread != null) {
				thread.interrupt();
			}
			state = State.OFF;
			forget();
		}
	}

	private static void close(DiscordPipe pipe) {
		try {
			pipe.close();
		} catch (IOException e) {
			// gone already
		}
	}

	private void forget() {
		members = List.of();
		inCall = false;
	}

	private boolean current() {
		return wanted && Thread.currentThread() == thread;
	}

	private void run() {
		while (current()) {
			attempt();
			if (!current()) {
				return;
			}
			forget();
			if (state == State.DENIED || state == State.FAILED || state == State.NOT_TESTER) {
				// Asked again only when the player says so.
				return;
			}
			try {
				Thread.sleep(RETRY_MS);
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	/** The player wants it again after it was denied or failed. */
	public synchronized void again() {
		if (wanted && (thread == null || !thread.isAlive())) {
			wanted = false;
			want(true);
		}
	}

	private void attempt() {
		boolean unsupported = false;
		for (String place : DiscordPipe.places()) {
			DiscordPipe open = DiscordPipe.open(place);
			if (open == null) {
				continue;
			}
			pipe = open;
			try {
				DiscordPipe.Message ready = open.handshake(host.application());
				if (ready.op() != DiscordPipe.FRAME || standIn(ready.json())) {
					unsupported = true;
					continue;
				}
				permission(open);
				listen(open);
				return;
			} catch (Denied e) {
				say(State.DENIED, e.getMessage());
				return;
			} catch (NotTester e) {
				say(State.NOT_TESTER, e.getMessage());
				return;
			} catch (Failed e) {
				say(State.FAILED, e.getMessage());
				return;
			} catch (IOException | RuntimeException e) {
				if (!current()) {
					return;
				}
				if (state == State.CONNECTED || state == State.ASKING) {
					// It was this one; it closed.
					say(State.NO_CLIENT, "");
					return;
				}
			} finally {
				pipe = null;
				close(open);
			}
		}
		say(unsupported ? State.UNSUPPORTED : State.NO_CLIENT, "");
	}

	private void say(State now, String why) {
		if (current()) {
			detail = why == null ? "" : why;
			state = now;
		}
	}

	/** Vesktop and others have a stand-in (arRPC) that only takes the status shown on a profile. */
	static boolean standIn(JsonObject ready) {
		return ready.get("data") instanceof JsonObject data && data.get("user") instanceof JsonObject user
			&& ("arrpc".equals(text(user, "username")) || "1045800378228281345".equals(text(user, "id")));
	}

	private static final class Denied extends IOException {
		Denied(String message) {
			super(message);
		}
	}

	private static final class NotTester extends IOException {
		NotTester(String message) {
			super(message);
		}
	}

	private static final class Failed extends IOException {
		Failed(String message) {
			super(message);
		}
	}

	// ---------------------------------------------------------------- permission

	private void permission(DiscordPipe open) throws IOException {
		Token token = host.token();
		if (token != null && token.expiresAt() - host.now() < 60_000) {
			try {
				token = host.exchange(null, token.refresh(), null);
				host.save(token);
			} catch (IOException e) {
				token = null;
			}
		}
		if (token != null && authenticate(open, token)) {
			return;
		}
		say(State.ASKING, "");
		JsonObject answer = null;
		String verifier = host.publicClient() ? DiscordApp.verifier() : null;
		for (String[] asked : SCOPES) {
			JsonObject args = new JsonObject();
			args.addProperty("client_id", host.application());
			if (verifier != null) {
				args.addProperty("code_challenge", DiscordApp.challenge(verifier));
				args.addProperty("code_challenge_method", "S256");
			}
			JsonArray scopes = new JsonArray();
			for (String scope : asked) {
				scopes.add(scope);
			}
			args.add("scopes", scopes);
			answer = ask(open, "AUTHORIZE", args);
			if (!refusesScope(answer)) {
				break;
			}
		}
		if (refusesScope(answer)) {
			throw new NotTester(message(answer));
		}
		if (failed(answer)) {
			throw new Denied(message(answer));
		}
		try {
			token = host.exchange(text(answer.getAsJsonObject("data"), "code"), null, verifier);
		} catch (IOException e) {
			throw new Failed(e.getMessage());
		}
		host.save(token);
		if (!authenticate(open, token)) {
			throw new Failed("Discord did not take its own permission");
		}
	}

	private boolean authenticate(DiscordPipe open, Token token) throws IOException {
		JsonObject args = new JsonObject();
		args.addProperty("access_token", token.access());
		if (failed(ask(open, "AUTHENTICATE", args))) {
			host.save(null);
			return false;
		}
		return true;
	}

	/** Not this player's no: Discord does not let the application ask. */
	static boolean refusesScope(JsonObject answer) {
		return failed(answer) && message(answer).contains("invalid_scope");
	}

	private static boolean failed(JsonObject answer) {
		return "ERROR".equals(text(answer, "evt"));
	}

	private static String message(JsonObject answer) {
		return answer.get("data") instanceof JsonObject data ? text(data, "message") : "";
	}

	private static String send(DiscordPipe open, String command, @Nullable String event, JsonObject args) throws IOException {
		JsonObject json = new JsonObject();
		String nonce = UUID.randomUUID().toString();
		json.addProperty("cmd", command);
		json.add("args", args);
		if (event != null) {
			json.addProperty("evt", event);
		}
		json.addProperty("nonce", nonce);
		open.write(DiscordPipe.FRAME, json);
		return nonce;
	}

	/** Sends a command and waits for its answer. */
	private JsonObject ask(DiscordPipe open, String command, JsonObject args) throws IOException {
		String nonce = send(open, command, null, args);
		while (true) {
			JsonObject json = next(open);
			if (nonce.equals(text(json, "nonce"))) {
				return json;
			}
		}
	}

	private static JsonObject next(DiscordPipe open) throws IOException {
		while (true) {
			DiscordPipe.Message message = open.read();
			if (message.op() == DiscordPipe.PING) {
				open.write(DiscordPipe.PONG, message.json());
			} else if (message.op() == DiscordPipe.CLOSE) {
				throw new IOException(text(message.json(), "message"));
			} else {
				return message.json();
			}
		}
	}

	// ---------------------------------------------------------------- the call

	private void listen(DiscordPipe open) throws IOException {
		people.clear();
		talking.clear();
		channel = null;
		say(State.CONNECTED, "");
		send(open, "SUBSCRIBE", "VOICE_CHANNEL_SELECT", new JsonObject());
		send(open, "GET_SELECTED_VOICE_CHANNEL", null, new JsonObject());
		// Only the "rpc" permission hears of changing channels: the channel is also asked for now and then.
		Thread poll = new Thread(() -> poll(open), "Orbit Discord call");
		poll.setDaemon(true);
		poll.start();
		while (current()) {
			JsonObject json = next(open);
			for (Object[] command : handle(json)) {
				send(open, (String) command[0], (String) command[1], (JsonObject) command[2]);
			}
		}
	}

	private void poll(DiscordPipe open) {
		try {
			while (wanted && pipe == open) {
				Thread.sleep(POLL_MS);
				if (wanted && pipe == open) {
					send(open, "GET_SELECTED_VOICE_CHANNEL", null, new JsonObject());
				}
			}
		} catch (IOException e) {
			// the reading thread notices
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** What Discord said, and what to send after it (command, event, arguments). */
	List<Object[]> handle(JsonObject json) {
		List<Object[]> out = new ArrayList<>();
		JsonObject data = json.get("data") instanceof JsonObject object ? object : null;
		String event = text(json, "evt");
		if (event.equals("ERROR")) {
			return out;
		}
		if (text(json, "cmd").equals("GET_SELECTED_VOICE_CHANNEL")) {
			enter(data, out);
		} else if (event.equals("VOICE_CHANNEL_SELECT") && text(json, "cmd").equals("DISPATCH")) {
			String now = data == null ? "" : text(data, "channel_id");
			if (now.isEmpty()) {
				enter(null, out);
			} else if (!now.equals(channel)) {
				out.add(new Object[] {"GET_SELECTED_VOICE_CHANNEL", null, new JsonObject()});
			}
		} else if (data != null && text(json, "cmd").equals("DISPATCH")) {
			switch (event) {
				case "VOICE_STATE_CREATE", "VOICE_STATE_UPDATE" -> person(data);
				case "VOICE_STATE_DELETE" -> {
					if (data.get("user") instanceof JsonObject user) {
						people.remove(text(user, "id"));
						talking.remove(text(user, "id"));
					}
				}
				case "SPEAKING_START" -> talking.add(text(data, "user_id"));
				case "SPEAKING_STOP" -> talking.remove(text(data, "user_id"));
				default -> {
					return out;
				}
			}
			publish();
		}
		return out;
	}

	/** The call the player is in now (null: none). */
	private void enter(@Nullable JsonObject data, List<Object[]> out) {
		String now = data == null ? null : text(data, "id");
		if (channel != null && !channel.equals(now)) {
			for (String event : CALL_EVENTS) {
				out.add(new Object[] {"UNSUBSCRIBE", event, channelArgs(channel)});
			}
		}
		if (now != null && !now.equals(channel)) {
			for (String event : CALL_EVENTS) {
				out.add(new Object[] {"SUBSCRIBE", event, channelArgs(now)});
			}
		}
		if (now == null || !now.equals(channel)) {
			talking.clear();
		}
		channel = now;
		people.clear();
		if (data != null && data.get("voice_states") instanceof JsonArray states) {
			for (JsonElement each : states) {
				if (each instanceof JsonObject person) {
					person(person);
				}
			}
		}
		talking.retainAll(people.keySet());
		publish();
	}

	private static JsonObject channelArgs(String channel) {
		JsonObject args = new JsonObject();
		args.addProperty("channel_id", channel);
		return args;
	}

	private void person(JsonObject state) {
		if (state.get("user") instanceof JsonObject user && !text(user, "id").isEmpty()) {
			people.put(text(user, "id"), state);
		}
	}

	private void publish() {
		List<Member> now = new ArrayList<>();
		for (Map.Entry<String, JsonObject> entry : people.entrySet()) {
			JsonObject user = entry.getValue().getAsJsonObject("user");
			JsonObject voice = entry.getValue().get("voice_state") instanceof JsonObject object ? object : new JsonObject();
			String name = text(entry.getValue(), "nick");
			name = !name.isEmpty() ? name : !text(user, "global_name").isEmpty() ? text(user, "global_name") : text(user, "username");
			String avatar = text(user, "avatar");
			now.add(new Member(entry.getKey(), name, avatar.matches("[A-Za-z0-9_]{1,64}") ? avatar : null, flag(voice, "mute") || flag(voice, "self_mute"),
				flag(voice, "deaf") || flag(voice, "self_deaf"), talking.contains(entry.getKey())));
		}
		members = List.copyOf(now);
		inCall = channel != null;
	}

	private static boolean flag(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() && value.getAsBoolean();
	}

	private static String text(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
	}
}
