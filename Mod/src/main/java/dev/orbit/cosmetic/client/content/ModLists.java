package dev.orbit.cosmetic.client.content;

import com.google.gson.JsonObject;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.content.ContentKind;
import dev.orbit.cosmetic.common.content.LoadedMod;
import dev.orbit.cosmetic.common.content.ModList;
import org.jspecify.annotations.Nullable;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The mod lists players share: this game's own (the mods loaded from the mods folder, with what the Content menu
 * found of each, without the ones hidden), sent to Orbit Cloud once Social is ready and again when it changes, and
 * other players' lists (friends, party members, the host of a world being joined).
 */
public final class ModLists {
	/** Another player's list, with who they are. */
	public record Player(UUID uuid, String name, ModList list) {
	}

	private static boolean sent;

	private ModLists() {
	}

	/** Every tick: sends the list once Orbit Cloud's Social part is ready. */
	public static void tick() {
		if (!sent && OrbitClient.get().social().isLoaded() && OrbitClient.get().config().cloudAllowed()) {
			sent = true;
			share();
		}
	}

	/** Sends this game's list, after finding out what the mods are; when sharing is off, removes it and looks nothing up. */
	public static void share() {
		OrbitClient orbit = OrbitClient.get();
		if (!orbit.config().cloudAllowed()) {
			// Done once Orbit Cloud is back (see tick).
			sent = false;
			return;
		}
		if (!orbit.config().shareModList) {
			orbit.backend().socialCall("DELETE", "/mods", null, ok -> {
			}, error -> OrbitClient.LOGGER.debug("Mod list: {}", error));
			return;
		}
		ContentManager.get().refresh(ContentKind.MOD, () -> {
			if (!orbit.config().shareModList) {
				// Turned off meanwhile (which removed it).
				return;
			}
			ModList own = own();
			orbit.backend().socialCall("PUT", "/mods", own.toJson(), ok -> OrbitClient.LOGGER.info("Mod list shared: {} mods", own.mods().size()),
				error -> OrbitClient.LOGGER.debug("Mod list: {}", error));
		});
	}

	/** This game's list, as others see it (hidden mods left out). */
	public static ModList own() {
		return list(false);
	}

	/** This game's list with the hidden mods too, to compare with others. */
	public static ModList ownForComparing() {
		return list(true);
	}

	private static ModList list(boolean withHidden) {
		Map<String, ContentManager.Installed> byFile = new HashMap<>();
		for (ContentManager.Installed installed : ContentManager.get().list(ContentKind.MOD)) {
			byFile.put(installed.item().path().getFileName().toString(), installed);
		}
		List<ModList.Mod> mods = new ArrayList<>();
		for (LoadedMod mod : OrbitPlatform.loadedMods()) {
			ContentManager.Installed installed = byFile.get(mod.file().getFileName().toString());
			if (installed != null && installed.entry().hidden && !withHidden) {
				continue;
			}
			boolean known = installed != null && installed.entry().known();
			mods.add(new ModList.Mod(mod.id(), mod.name(), mod.version(), known ? installed.entry().source : null, known ? installed.entry().projectId : null,
				installed != null ? installed.entry().iconUrl : null));
		}
		return new ModList(OrbitPlatform.minecraftVersion(), OrbitPlatform.loaderName(), mods);
	}

	/** A friend's or party member's list; {@code done} gets null when they do not share one. */
	public static void of(UUID player, Consumer<@Nullable Player> done, Consumer<String> failed) {
		OrbitClient.get().backend().socialCall("GET", "/mods/" + player, null, json -> done.accept(player(json)), failed);
	}

	/**
	 * The list of the Orbit player hosting the world at an address; {@code done} gets null when nobody shares a world
	 * there, or its host shares no list.
	 */
	public static void hosted(String address, Consumer<@Nullable Player> done, Consumer<String> failed) {
		OrbitClient.get().backend().socialCall("GET", "/mods/hosted?address=" + URLEncoder.encode(address, StandardCharsets.UTF_8), null,
			json -> done.accept(player(json)), error -> done.accept(null));
	}

	private static @Nullable Player player(JsonObject json) {
		ModList list = ModList.fromJson(json.get("list"));
		if (list == null || !json.has("uuid")) {
			return null;
		}
		return new Player(UUID.fromString(json.get("uuid").getAsString()), json.has("name") ? json.get("name").getAsString() : "?", list);
	}
}
