package dev.orbit.cosmetic.client;

import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.settings.api.Page;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Parts only some builds of Orbit have, which the shared code shows when they are there and knows nothing else about.
 * Today that is the self-updater of the build from orbitcosmetics.dev; the builds for mod sites (which update mods
 * themselves) leave it out entirely, with all its code and texts, and then nothing here does anything.
 */
public final class Extras {
	/** One such part, found through the loader ({@link OrbitPlatform#extras}). */
	public interface Extra {
		/** When Orbit starts, after its own parts. */
		void start();

		/** The label of the menus' button for it (beside Settings), or null when there is nothing to show now. */
		@Nullable Component button();

		/** The button was clicked. */
		void open(@Nullable Screen parent);

		/** Its rows at the top of the General settings. */
		void settings(Page page);

		/** Orbit Cloud says a new version came out. */
		void released();
	}

	private static @Nullable List<Extra> found;

	private Extras() {
	}

	private static synchronized List<Extra> all() {
		if (found == null) {
			found = List.copyOf(OrbitPlatform.extras());
		}
		return found;
	}

	public static void start() {
		all().forEach(Extra::start);
	}

	/** The first part with a button to show now, or null. */
	public static @Nullable Extra withButton() {
		for (Extra extra : all()) {
			if (extra.button() != null) {
				return extra;
			}
		}
		return null;
	}

	public static void settings(Page page) {
		all().forEach(extra -> extra.settings(page));
	}

	public static void released() {
		all().forEach(Extra::released);
	}
}
