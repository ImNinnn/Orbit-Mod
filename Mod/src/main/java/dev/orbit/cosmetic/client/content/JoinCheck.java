package dev.orbit.cosmetic.client.content;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gui.ModCompareScreen;
import dev.orbit.cosmetic.client.social.Social;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * Before joining a world an Orbit player hosts (an e4mc address, or the address a friend hosts at), its host's mods
 * are compared with the game's: a modded world refuses players without its mods, so the player sees what differs
 * (and can download it) before trying.
 */
public final class JoinCheck {
	/** An address just checked (joined anyway or matching): not checked again for a minute. */
	private static @Nullable String passed;
	private static long passedAt;

	private JoinCheck() {
	}

	/** True when the connection waits for the comparison (which runs {@code connect} to go on). */
	public static boolean interceptConnect(@Nullable Screen parent, String address, Runnable connect) {
		String normalized = address.trim().toLowerCase(Locale.ROOT);
		if (normalized.equals(passed) && System.currentTimeMillis() - passedAt < 60_000) {
			return false;
		}
		OrbitClient orbit = OrbitClient.get();
		if (!orbit.config().useBackend || !orbit.social().isLoaded() || !hosted(normalized)) {
			return false;
		}
		ModCompareScreen.beforeJoining(parent, normalized, () -> {
			passed = normalized;
			passedAt = System.currentTimeMillis();
			connect.run();
		});
		return true;
	}

	/** Whether an Orbit player may host the world there: an e4mc address, or a friend's hosted world. */
	private static boolean hosted(String address) {
		if (address.endsWith(".e4mc.link")) {
			return true;
		}
		for (Social.Person friend : OrbitClient.get().social().friends()) {
			if (friend.hosting() != null && friend.hosting().has("address") && address.equals(friend.hosting().get("address").getAsString().toLowerCase(Locale.ROOT))) {
				return true;
			}
		}
		return false;
	}
}
